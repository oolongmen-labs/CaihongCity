package com.caihongcity.transit.tool;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 极简 JSON 解析/输出。
 *
 * <p>工具要能 {@code java -jar} 单独跑，因此不引入 gson —— 少一个依赖、少一次 shade，
 * 也就不会和服务器里的其它模组抢类。只支持标准 JSON（无注释、无尾逗号）。</p>
 */
public final class Json {

    private Json() {
    }

    public static Object parse(String text) {
        final Parser parser = new Parser(text);
        final Object value = parser.value();
        parser.skipWhitespace();
        if (!parser.eof()) {
            throw new IllegalArgumentException("JSON 末尾有多余内容（位置 " + parser.position + "）");
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        final Object value = parse(text);
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("顶层必须是 JSON 对象");
        }
        return (Map<String, Object>) value;
    }

    public static String write(Object value) {
        final StringBuilder out = new StringBuilder();
        writeValue(out, value, -1, 0);
        return out.toString();
    }

    public static String writePretty(Object value) {
        final StringBuilder out = new StringBuilder();
        writeValue(out, value, 2, 0);
        return out.append('\n').toString();
    }

    // ---------- 取值助手 ----------

    public static String string(Map<String, Object> map, String key, String fallback) {
        final Object value = map.get(key);
        return value instanceof String ? (String) value : fallback;
    }

    public static boolean bool(Map<String, Object> map, String key, boolean fallback) {
        final Object value = map.get(key);
        return value instanceof Boolean ? (Boolean) value : fallback;
    }

