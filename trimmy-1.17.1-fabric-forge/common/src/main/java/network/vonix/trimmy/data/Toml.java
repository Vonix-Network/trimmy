package network.vonix.trimmy.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal dependency-free TOML reader for the Trimmy configuration.
 *
 * <p>Supports the subset Trimmy needs: comments, bare/quoted/dotted keys,
 * {@code [table]} headers, basic and literal strings, integers, floats,
 * booleans and arrays (inline or spanning several lines). Anything outside
 * that subset raises {@link IllegalArgumentException} so the caller can fall
 * back to defaults instead of silently mis-reading the file.
 *
 * <p>Values are returned as a flat map of dotted keys: a key {@code a.b} inside
 * table {@code [t]} is stored as {@code t.a.b}.
 */
public final class Toml {
    private final String input;
    private int pos;

    private Toml(final String input) {
        this.input = input == null ? "" : input;
    }

    /** Parses a TOML document into a flat map of dotted keys to values. */
    public static Map<String, Object> parse(final String input) {
        final Toml parser = new Toml(input);
        final Map<String, Object> values = new LinkedHashMap<>();
        parser.parseDocument(values);
        return values;
    }

    private void parseDocument(final Map<String, Object> values) {
        String table = "";
        while (true) {
            skipWhitespaceAndComments();
            if (pos >= input.length()) {
                return;
            }
            final char c = input.charAt(pos);
            if (c == '[') {
                table = parseTableHeader();
                continue;
            }
            if (c == '\r' || c == '\n') {
                pos++;
                continue;
            }
            final String key = parseKey();
            skipWhitespace();
            expect('=');
            skipWhitespace();
            final Object value = parseValue();
            values.put(table.isEmpty() ? key : table + "." + key, value);
            endOfLine();
        }
    }

    /**
     * Finishes a key/value line: optional trailing whitespace, an optional comment and
     * then the end of the line.
     */
    private void endOfLine() {
        skipWhitespace();
        if (pos < input.length() && input.charAt(pos) == '#') {
            while (pos < input.length() && input.charAt(pos) != '\n' && input.charAt(pos) != '\r') {
                pos++;
            }
        }
        if (pos >= input.length()) {
            return;
        }
        final char c = input.charAt(pos);
        if (c == '\n') {
            pos++;
            return;
        }
        if (c == '\r') {
            pos++;
            if (pos < input.length() && input.charAt(pos) == '\n') {
                pos++;
            }
            return;
        }
        throw new IllegalArgumentException("unexpected character '" + c + "' at position " + pos);
    }

