package network.vonix.trimmy.trim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal SNBT parser sufficient for FTB Chunks team data files.
 *
 * <p>Supports compounds, lists, quoted/unquoted keys, quoted strings with escapes,
 * numbers (including L/f/d/s/b suffixes and underscores), booleans, typed arrays
 * ({@code [I; ...]}, {@code [L; ...]}, {@code [B; ...]}) and line comments.
 * Values are returned as {@link Map}&lt;String,Object&gt;, {@link List}&lt;Object&gt;,
 * {@link Long}, {@link Double}, {@link Boolean} or {@link String}.
 */
public final class SnbtParser {
    private final String input;
    private int pos;

    public SnbtParser(final String input) {
        this.input = input == null ? "" : input;
    }

    public Object parse() {
        skipWhitespace();
        if (pos >= input.length()) {
            throw new IllegalArgumentException("empty SNBT input");
        }
        final Object value = parseValue();
        skipWhitespace();
        if (pos < input.length()) {
            throw new IllegalArgumentException("unexpected trailing content at position " + pos);
        }
        return value;
    }

    private Object parseValue() {
        skipWhitespace();
        if (pos >= input.length()) {
            throw new IllegalArgumentException("unexpected end of SNBT input");
        }
        final char c = input.charAt(pos);
        if (c == '{') {
            return parseCompound();
        }
        if (c == '[') {
            return parseListOrArray();
        }
        if (c == '"' || c == '\'') {
            return parseQuotedString();
        }
        return parseUnquotedValue();
    }

    private Map<String, Object> parseCompound() {
        expect('{');
        final Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek() == '}') {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            final String key = parseKey();
            skipWhitespace();
            expect(':');
            final Object value = parseValue();
            map.put(key, value);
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
            if (c == '\0') {
                throw new IllegalArgumentException("unterminated compound");
            }
            // SNBT allows whitespace-separated entries without commas.
        }
    }

    private List<Object> parseListOrArray() {
        expect('[');
        skipWhitespace();
        if (pos + 1 < input.length() && input.charAt(pos + 1) == ';'
                && "BIL".indexOf(input.charAt(pos)) >= 0) {
            final char type = input.charAt(pos);
            pos += 2;
            final List<Object> values = new ArrayList<>();
            while (true) {
                skipWhitespace();
                if (peek() == ']') {
                    pos++;
                    return values;
                }
                final Object value = parseValue();
                if (type == 'B' && value instanceof Number) {
                    values.add((byte) ((Number) value).intValue());
                } else if (type == 'I' && value instanceof Number) {
                    values.add(((Number) value).intValue());
                } else {
                    values.add(value);
                }
                skipWhitespace();
                if (peek() == ',') {
                    pos++;
                    continue;
                }
                expect(']');
                return values;
            }
        }
        final List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek() == ']') {
            pos++;
            return list;
        }
        while (true) {
            list.add(parseValue());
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
            if (c == '\0') {
                throw new IllegalArgumentException("unterminated list");
            }
            // SNBT allows whitespace-separated entries without commas.
        }
    }

    private String parseKey() {
        skipWhitespace();
        final char c = peek();
        if (c == '"' || c == '\'') {
            return parseQuotedString();
        }
        final int start = pos;
        while (pos < input.length()) {
            final char ch = input.charAt(pos);
            if (Character.isWhitespace(ch) || ch == ':' || ch == '{' || ch == '}' || ch == '[' || ch == ']' || ch == ',') {
                break;
            }
            pos++;
        }
        if (pos == start) {
            throw new IllegalArgumentException("expected key at position " + pos);
        }
        return input.substring(start, pos);
    }

    private String parseQuotedString() {
        final char quote = input.charAt(pos++);
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length()) {
            final char c = input.charAt(pos++);
            if (c == quote) {
                return builder.toString();
            }
            if (c == '\\') {
                if (pos >= input.length()) {
                    throw new IllegalArgumentException("unterminated escape");
                }
                final char escaped = input.charAt(pos++);
                switch (escaped) {
                    case 'n':
                        builder.append('\n');
                        break;
                    case 't':
                        builder.append('\t');
                        break;
                    case 'r':
                        builder.append('\r');
                        break;
                    case 'b':
                        builder.append('\b');
                        break;
                    case 'f':
                        builder.append('\f');
                        break;
                    default:
                        builder.append(escaped);
                        break;
                }
            } else {
                builder.append(c);
            }
        }
        throw new IllegalArgumentException("unterminated quoted string");
    }

    private Object parseUnquotedValue() {
        final int start = pos;
        while (pos < input.length()) {
            final char c = input.charAt(pos);
            if (Character.isWhitespace(c) || c == ',' || c == '}' || c == ']' || c == ':' || c == '{' || c == '[') {
                break;
            }
            pos++;
        }
        if (pos == start) {
            throw new IllegalArgumentException("expected value at position " + pos);
        }
        final String token = input.substring(start, pos);
        if ("true".equalsIgnoreCase(token)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(token)) {
            return Boolean.FALSE;
        }
        final String cleaned = token.replace("_", "");
        if (cleaned.length() > 1) {
            final char last = Character.toLowerCase(cleaned.charAt(cleaned.length() - 1));
            final String number = cleaned.substring(0, cleaned.length() - 1);
            if (last == 'l' || last == 'i' || last == 's' || last == 'b') {
                try {
                    return Long.parseLong(stripIntegerSuffixPrefix(number));
                } catch (final NumberFormatException ignored) {
                    // fall through to other numeric forms
                }
            } else if (last == 'f' || last == 'd') {
                try {
                    return Double.parseDouble(number);
                } catch (final NumberFormatException ignored) {
                    // fall through
                }
            }
        }
        try {
            if (cleaned.contains(".") || cleaned.contains("e") || cleaned.contains("E")) {
                return Double.parseDouble(cleaned);
            }
            return Long.parseLong(cleaned);
        } catch (final NumberFormatException ignored) {
            return token;
        }
    }

    private static String stripIntegerSuffixPrefix(final String number) {
        if (number.startsWith("0x") || number.startsWith("0X")) {
            return number;
        }
        return number;
    }

    private void skipWhitespace() {
        while (pos < input.length()) {
            final char c = input.charAt(pos);
            if (Character.isWhitespace(c)) {
                pos++;
            } else if (c == '/' && pos + 1 < input.length() && input.charAt(pos + 1) == '/') {
                pos += 2;
                while (pos < input.length() && input.charAt(pos) != '\n') {
                    pos++;
                }
            } else {
                break;
            }
        }
    }

    private char peek() {
        if (pos >= input.length()) {
            return '\0';
        }
        return input.charAt(pos);
    }

    private void expect(final char expected) {
        if (pos >= input.length() || input.charAt(pos) != expected) {
            throw new IllegalArgumentException("expected '" + expected + "' at position " + pos);
        }
        pos++;
    }
}