    public static double number(Map<String, Object> map, String key, double fallback) {
        final Object value = map.get(key);
        return value instanceof Number ? ((Number) value).doubleValue() : fallback;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Map<String, Object> map, String key) {
        final Object value = map.get(key);
        return value instanceof Map ? (Map<String, Object>) value : null;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> list(Map<String, Object> map, String key) {
        final Object value = map.get(key);
        return value instanceof List ? (List<Object>) value : null;
    }

    public static List<String> stringList(Map<String, Object> map, String key) {
        final List<Object> raw = list(map, key);
        if (raw == null) {
            return null;
        }
        final List<String> out = new ArrayList<>(raw.size());
        for (Object item : raw) {
            out.add(item == null ? "" : String.valueOf(item));
        }
        return out;
    }

    // ---------- 输出 ----------

    private static void writeValue(StringBuilder out, Object value, int indent, int depth) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof Map<?, ?> map) {
            writeObject(out, map, indent, depth);
        } else if (value instanceof List<?> list) {
            writeArray(out, list, indent, depth);
        } else if (value instanceof String text) {
            writeString(out, text);
        } else if (value instanceof Boolean flag) {
            out.append(flag.booleanValue());
        } else if (value instanceof Double || value instanceof Float) {
            final double number = ((Number) value).doubleValue();
            if (number == Math.rint(number) && Math.abs(number) < 1e15) {
                out.append((long) number);
            } else {
                out.append(number);
            }
        } else if (value instanceof Number number) {
            out.append(number);
        } else {
            writeString(out, String.valueOf(value));
        }
    }

    private static void writeObject(StringBuilder out, Map<?, ?> map, int indent, int depth) {
        if (map.isEmpty()) {
            out.append("{}");
            return;
        }
        out.append('{');
        boolean first = true;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            newline(out, indent, depth + 1);
            writeString(out, String.valueOf(entry.getKey()));
            out.append(indent < 0 ? ":" : ": ");
            writeValue(out, entry.getValue(), indent, depth + 1);
        }
        newline(out, indent, depth);
        out.append('}');
    }

    private static void writeArray(StringBuilder out, List<?> list, int indent, int depth) {
        if (list.isEmpty()) {
            out.append("[]");
            return;
        }
        out.append('[');
        boolean first = true;
        for (Object item : list) {
            if (!first) {
                out.append(',');
            }
            first = false;
            newline(out, indent, depth + 1);
            writeValue(out, item, indent, depth + 1);
        }
        newline(out, indent, depth);
        out.append(']');
    }

    private static void newline(StringBuilder out, int indent, int depth) {
        if (indent < 0) {
            return;
        }
        out.append('\n');
        out.append(" ".repeat(indent * depth));
    }

    private static void writeString(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    // ---------- 解析 ----------

    private static final class Parser {
        private final String text;
        private int position;

        private Parser(String text) {
            this.text = text == null ? "" : text;
        }

        private boolean eof() {
            return position >= text.length();
        }

        private void skipWhitespace() {
            while (!eof()) {
                final char c = text.charAt(position);
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\uFEFF') {
                    position++;
                } else {
                    break;
                }
            }
        }

        private Object value() {
            skipWhitespace();
            if (eof()) {
                throw new IllegalArgumentException("JSON 意外结束");
            }
            final char c = text.charAt(position);
            switch (c) {
                case '{':
                    return object();
                case '[':
                    return array();
                case '"':
                    return string();
                case 't':
                    expect("true");
                    return Boolean.TRUE;
                case 'f':
                    expect("false");
                    return Boolean.FALSE;
                case 'n':
                    expect("null");
                    return null;
                default:
                    return number();
            }
        }

        private Map<String, Object> object() {
            final Map<String, Object> map = new LinkedHashMap<>();
            position++; // {
            skipWhitespace();
            if (!eof() && text.charAt(position) == '}') {
                position++;
                return map;
            }
            while (true) {
                skipWhitespace();
                final String key = string();
                skipWhitespace();
                expect(":");
                map.put(key, value());
                skipWhitespace();
                if (eof()) {
                    throw new IllegalArgumentException("JSON 对象未闭合");
                }
                final char c = text.charAt(position++);
                if (c == '}') {
                    return map;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("JSON 对象里出现非法字符 " + c + "（位置 " + (position - 1) + "）");
                }
            }
        }

        private List<Object> array() {
            final List<Object> list = new ArrayList<>();
            position++; // [
            skipWhitespace();
            if (!eof() && text.charAt(position) == ']') {
                position++;
                return list;
            }
            while (true) {
                list.add(value());
                skipWhitespace();
                if (eof()) {
                    throw new IllegalArgumentException("JSON 数组未闭合");
                }
                final char c = text.charAt(position++);
                if (c == ']') {
                    return list;
                }
                if (c != ',') {
                    throw new IllegalArgumentException("JSON 数组里出现非法字符 " + c + "（位置 " + (position - 1) + "）");
                }
            }
        }

        private String string() {
            if (eof() || text.charAt(position) != '"') {
                throw new IllegalArgumentException("此处应为字符串（位置 " + position + "）");
            }
            position++;
            final StringBuilder builder = new StringBuilder();
            while (true) {
                if (eof()) {
                    throw new IllegalArgumentException("字符串未闭合");
                }
                final char c = text.charAt(position++);
                if (c == '"') {
                    return builder.toString();
                }
                if (c != '\\') {
                    builder.append(c);
                    continue;
                }
                if (eof()) {
                    throw new IllegalArgumentException("转义符后缺少字符");
                }
                final char escape = text.charAt(position++);
                switch (escape) {
                    case '"' -> builder.append('"');
                    case '\\' -> builder.append('\\');
                    case '/' -> builder.append('/');
                    case 'b' -> builder.append('\b');
                    case 'f' -> builder.append('\f');
                    case 'n' -> builder.append('\n');
                    case 'r' -> builder.append('\r');
                    case 't' -> builder.append('\t');
                    case 'u' -> {
                        if (position + 4 > text.length()) {
                            throw new IllegalArgumentException("\\u 转义不完整");
                        }
                        builder.append((char) Integer.parseInt(text.substring(position, position + 4), 16));
                        position += 4;
                    }
                    default -> throw new IllegalArgumentException("未知转义 \\" + escape);
                }
            }
        }

        private Object number() {
            final int start = position;
            while (!eof()) {
                final char c = text.charAt(position);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    position++;
                } else {
                    break;
                }
            }
            final String raw = text.substring(start, position);
            if (raw.isEmpty()) {
                throw new IllegalArgumentException("JSON 里出现非法字符（位置 " + start + "）");
            }
            if (raw.indexOf('.') < 0 && raw.indexOf('e') < 0 && raw.indexOf('E') < 0) {
                try {
                    return Long.parseLong(raw);
                } catch (NumberFormatException ignored) {
                    // 位数太大，退回 double
                }
            }
            return Double.parseDouble(raw);
        }

        private void expect(String token) {
            if (!text.startsWith(token, position)) {
                throw new IllegalArgumentException("此处应为 " + token + "（位置 " + position + "）");
            }
            position += token.length();
        }
    }
}
