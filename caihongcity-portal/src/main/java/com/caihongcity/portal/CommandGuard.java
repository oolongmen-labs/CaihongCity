package com.caihongcity.portal;

import java.util.Locale;

/**
 * 标记当前线程正在执行的顶层命令，用来识别 /execute 冒充。
 *
 * <p>{@code /execute as 玩家 run account ...} 会把命令源实体换成目标玩家，
 * 只看 {@code source.getEntity()} 分不出是谁发起的。这里在命令总入口记录原始命令文本，
 * {@code /account} 发现顶层是 execute 就直接拒绝。</p>
 */
public final class CommandGuard {

    private static final ThreadLocal<State> STATE = new ThreadLocal<>();

    private static final class State {
        String top;
        int depth;
    }

    private CommandGuard() {
    }

    public static void enterCommand(String raw) {
        State s = STATE.get();
        if (s == null) {
            s = new State();
            STATE.set(s);
        }
        if (s.depth == 0) {
            s.top = normalize(raw);
        }
        s.depth++;
    }

    public static void exitCommand() {
        final State s = STATE.get();
        if (s == null) {
            return;
        }
        s.depth--;
        if (s.depth <= 0) {
            STATE.remove();
        }
    }

    /** 顶层命令是否为 execute / function（execute 含 as / at / if / store / run 等全部变体）。 */
    public static boolean underWrapper() {
        final State s = STATE.get();
        if (s == null || s.top == null) {
            return false;
        }
        return s.top.equals("execute") || s.top.startsWith("execute ")
                || s.top.equals("function") || s.top.startsWith("function ");
    }

    private static String normalize(String raw) {
        String s = raw == null ? "" : raw.trim();
        while (s.startsWith("/")) {
            s = s.substring(1).trim();
        }
        return s.toLowerCase(Locale.ROOT);
    }
}
