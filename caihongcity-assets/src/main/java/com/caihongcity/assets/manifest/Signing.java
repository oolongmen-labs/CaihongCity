package com.caihongcity.assets.manifest;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * 清单签名校验（Ed25519）。
 *
 * <p>为什么需要：清单里的 {@code sha1} 也是清单给的，能改清单的人就能把 {@code path} 指向
 * {@code mods/xxx.jar} 并填一个自己算的哈希——哈希校验在这件事上毫无作用。签名验的是
 * 「这份清单确实由持有私钥的人发布」。</p>
 *
 * <p>格式：公钥是 X.509 SubjectPublicKeyInfo 的 base64（就是 PEM 里 {@code PUBLIC KEY} 那段），
 * 签名是 64 字节的 base64，放在 {@code <manifest_url>.sig}，对清单**原始字节**签名。</p>
 */
public final class Signing {

    private Signing() {
    }

    /** 公钥是否像个公钥（只做形状检查，真正的合法性在 {@link #verify} 里）。 */
    public static boolean looksLikePublicKey(String base64) {
        if (base64 == null || base64.isBlank()) {
            return false;
        }
        try {
            Base64.getMimeDecoder().decode(base64.replaceAll("-----[A-Z ]+-----", "").trim());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 校验签名。
     *
     * @param data      清单原始字节（不要先解析再序列化，字节一变签名就废）
     * @param signature 签名 base64
     * @param publicKey 公钥 base64（X.509）
     * @return 通过返回 true；公钥/签名格式不对或验不过返回 false
     */
    public static boolean verify(byte[] data, String signature, String publicKey) {
        try {
            final PublicKey key = parsePublicKey(publicKey);
            final Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(key);
            sig.update(data);
            return sig.verify(Base64.getMimeDecoder().decode(strip(signature)));
        } catch (Exception e) {
            return false;
        }
    }

    public static PublicKey parsePublicKey(String base64) throws Exception {
        final byte[] der = Base64.getMimeDecoder().decode(strip(base64));
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
    }

    private static String strip(String text) {
        final String t = text == null ? "" : text.trim();
        if (t.startsWith("-----")) {
            return t.replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        }
        return t;
    }

    /** 给日志用：把公钥压成前 12 位，避免整串刷屏。 */
    public static String shortKey(String base64) {
        final String t = strip(base64);
        final String s = t.length() <= 12 ? t : t.substring(0, 12) + "…";
        return s.isEmpty() ? "(空)" : s;
    }

    public static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }
}