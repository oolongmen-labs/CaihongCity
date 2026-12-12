import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 彩虹市：资源托管小工具（单文件、零依赖，JDK 17 直接跑）。
 *
 * <pre>
 * 生成清单： java AssetsHost.java scan  --dir ./assets --base-url https://assets.example.com/  --out manifest.json
 * 直接托管： java AssetsHost.java serve --dir ./assets --listen 8099 --base-url http://1.2.3.4:8099/
 * </pre>
 *
 * <p>目录约定：{@code --dir} 指向「游戏目录的镜像」，例如</p>
 * <pre>
 * assets/resourcepacks/caihong-1.20.1.zip   → path "resourcepacks/caihong-1.20.1.zip"
 * assets/mods/xxx.jar                       → path "mods/xxx.jar"
 * </pre>
 *
 * <p>{@code serve} 模式下 {@code /manifest.json} 每次请求现算（按 size+mtime 缓存哈希），
 * 文件改动立即可见；支持 {@code Range} 与 {@code ETag}，不列目录。</p>
 */
public final class AssetsHost {

    private static final String MANIFEST_NAME = "manifest.json";

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            usage();
            return;
        }
        final Map<String, String> opts = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            final String a = args[i];
            if (a.startsWith("--")) {
                final String key = a.substring(2);
                final String value = (i + 1 < args.length && !args[i + 1].startsWith("--")) ? args[++i] : "true";
                opts.put(key, value);
            }
        }
        final Path dir = Path.of(opts.getOrDefault("dir", ".")).toAbsolutePath().normalize();
        switch (args[0]) {
            case "scan" -> scan(dir, opts);
            case "serve" -> serve(dir, opts);
            case "keygen" -> keygen(opts);
            default -> usage();
        }
    }

    private static void usage() {
        System.out.println("""
                彩虹市资源托管工具
                  scan  --dir <目录> [--base-url <URL>] [--out manifest.json] [--version <版本>] [--mc <1.20.1>]
                  serve --dir <目录> [--listen 8099] [--base-url <URL>] [--mc <1.20.1>] [--sign-key priv.key]
                  keygen [--out priv.key]

                --dir        游戏目录的镜像（resourcepacks/、mods/、config/ … 放在里面）
                --base-url   清单里 url 的前缀；serve 模式省略时按请求的 Host 自动拼
                --mc         给全部条目打上 MC 版本标签（可多次传，逗号分隔）
                --sign-key   Ed25519 私钥文件；给了就额外产出 manifest.json.sig（客户端配了公钥才会验）

                keygen       生成一对 Ed25519 密钥：私钥写文件，公钥打印到标准输出（贴进客户端 public_key）
                """);
    }

    // ------------------------------------------------------------------ scan

    private static void scan(Path dir, Map<String, String> opts) throws Exception {
        final String baseUrl = opts.getOrDefault("base-url", "./");
        final String version = opts.getOrDefault("version", "manual-" + System.currentTimeMillis());
        final List<String> mc = mcList(opts);
        final Path out = Path.of(opts.getOrDefault("out", dir.resolve(MANIFEST_NAME).toString()));
        final String json = buildManifest(dir, baseUrl, version, mc, null);
        Files.writeString(out, json, StandardCharsets.UTF_8);
        System.out.println("已写入 " + out + "（" + json.lines().count() + " 行）");
        final String keyPath = opts.get("sign-key");
        if (keyPath != null && !keyPath.equals("true")) {
            final byte[] sig = sign(json.getBytes(StandardCharsets.UTF_8), loadPrivateKey(Path.of(keyPath)));
            final Path sigOut = Path.of(out.toString() + ".sig");
            Files.writeString(sigOut, Base64.getEncoder().encodeToString(sig) + System.lineSeparator(), StandardCharsets.UTF_8);
            System.out.println("已签名 " + sigOut);
        }
    }

    // ----------------------------------------------------------------- serve

    private static void serve(Path dir, Map<String, String> opts) throws Exception {
        final int port = Integer.parseInt(opts.getOrDefault("listen", "8099"));
        final String fixedBase = opts.get("base-url");
        final List<String> mc = mcList(opts);
        final Map<String, Cached> cache = new java.util.concurrent.ConcurrentHashMap<>();
        final String keyPath = opts.get("sign-key");
        final PrivateKey signKey = (keyPath != null && !keyPath.equals("true")) ? loadPrivateKey(Path.of(keyPath)) : null;

        final HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/", (HttpExchange ex) -> {
            try {
                handle(ex, dir, fixedBase, mc, cache, signKey);
            } catch (Exception e) {
                byte[] body = ("500 " + e).getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(500, body.length);
                ex.getResponseBody().write(body);
            } finally {
                ex.close();
            }
        });
        server.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4));
        server.start();
        System.out.println("已在 0.0.0.0:" + port + " 托管 " + dir);
        System.out.println("清单地址： http://<本机地址>:" + port + "/" + MANIFEST_NAME);
    }

    private static void handle(HttpExchange ex, Path dir, String fixedBase, List<String> mc,
                               Map<String, Cached> cache, PrivateKey signKey) throws Exception {
        final String rawPath = ex.getRequestURI().getPath();
        if (rawPath.equals("/") || rawPath.equals("/" + MANIFEST_NAME)
                || rawPath.equals("/" + MANIFEST_NAME + ".sig")) {
            final boolean wantSig = rawPath.endsWith(".sig");
            final String base = fixedBase != null ? fixedBase : "http://" + hostOf(ex) + "/";
            // 注意：清单里不要放时间戳，否则每次请求字节都不同、签名也跟着变
            final byte[] json = buildManifest(dir, base, signatureSafeVersion(dir), mc, cache)
                    .getBytes(StandardCharsets.UTF_8);
            final byte[] body;
            final String type;
            if (wantSig) {
                if (signKey == null) {
                    ex.sendResponseHeaders(404, -1);
                    return;
                }
                body = (Base64.getEncoder().encodeToString(sign(json, signKey)) + "\n")
                        .getBytes(StandardCharsets.UTF_8);
                type = "text/plain; charset=utf-8";
            } else {
                body = json;
                type = "application/json; charset=utf-8";
            }
            ex.getResponseHeaders().add("Content-Type", type);
            ex.getResponseHeaders().add("Cache-Control", "no-cache");
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            return;
        }

        String rel = rawPath.substring(1);
        rel = java.net.URLDecoder.decode(rel, StandardCharsets.UTF_8);
        if (rel.contains("..") || rel.startsWith("/")) {
            ex.sendResponseHeaders(400, -1);
            return;
        }
        final Path file = dir.resolve(rel).normalize();
        if (!file.startsWith(dir) || !Files.isRegularFile(file)) {
            ex.sendResponseHeaders(404, -1);
            return;
        }

        final long size = Files.size(file);
        final long mtime = Files.getLastModifiedTime(file).toMillis();
        final String etag = "\"" + Long.toHexString(mtime) + "-" + Long.toHexString(size) + "\"";
        final String ifNoneMatch = ex.getRequestHeaders().getFirst("If-None-Match");
        if (etag.equals(ifNoneMatch)) {
            ex.sendResponseHeaders(304, -1);
            return;
        }

        long start = 0;
        long end = size - 1;
        boolean partial = false;
        final String range = ex.getRequestHeaders().getFirst("Range");
        if (range != null && range.startsWith("bytes=")) {
            final String spec = range.substring(6).split(",")[0];
            final int dash = spec.indexOf('-');
            try {
                if (dash > 0) {
                    start = Long.parseLong(spec.substring(0, dash).trim());
                    if (dash + 1 < spec.length()) {
                        end = Long.parseLong(spec.substring(dash + 1).trim());
                    }
                } else {
                    final long suffix = Long.parseLong(spec.substring(dash + 1).trim());
                    start = Math.max(0, size - suffix);
                }
                end = Math.min(end, size - 1);
                partial = start > 0 || end < size - 1;
            } catch (NumberFormatException ignored) {
                start = 0;
                end = size - 1;
                partial = false;
            }
        }

        final long length = end - start + 1;
        ex.getResponseHeaders().add("Accept-Ranges", "bytes");
        ex.getResponseHeaders().add("ETag", etag);
        ex.getResponseHeaders().add("Content-Type", contentType(file.getFileName().toString()));
        if (partial) {
            ex.getResponseHeaders().add("Content-Range", "bytes " + start + "-" + end + "/" + size);
            ex.sendResponseHeaders(206, length);
        } else {
            ex.sendResponseHeaders(200, size == 0 ? -1 : length);
        }
        if (size > 0) {
            try (var in = new java.io.RandomAccessFile(file.toFile(), "r")) {
                in.seek(start);
                final OutputStream out = ex.getResponseBody();
                final byte[] buf = new byte[64 * 1024];
                long left = length;
                while (left > 0) {
                    final int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                    if (n < 0) {
                        break;
                    }
                    out.write(buf, 0, n);
                    left -= n;
                }
                out.flush();
            }
        }
    }

    private static String hostOf(HttpExchange ex) {
        final String host = ex.getRequestHeaders().getFirst("Host");
        return host == null || host.isBlank() ? "127.0.0.1" : host;
    }

    private static String contentType(String name) {
        final String n = name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".json")) return "application/json; charset=utf-8";
        if (n.endsWith(".jar") || n.endsWith(".zip")) return "application/octet-stream";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".txt") || n.endsWith(".md")) return "text/plain; charset=utf-8";
        return "application/octet-stream";
    }

    // -------------------------------------------------------------- manifest

    private record Cached(long size, long mtime, String sha1) {
    }

    private static String buildManifest(Path dir, String baseUrl, String version, List<String> mc,
                                        Map<String, Cached> cache) throws Exception {
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(p -> !p.getFileName().toString().equals(MANIFEST_NAME))
                    .filter(p -> !p.getFileName().toString().endsWith(".part"))
                    .filter(p -> !p.getFileName().toString().endsWith(".bak"))
                    .sorted(Comparator.comparing(p -> dir.relativize(p).toString()))
                    .collect(Collectors.toList());
        }
        final StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"version\": \"").append(esc(version)).append("\",\n");
        sb.append("  \"base_url\": \"").append(esc(baseUrl)).append("\",\n");
        sb.append("  \"files\": [\n");
        final List<String> entries = new ArrayList<>(files.size());
        for (Path p : files) {
            final String rel = dir.relativize(p).toString().replace('\\', '/');
            final long size = Files.size(p);
            final long mtime = Files.getLastModifiedTime(p).toMillis();
            String sha1;
            final Cached hit = cache == null ? null : cache.get(rel);
            if (hit != null && hit.size() == size && hit.mtime() == mtime) {
                sha1 = hit.sha1();
            } else {
                sha1 = sha1Of(p);
                if (cache != null) {
                    cache.put(rel, new Cached(size, mtime, sha1));
                }
            }
            final StringBuilder e = new StringBuilder();
            e.append("    {\"path\": \"").append(esc(rel)).append("\"")
                    .append(", \"url\": \"").append(esc(encodePath(rel))).append("\"")
                    .append(", \"sha1\": \"").append(sha1).append("\"")
                    .append(", \"size\": ").append(size);
            if (!mc.isEmpty()) {
                e.append(", \"mc\": ").append(mc.stream().map(s -> "\"" + esc(s) + "\"")
                        .collect(Collectors.joining(", ", "[", "]")));
            }
            e.append("}");
            entries.add(e.toString());
        }
        sb.append(String.join(",\n", entries)).append("\n");
        sb.append("  ]\n}\n");
        return sb.toString();
    }

    private static List<String> mcList(Map<String, String> opts) {
        final String raw = opts.getOrDefault("mc", "");
        if (raw.isBlank()) {
            return List.of();
        }
        return Stream.of(raw.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }

    private static String encodePath(String rel) {
        final StringBuilder sb = new StringBuilder();
        for (String seg : rel.split("/")) {
            if (sb.length() > 0) {
                sb.append('/');
            }
            sb.append(URLEncoder.encode(seg, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }

    /** 清单版本号：签名模式下必须稳定，用目录内容指纹而不是时间戳。 */
    private static String signatureSafeVersion(Path dir) throws Exception {
        long newest = 0;
        long count = 0;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                newest = Math.max(newest, Files.getLastModifiedTime(p).toMillis());
                count++;
            }
        }
        return "auto-" + count + "-" + Long.toHexString(newest);
    }

    private static void keygen(Map<String, String> opts) throws Exception {
        final KeyPairGenerator gen = KeyPairGenerator.getInstance("Ed25519");
        final KeyPair pair = gen.generateKeyPair();
        final Path out = Path.of(opts.getOrDefault("out", "priv.key")).toAbsolutePath().normalize();
        Files.writeString(out, Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()) + System.lineSeparator(),
                StandardCharsets.UTF_8);
        final String pub = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        System.out.println("私钥已写入 " + out + "（别外传、别提交到仓库）");
        System.out.println("公钥（贴进客户端 config.json 的 public_key，或资源助手设置页）：");
        System.out.println(pub);
    }

    private static PrivateKey loadPrivateKey(Path file) throws Exception {
        final String text = Files.readString(file, StandardCharsets.UTF_8).replaceAll("-----[A-Z ]+-----", "")
                .replaceAll("\\s", "");
        final byte[] der = Base64.getDecoder().decode(text);
        return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(der));
    }

    private static byte[] sign(byte[] data, PrivateKey key) throws Exception {
        final Signature sig = Signature.getInstance("Ed25519");
        sig.initSign(key);
        sig.update(data);
        return sig.sign();
    }

    private static String sha1Of(Path file) throws Exception {
        final MessageDigest md = MessageDigest.getInstance("SHA-1");
        try (var in = Files.newInputStream(file)) {
            final byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
        }
        final StringBuilder sb = new StringBuilder(40);
        for (byte b : md.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}