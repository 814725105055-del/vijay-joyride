package com.vijay.joyride;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Strict, bounded RFC 8259 JSON parser with zero external dependencies.
 * Rejects trailing tokens / multiple payloads, duplicate object keys,
 * comments, single quotes, unquoted keys, lone surrogates, unescaped control
 * characters, excessive nesting depth, excessive key counts, and oversized inputs.
 */
final class StrictJsonParser {
    static final int DEFAULT_MAX_CHARS = 32_768;
    static final int DEFAULT_MAX_DEPTH = 8;
    static final int DEFAULT_MAX_KEYS = 32;

    static final class JsonException extends RuntimeException {
        JsonException(String message) { super(message); }
    }

    private final String src;
    private final int len;
    private final int maxDepth;
    private final int maxKeys;
    private int pos;

    private StrictJsonParser(String src, int maxDepth, int maxKeys) {
        this.src = src;
        this.len = src.length();
        this.maxDepth = maxDepth;
        this.maxKeys = maxKeys;
    }

    static Object parse(String raw) {
        return parse(raw, DEFAULT_MAX_CHARS, DEFAULT_MAX_DEPTH, DEFAULT_MAX_KEYS);
    }

    static Object parse(String raw, int maxChars, int maxDepth, int maxKeys) {
        if (raw == null || raw.isEmpty()) throw new JsonException("Empty JSON input.");
        if (raw.length() > maxChars) throw new JsonException("JSON exceeds max length (" + maxChars + ").");
        StrictJsonParser p = new StrictJsonParser(raw, maxDepth, maxKeys);
        p.skipWs();
        Object value = p.parseValue(0);
        p.skipWs();
        if (p.pos != p.len) {
            throw new JsonException("Trailing data or multiple JSON payloads at index " + p.pos + ".");
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> parseObject(String raw, int maxChars, int maxDepth, int maxKeys) {
        Object val = parse(raw, maxChars, maxDepth, maxKeys);
        if (!(val instanceof Map)) throw new JsonException("Expected top-level JSON object.");
        return (Map<String, Object>) val;
    }

    private void skipWs() {
        while (pos < len) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
            else break;
        }
    }

    private Object parseValue(int depth) {
        if (depth > maxDepth) throw new JsonException("JSON nesting exceeds limit (" + maxDepth + ").");
        if (pos >= len) throw new JsonException("Unexpected end of JSON.");
        char c = src.charAt(pos);
        return switch (c) {
            case '{' -> parseObj(depth + 1);
            case '[' -> parseArr(depth + 1);
            case '"' -> parseStr();
            case 't' -> parseLiteral("true", Boolean.TRUE);
            case 'f' -> parseLiteral("false", Boolean.FALSE);
            case 'n' -> parseLiteral("null", null);
            default -> {
                if (c == '-' || (c >= '0' && c <= '9')) yield parseNumber();
                throw new JsonException("Unexpected character '" + c + "' at index " + pos + ".");
            }
        };
    }

    private Map<String, Object> parseObj(int depth) {
        pos++; // '{'
        skipWs();
        Map<String, Object> map = new LinkedHashMap<>();
        if (pos < len && src.charAt(pos) == '}') { pos++; return Collections.unmodifiableMap(map); }
        while (true) {
            skipWs();
            if (pos >= len || src.charAt(pos) != '"') throw new JsonException("Expected quoted object key at index " + pos + ".");
            String key = parseStr();
            if (map.containsKey(key)) throw new JsonException("Duplicate JSON key: " + key);
            if (map.size() >= maxKeys) throw new JsonException("JSON object exceeds max keys (" + maxKeys + ").");
            skipWs();
            if (pos >= len || src.charAt(pos) != ':') throw new JsonException("Expected ':' after key at index " + pos + ".");
            pos++;
            skipWs();
            Object value = parseValue(depth);
            map.put(key, value);
            skipWs();
            if (pos >= len) throw new JsonException("Unterminated JSON object.");
            char sep = src.charAt(pos++);
            if (sep == '}') return Collections.unmodifiableMap(map);
            if (sep != ',') throw new JsonException("Expected ',' or '}' at index " + (pos - 1) + ".");
        }
    }

    private List<Object> parseArr(int depth) {
        pos++; // '['
        skipWs();
        List<Object> list = new ArrayList<>();
        if (pos < len && src.charAt(pos) == ']') { pos++; return Collections.unmodifiableList(list); }
        while (true) {
            skipWs();
            list.add(parseValue(depth));
            skipWs();
            if (pos >= len) throw new JsonException("Unterminated JSON array.");
            char sep = src.charAt(pos++);
            if (sep == ']') return Collections.unmodifiableList(list);
            if (sep != ',') throw new JsonException("Expected ',' or ']' at index " + (pos - 1) + ".");
        }
    }

    private String parseStr() {
        pos++; // opening '"'
        StringBuilder sb = new StringBuilder();
        while (pos < len) {
            char c = src.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c < 0x20) throw new JsonException("Unescaped control character in JSON string.");
            if (c == '\\') {
                if (pos >= len) throw new JsonException("Unterminated escape sequence.");
                char esc = src.charAt(pos++);
                switch (esc) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (pos + 4 > len) throw new JsonException("Truncated \\u escape.");
                        int code = parseHex4(src.substring(pos, pos + 4));
                        pos += 4;
                        char ch = (char) code;
                        if (Character.isHighSurrogate(ch)) {
                            if (pos + 6 > len || src.charAt(pos) != '\\' || src.charAt(pos + 1) != 'u') {
                                throw new JsonException("Lone high surrogate in JSON string.");
                            }
                            int lowCode = parseHex4(src.substring(pos + 2, pos + 6));
                            char low = (char) lowCode;
                            if (!Character.isLowSurrogate(low)) {
                                throw new JsonException("Invalid surrogate pair in JSON string.");
                            }
                            pos += 6;
                            sb.append(ch).append(low);
                        } else if (Character.isLowSurrogate(ch)) {
                            throw new JsonException("Lone low surrogate in JSON string.");
                        } else {
                            sb.append(ch);
                        }
                    }
                    default -> throw new JsonException("Invalid escape '\\" + esc + "'.");
                }
            } else {
                if (Character.isSurrogate(c)) {
                    if (Character.isHighSurrogate(c) && pos < len && Character.isLowSurrogate(src.charAt(pos))) {
                        sb.append(c).append(src.charAt(pos++));
                    } else {
                        throw new JsonException("Unpaired surrogate in JSON string.");
                    }
                } else {
                    sb.append(c);
                }
            }
        }
        throw new JsonException("Unterminated JSON string.");
    }

    private int parseHex4(String s) {
        int val = 0;
        for (int i = 0; i < 4; i++) {
            int d = Character.digit(s.charAt(i), 16);
            if (d < 0) throw new JsonException("Invalid hex digit in \\u escape.");
            val = (val << 4) | d;
        }
        return val;
    }

    private Object parseLiteral(String lit, Object value) {
        if (src.startsWith(lit, pos)) { pos += lit.length(); return value; }
        throw new JsonException("Invalid token at index " + pos + ".");
    }

    private Number parseNumber() {
        int start = pos;
        if (src.charAt(pos) == '-') pos++;
        if (pos >= len) throw new JsonException("Invalid number.");
        char first = src.charAt(pos++);
        if (first == '0') {
            if (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                throw new JsonException("Leading zero not allowed in JSON number.");
            }
        } else if (first >= '1' && first <= '9') {
            while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') pos++;
        } else {
            throw new JsonException("Invalid number syntax.");
        }
        boolean isFloat = false;
        if (pos < len && src.charAt(pos) == '.') {
            isFloat = true;
            pos++;
            int digits = 0;
            while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') { pos++; digits++; }
            if (digits == 0) throw new JsonException("Fraction missing digits.");
        }
        if (pos < len && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
            isFloat = true;
            pos++;
            if (pos < len && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) pos++;
            int digits = 0;
            while (pos < len && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') { pos++; digits++; }
            if (digits == 0) throw new JsonException("Exponent missing digits.");
        }
        String token = src.substring(start, pos);
        try {
            if (isFloat) {
                double d = Double.parseDouble(token);
                if (!Double.isFinite(d)) throw new JsonException("Non-finite number.");
                return d;
            }
            return Long.parseLong(token);
        } catch (NumberFormatException e) {
            return Double.parseDouble(token);
        }
    }

    /** Minimal RFC 8259 string escaper for outbound JSON request payloads. */
    static String quote(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) sb.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c));
                    else sb.append(c);
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
