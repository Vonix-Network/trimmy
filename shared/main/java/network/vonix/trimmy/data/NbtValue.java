package network.vonix.trimmy.data;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal immutable view of an NBT tag produced by {@link NbtReader}. Trimmy only needs
 * generic navigation for claim files and streaming extraction for chunk InhabitedTime.
 */
public final class NbtValue {
    public static final int END = 0;
    public static final int BYTE = 1;
    public static final int SHORT = 2;
    public static final int INT = 3;
    public static final int LONG = 4;
    public static final int FLOAT = 5;
    public static final int DOUBLE = 6;
    public static final int BYTE_ARRAY = 7;
    public static final int STRING = 8;
    public static final int LIST = 9;
    public static final int COMPOUND = 10;
    public static final int INT_ARRAY = 11;
    public static final int LONG_ARRAY = 12;

    private final int type;
    private final Object value;

    NbtValue(final int type, final Object value) {
        this.type = type;
        this.value = value;
    }

    public int type() {
        return type;
    }

    public boolean isCompound() {
        return type == COMPOUND;
    }

    public boolean isList() {
        return type == LIST;
    }

    public boolean isNumber() {
        return value instanceof Number;
    }

    public boolean isString() {
        return type == STRING;
    }

    public boolean isLongArray() {
        return type == LONG_ARRAY;
    }

    public long[] asLongArray() {
        if (!(value instanceof long[])) {
            throw new IllegalStateException("NBT tag is not a long array (type " + type + ")");
        }
        return ((long[]) value).clone();
    }

    public Map<String, NbtValue> asCompound() {
        if (!(value instanceof Map)) {
            throw new IllegalStateException("NBT tag is not a compound (type " + type + ")");
        }
        @SuppressWarnings("unchecked")
        final Map<String, NbtValue> map = (Map<String, NbtValue>) value;
        return map;
    }

    public List<NbtValue> asList() {
        if (!(value instanceof List)) {
            throw new IllegalStateException("NBT tag is not a list (type " + type + ")");
        }
        @SuppressWarnings("unchecked")
        final List<NbtValue> list = (List<NbtValue>) value;
        return list;
    }

    public NbtValue get(final String key) {
        return asCompound().get(key);
    }

    public int asInt() {
        if (!(value instanceof Number)) {
            throw new IllegalStateException("NBT tag is not numeric (type " + type + ")");
        }
        final long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalStateException("NBT numeric value out of int range");
        }
        return (int) number;
    }

    public long asLong() {
        if (!(value instanceof Number)) {
            throw new IllegalStateException("NBT tag is not numeric (type " + type + ")");
        }
        return ((Number) value).longValue();
    }

    public String asString() {
        if (!(value instanceof String)) {
            throw new IllegalStateException("NBT tag is not a string (type " + type + ")");
        }
        return (String) value;
    }

    static NbtValue compound(final Map<String, NbtValue> map) {
        return new NbtValue(COMPOUND, map);
    }

    static NbtValue list(final List<NbtValue> list) {
        return new NbtValue(LIST, list);
    }

    static NbtValue of(final int type, final Object value) {
        if (type == BYTE_ARRAY && value instanceof byte[]) {
            return new NbtValue(type, ((byte[]) value).clone());
        }
        if (type == INT_ARRAY && value instanceof int[]) {
            return new NbtValue(type, ((int[]) value).clone());
        }
        if (type == LONG_ARRAY && value instanceof long[]) {
            return new NbtValue(type, ((long[]) value).clone());
        }
        if (type == COMPOUND) {
            @SuppressWarnings("unchecked")
            final Map<String, NbtValue> source = (Map<String, NbtValue>) value;
            return new NbtValue(type, Collections.unmodifiableMap(new LinkedHashMap<>(source)));
        }
        if (type == LIST) {
            @SuppressWarnings("unchecked")
            final List<NbtValue> source = (List<NbtValue>) value;
            return new NbtValue(type, Collections.unmodifiableList(new ArrayList<>(source)));
        }
        return new NbtValue(type, value);
    }
}