    private String parseTableHeader() {
        expect('[');
        if (pos < input.length() && input.charAt(pos) == '[') {
            throw new IllegalArgumentException("array tables are not supported");
        }
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length() && input.charAt(pos) != ']') {
            builder.append(input.charAt(pos++));
        }
        expect(']');
        return builder.toString().trim();
    }

    private String parseKey() {
        skipWhitespace();
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length()) {
            final char c = input.charAt(pos);
            if (c == '"' || c == '\'') {
                builder.append(parseQuotedString());
                continue;
            }
            if (isBareKeyChar(c)) {
                builder.append(c);
                pos++;
                continue;
            }
            break;
        }
        if (builder.length() == 0) {
            throw new IllegalArgumentException("expected a key at position " + pos);
        }
        skipWhitespace();
        if (pos < input.length() && input.charAt(pos) == '.') {
            pos++;
            return builder + "." + parseKey();
        }
        return builder.toString();
    }

    private Object parseValue() {
        skipWhitespace();
        if (pos >= input.length()) {
            throw new IllegalArgumentException("expected a value at position " + pos);
        }
        final char c = input.charAt(pos);
        if (c == '"') {
            return parseBasicString();
        }
        if (c == '\'') {
            return parseLiteralString();
        }
        if (c == '[') {
            return parseArray();
        }
        if (input.startsWith("true", pos)) {
            pos += 4;
            return Boolean.TRUE;
        }
        if (input.startsWith("false", pos)) {
            pos += 5;
            return Boolean.FALSE;
        }
        return parseNumber();
    }

    private String parseBasicString() {
        expect('"');
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length()) {
            final char c = input.charAt(pos++);
            if (c == '"') {
                return builder.toString();
            }
            if (c == '\\') {
                if (pos >= input.length()) {
                    throw new IllegalArgumentException("unterminated escape in string");
                }
                final char escaped = input.charAt(pos++);
                switch (escaped) {
                    case '"': builder.append('"'); break;
                    case '\\': builder.append('\\'); break;
                    case 'b': builder.append('\b'); break;
                    case 'f': builder.append('\f'); break;
                    case 'n': builder.append('\n'); break;
                    case 'r': builder.append('\r'); break;
                    case 't': builder.append('\t'); break;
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
                        throw new IllegalArgumentException("invalid string escape \\" + escaped);
                }
            } else {
                builder.append(c);
            }
        }
        throw new IllegalArgumentException("unterminated string");
    }

    private String parseLiteralString() {
        expect('\'');
        final StringBuilder builder = new StringBuilder();
        while (pos < input.length()) {
            final char c = input.charAt(pos++);
            if (c == '\'') {
                return builder.toString();
            }
            builder.append(c);
        }
        throw new IllegalArgumentException("unterminated literal string");
    }

    private String parseQuotedString() {
        if (input.charAt(pos) == '"') {
            return parseBasicString();
        }
        return parseLiteralString();
    }

    private List<Object> parseArray() {
        expect('[');
        final List<Object> list = new ArrayList<>();
        while (true) {
            skipWhitespaceAndComments();
            if (pos >= input.length()) {
                throw new IllegalArgumentException("unterminated array");
            }
            final char c = input.charAt(pos);
            if (c == ']') {
                pos++;
                return list;
            }
            if (c == ',') {
                pos++;
                continue;
            }
            list.add(parseValue());
            skipWhitespaceAndComments();
            if (pos < input.length() && input.charAt(pos) == ',') {
                pos++;
            }
        }
    }

    private Object parseNumber() {
        final int start = pos;
        boolean floating = false;
        if (pos < input.length() && (input.charAt(pos) == '-' || input.charAt(pos) == '+')) {
            pos++;
        }
        if (pos < input.length() && input.charAt(pos) == '_') {
            throw new IllegalArgumentException("invalid number at position " + start);
        }
        while (pos < input.length()) {
            final char c = input.charAt(pos);
            if (c >= '0' && c <= '9') {
                pos++;
                continue;
            }
            if (c == '_') {
                pos++;
                continue;
            }
            if (c == '.' || c == 'e' || c == 'E') {
                floating = true;
                pos++;
                continue;
            }
            if ((c == '-' || c == '+') && floating && pos > start) {
                pos++;
                continue;
            }
            break;
        }
        if (pos == start) {
            throw new IllegalArgumentException("invalid value at position " + start);
        }
        final String token = input.substring(start, pos).replace("_", "");
        try {
            if (floating) {
                return Double.parseDouble(token);
            }
            return Long.parseLong(token);
        } catch (final NumberFormatException e) {
            throw new IllegalArgumentException("invalid number '" + token + "'");
        }
    }

    private void skipWhitespace() {
        while (pos < input.length() && (input.charAt(pos) == ' ' || input.charAt(pos) == '\t')) {
            pos++;
        }
    }

    private void skipWhitespaceAndComments() {
        while (pos < input.length()) {
            final char c = input.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                pos++;
                continue;
            }
            if (c == '#') {
                while (pos < input.length() && input.charAt(pos) != '\n' && input.charAt(pos) != '\r') {
                    pos++;
                }
                continue;
            }
            return;
        }
    }

    private void expect(final char expected) {
        if (pos >= input.length() || input.charAt(pos) != expected) {
            throw new IllegalArgumentException("expected '" + expected + "' at position " + pos);
        }
        pos++;
    }

    private static boolean isBareKeyChar(final char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                || c == '_' || c == '-';
    }

    /** Renders a value as a TOML literal string, escaping quotes and backslashes. */
    public static String quote(final String value) {
        final StringBuilder builder = new StringBuilder(value.length() + 2);
        builder.append('"');
        for (int i = 0; i < value.length(); ++i) {
            final char c = value.charAt(i);
            switch (c) {
                case '"': builder.append("\\\""); break;
                case '\\': builder.append("\\\\"); break;
                case '\n': builder.append("\\n"); break;
                case '\r': builder.append("\\r"); break;
                case '\t': builder.append("\\t"); break;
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
