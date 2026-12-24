package network.vonix.trimmy.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal dependency-free JSON parser for Trimmy configuration and Flan claim files.
 * Produces {@link Map}&lt;String,Object&gt;, {@link List}&lt;Object&gt;, {@link String},
 * {@link Long}, {@link Double}, {@link Boolean} or {@code null}.
 */
public final class Json {
    private final String input;
    private int pos;

    private Json(final String input) {
        this.input = input == null ? "" : input;
    }

    public static Object parse(final String input) {
        final Json parser = new Json(input);
        parser.skipWhitespace();
        if (parser.pos >= parser.input.length()) {
            return null;
        }
        final Object value = parser.parseValue(0);
        parser.skipWhitespace();
        if (parser.pos < parser.input.length()) {
            throw new IllegalArgumentException("trailing JSON content at position " + parser.pos);
        }
        return value;
    }

    private Object parseValue(final int depth) {
        if (depth > 256) {
            throw new IllegalArgumentException("JSON nesting too deep");
        }
        skipWhitespace();
        if (pos >= input.length()) {
            throw new IllegalArgumentException("unexpected end of JSON");
        }
        final char c = input.charAt(pos);
        if (c == '{') {
            return parseObject(depth);
        }
        if (c == '[') {
            return parseArray(depth);
        }
        if (c == '"') {
            return parseString();
        }
        if (input.startsWith("true", pos)) {
            pos += 4;
            return Boolean.TRUE;
        }
        if (input.startsWith("false", pos)) {
            pos += 5;
            return Boolean.FALSE;
        }
        if (input.startsWith("null", pos)) {
            pos += 4;
            return null;
        }
        return parseNumber();
    }

    private Map<String, Object> parseObject(final int depth) {
        expect('{');
        final Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek() == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (peek() != '"') {
                throw new IllegalArgumentException("expected string key at position " + pos);
            }
            final String key = parseString();
            skipWhitespace();
            expect(':');
            map.put(key, parseValue(depth + 1));
            skipWhitespace();
            final char c = peek();
            if (c == ',') {
                pos++;
                skipWhitespace();
                if (peek() == '}') {
                    pos++;
                    return map;
                }
                continue;
            }
            if (c == '}') {
                pos++;
                return map;
            }
            throw new IllegalArgumentException("expected ',' or '}' at position " + pos);
        }
    }

    private List<Object> parseArray(final int depth) {
        expect('[');
        final List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek() == ']') {
            pos++;
            return list;
        }
        while (true) {
            list.add(parseValue(depth + 1));
            skipWhitespace();
            final char c = peek();
            if (c == ',') {
                pos++;
                skipWhitespace();
                if (peek() == ']') {
                    pos++;
                    return list;
                }
                continue;
            }
            if (c == ']') {
                pos++;
                return list;
            }
            throw new IllegalArgumentException("expected ',' or ']' at position " + pos);
        }
    }

    private String parseString() {
        expect('"');
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length()) {
            final char c = input.charAt(pos++);
            if (c == '"') {
                return builder.toString();
            }
            if (c == '\\') {
                if (pos >= input.length()) {
                    throw new IllegalArgumentException("unterminated JSON escape");
                }
                final char escaped = input.charAt(pos++);
                switch (escaped) {
                    case '"':
                    case '\\':
                    case '/':
                        builder.append(escaped);
                        break;
                    case 'b':
                        builder.append('\b');
                        break;
                    case 'f':
                        builder.append('\f');
                        break;
                    case 'n':
                        builder.append('\n');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case 'u':
                        if (pos + 4 > input.length()) {
                            throw new IllegalArgumentException("invalid unicode escape");
                        }
                        try {
                            builder.append((char) Integer.parseInt(input.substring(pos, pos + 4), 16));
                        } catch (final NumberFormatException e) {
                            throw new IllegalArgumentException("invalid unicode escape");
                        }
                        pos += 4;
                        break;
                    default:
                        throw new IllegalArgumentException("invalid JSON escape \\" + escaped);
                }
            } else if (c < 0x20) {
                throw new IllegalArgumentException("control character in JSON string");
            } else {
                builder.append(c);
            }
        }
        throw new IllegalArgumentException("unterminated JSON string");
    }

    private Number parseNumber() {
        final int start = pos;
        if (peek() == '-') {
            pos++;
        }
        while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
            pos++;
        }
        boolean floating = false;
        if (pos < input.length() && input.charAt(pos) == '.') {
            floating = true;
            pos++;
            while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
        }
        if (pos < input.length() && (input.charAt(pos) == 'e' || input.charAt(pos) == 'E')) {
            floating = true;
            pos++;
            if (pos < input.length() && (input.charAt(pos) == '+' || input.charAt(pos) == '-')) {
                pos++;
            }
            while (pos < input.length() && Character.isDigit(input.charAt(pos))) {
                pos++;
            }
        }
        if (pos == start) {
            throw new IllegalArgumentException("invalid JSON value at position " + pos);
        }
        final String token = input.substring(start, pos);
        try {
            if (floating) {
                return Double.parseDouble(token);
            }
            return Long.parseLong(token);
        } catch (final NumberFormatException e) {
            throw new IllegalArgumentException("invalid JSON number '" + token + "'");
        }
    }

    private void skipWhitespace() {
        while (pos < input.length() && Character.isWhitespace(input.charAt(pos))) {
            pos++;
        }
    }

    private char peek() {
        return pos >= input.length() ? '\0' : input.charAt(pos);
    }

    private void expect(final char expected) {
        if (pos >= input.length() || input.charAt(pos) != expected) {
            throw new IllegalArgumentException("expected '" + expected + "' at position " + pos);
        }
        pos++;
    }

    public static String escape(final String value) {
        final StringBuilder builder = new StringBuilder(value.length() + 2);
        builder.append('"');
        for (int i = 0; i < value.length(); ++i) {
            final char c = value.charAt(i);
            switch (c) {
                case '"':
                    builder.append("\\\"");
                    break;
                case '\\':
                    builder.append("\\\\");
                    break;
                case '\n':
                    builder.append("\\n");
                    break;
                case '\r':
                    builder.append("\\r");
                    break;
                case '\t':
                    builder.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        builder.append(String.format("\\u%04x", (int) c));
                    } else {
                        builder.append(c);
                    }
                    break;
            }
        }
        builder.append('"');
        return builder.toString();
    }
}
