package com.caihongcity.assets;

import java.util.HashMap;
import java.util.Map;

/**
 * 界面文案（中文 / 英文）。语言由配置项 {@code language} 决定，{@code zh_cn} / {@code en_us}。
 *
 * <p>界面文字全部走这里，不要在 Screen 里写死中文——不然 {@code language} 这个配置就没有意义。</p>
 */
public final class Lang {

    private static final Map<String, String[]> TEXT = new HashMap<>();

    static {
        put("screen.assets", "彩虹市 · 资源助手", "CaihongCity · Assets");
        put("screen.download", "彩虹市 · 下载文件", "CaihongCity · Download files");
        put("btn.titleEntry", "资源助手", "Assets");
        put("btn.selectAll", "全选", "Select all");
        put("btn.clearSel", "清空", "Clear");
        put("btn.download", "下载所选", "Download selected");
        put("screen.config", "彩虹市 · 资源助手设置", "CaihongCity · Assets settings");
        put("btn.rescan", "重新拉取清单", "Reload manifest");
        put("btn.sync", "同步资源", "Sync assets");
        put("btn.settings", "设置", "Settings");
        put("btn.done", "完成", "Done");
        put("btn.save", "保存", "Save");
        put("btn.cancel", "取消", "Cancel");
        put("btn.prev", "上一页", "Previous");
        put("btn.next", "下一页", "Next");

        put("cfg.page", "第 %d/%d 页", "Page %d/%d");
        put("cfg.manifest", "清单地址（指向 manifest.json）", "Manifest URL (points at manifest.json)");
        put("cfg.manifestExample", "留空＝使用内置示例清单", "Empty = built-in example manifest");
        put("cfg.key", "签名公钥（留空＝不验签）", "Signing public key (empty = no verification)");
        put("cfg.threads", "并发", "Threads");
        put("cfg.timeout", "超时(秒)", "Timeout (s)");
        put("cfg.retries", "重试次数", "Retries");
        put("cfg.backoff", "退避(ms)", "Backoff (ms)");
        put("cfg.proxy", "HTTP 代理（如 http://127.0.0.1:7890，空＝直连）", "HTTP proxy (e.g. http://127.0.0.1:7890, empty = direct)");
        put("cfg.startup", "启动时", "On startup");
        put("cfg.language", "界面语言", "Language");
        put("cfg.dirs", "合规目录（逗号分隔，空＝整个版本文件夹）", "Compliant directories (comma separated, empty = whole version folder)");
        put("cfg.exts", "合规后缀（逗号分隔，空＝不限制）", "Compliant extensions (comma separated, empty = any)");
        put("cfg.allowMods", "允许写入 mods/", "Allow writing mods/");
        put("cfg.backup", "覆盖前备份", "Back up before overwrite");
        put("cfg.backupKeep", "备份保留份数", "Backups to keep");
        put("cfg.cleanup", "启动清理残留 .part", "Clean stale .part on start");
        put("cfg.partDays", "残留 .part 保留天数", "Stale .part keep days");
        put("cfg.openKey", "打开界面的按键（如 K、F7、right_shift，空＝未绑定）", "Open-screen key (e.g. K, F7, right_shift, empty = unbound)");
        put("cfg.showSame", "列表显示已一致项", "Show up-to-date entries");
        put("cfg.showSkipped", "列表显示跳过项", "Show skipped entries");
        put("cfg.maxRows", "列表行数", "List rows");

        put("status.reading", "正在读取本地文件…", "Reading local files…");
        put("status.fetching", "正在拉取清单…", "Fetching manifest…");
        put("status.comparing", "正在比对本地文件…", "Comparing local files…");
        put("status.noManifest", "清单还没有加载好…", "Manifest not loaded yet…");
        put("status.manifestFailed", "清单加载失败：%s", "Manifest failed: %s");
        put("status.summary", "共 %d 个文件，已一致 %d 个，需要下载 %d 个", "%d files, %d up to date, %d to fetch");
        put("status.summaryBlocked", "共 %d 个文件，已一致 %d 个，需要下载 %d 个，禁止 %d 个",
                "%d files, %d up to date, %d to fetch, %d blocked");
        put("status.downloading", "下载中 %d/%d：%s", "Downloading %d/%d: %s");
        put("status.done", "完成", "Done");
        put("status.progress", "进度 %d/%d", "Progress %d/%d");
        put("status.current", "当前：%s", "Current: %s");
        put("status.alreadyNew", "已经是最新，无需下载。", "Already up to date, nothing to fetch.");
        put("status.result", "下载 %d 个，失败 %d 个", "Fetched %d, failed %d");
        put("status.selected", "已选 %d 个 / 待下载 %d 个", "%d selected / %d to download");
        put("status.escaped", "另有 %d 条越过版本文件夹的条目已被拒绝", "%d entries escaped the version folder and were rejected");
        put("hint.nonCompliant", "「%s」不在合规范围内（目录/后缀/mods 开关），仍可下载", "“%s” is outside the compliant range (dir/extension/mods), still downloadable");
        put("hint.noneSelected", "没有勾选任何文件。", "Nothing selected.");
        put("cmd.opened", "已打开资源助手下载界面", "Opened the assets download screen");
        put("cmd.disabled", "清单还没加载好，稍后再试", "Manifest not ready yet, try again shortly");
        put("status.restart", "；mods/ 下有新文件，需重启游戏生效", "; new files under mods/ need a game restart");
        put("status.header", "路径（相对 %s）", "Path (relative to %s)");
        put("status.more", "… 还有 %d 个", "… %d more");

        put("tag.missing", "[缺失] ", "[missing] ");
        put("tag.changed", "[不同] ", "[changed] ");
        put("tag.same", "[一致] ", "[ok] ");
        put("tag.blocked", "[禁止] ", "[blocked] ");
        put("tag.skipped", "[跳过] ", "[skipped] ");

        put("err.notBase64", "签名公钥不是合法的 base64", "Public key is not valid base64");
        put("err.badUrl", "清单地址必须以 http:// 或 https:// 开头", "Manifest URL must start with http:// or https://");
    }

    private static void put(String key, String zh, String en) {
        TEXT.put(key, new String[]{zh, en});
    }

    private static boolean en() {
        final AssetsConfig c = AssetsConfig.get();
        return c != null && "en_us".equals(c.language());
    }

    /** 取文案；没有的键原样返回，方便排错。 */
    public static String t(String key, Object... args) {
        final String[] pair = TEXT.get(key);
        final String raw = pair == null ? key : pair[en() ? 1 : 0];
        return args.length == 0 ? raw : String.format(raw, args);
    }
}