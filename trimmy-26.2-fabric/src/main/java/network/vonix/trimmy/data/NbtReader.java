package network.vonix.trimmy.data;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

/**
 * Original, dependency-free NBT reader written for Trimmy.
 *
 * <p>Two entry points:
 * <ul>
 *     <li>{@link #read(InputStream, boolean)} builds a small generic tree (used for OPAC
 *         claim files);</li>
 *     <li>{@link #readRootLong(InputStream, boolean, String)} streams through a root
 *         compound without allocating section data, extracting one top-level long (used
 *         for chunk InhabitedTime).</li>
 * </ul>
 */
public final class NbtReader {
    private static final int MAX_DEPTH = 512;
    private static final int MAX_COLLECTION_SIZE = 16_000_000;
    private static final int MAX_STRING_LENGTH = 1_048_576;

    private NbtReader() {
    }

    public static NbtValue read(final InputStream raw, final boolean gzip) throws IOException {
        final InputStream input = gzip ? new GZIPInputStream(raw) : raw;
        try (final DataInputStream in = new DataInputStream(input)) {
            final int rootType = in.readUnsignedByte();
            if (rootType != NbtValue.COMPOUND) {
                throw new IOException("NBT root is not a compound (type " + rootType + ")");
            }
            readString(in);
            return readPayload(in, NbtValue.COMPOUND, 0);
        } catch (final EOFException e) {
            throw new IOException("truncated NBT data", e);
        }
    }

    /**
     * Returns the top-level long value of {@code name} in the root compound, or 0 when
     * the key is absent. Does not build objects for nested tags.
     */
    public static long readRootLong(final InputStream raw, final boolean gzip, final String name) throws IOException {
        final InputStream input = gzip ? new GZIPInputStream(raw) : raw;
        try (final DataInputStream in = new DataInputStream(input)) {
            final int rootType = in.readUnsignedByte();
            if (rootType != NbtValue.COMPOUND) {
                throw new IOException("NBT root is not a compound (type " + rootType + ")");
            }
            readString(in);
            while (true) {
                final int type = in.readUnsignedByte();
                if (type == NbtValue.END) {
                    return 0L;
                }
                final String tagName = readString(in);
                if (type == NbtValue.LONG && name.equals(tagName)) {
                    return in.readLong();
                }
                skipPayload(in, type, 1);
            }
        } catch (final EOFException e) {
            throw new IOException("truncated NBT data", e);
        }
    }

    public static NbtValue readBytes(final byte[] bytes, final boolean gzip) throws IOException {
        try (final InputStream input = new ByteArrayInputStream(bytes)) {
            return read(input, gzip);
        }
    }

    /**
     * Returns the chunk's InhabitedTime, supporting both the modern top-level
     * {@code InhabitedTime} long (1.18+) and the pre-1.18 layout where it lives inside
     * the root {@code Level} compound. Returns 0 when absent, so old chunks without the
     * field are treated as uninhabited (matching vanilla behavior).
     */
    public static long readChunkInhabitedTimeBytes(final byte[] bytes, final boolean gzip) throws IOException {
        try (final InputStream input = new BufferedInputStream(new ByteArrayInputStream(bytes))) {
            return readChunkInhabitedTime(input, gzip);
        }
    }

    public static long readChunkInhabitedTime(final InputStream raw, final boolean gzip) throws IOException {
        final InputStream input = gzip ? new GZIPInputStream(raw) : raw;
        try (final DataInputStream in = new DataInputStream(input)) {
            final int rootType = in.readUnsignedByte();
            if (rootType != NbtValue.COMPOUND) {
                throw new IOException("NBT root is not a compound (type " + rootType + ")");
            }
            readString(in);
            while (true) {
                final int type = in.readUnsignedByte();
                if (type == NbtValue.END) {
                    return 0L;
                }
                final String tagName = readString(in);
                if (type == NbtValue.LONG && "InhabitedTime".equals(tagName)) {
                    return in.readLong();
                }
                if (type == NbtValue.COMPOUND && "Level".equals(tagName)) {
                    return readLevelInhabitedTime(in);
                }
                skipPayload(in, type, 1);
            }
        } catch (final EOFException e) {
            throw new IOException("truncated NBT data", e);
        }
    }

    private static long readLevelInhabitedTime(final DataInputStream in) throws IOException {
        while (true) {
            final int type = in.readUnsignedByte();
            if (type == NbtValue.END) {
                return 0L;
            }
            final String tagName = readString(in);
            if (type == NbtValue.LONG && "InhabitedTime".equals(tagName)) {
                return in.readLong();
            }
            skipPayload(in, type, 1);
        }
    }

    public static long readRootLongBytes(final byte[] bytes, final boolean gzip, final String name) throws IOException {
        try (final InputStream input = new BufferedInputStream(new ByteArrayInputStream(bytes))) {
            return readRootLong(input, gzip, name);
        }
    }

    public static boolean looksGzip(final byte[] bytes) {
        return bytes.length >= 2 && (bytes[0] & 0xFF) == 0x1F && (bytes[1] & 0xFF) == 0x8B;
    }

    private static NbtValue readPayload(final DataInputStream in, final int type, final int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT nesting too deep");
        }
        switch (type) {
            case NbtValue.BYTE:
                return NbtValue.of(type, in.readByte());
            case NbtValue.SHORT:
                return NbtValue.of(type, in.readShort());
            case NbtValue.INT:
                return NbtValue.of(type, in.readInt());
            case NbtValue.LONG:
                return NbtValue.of(type, in.readLong());
            case NbtValue.FLOAT:
                return NbtValue.of(type, in.readFloat());
            case NbtValue.DOUBLE:
                return NbtValue.of(type, in.readDouble());
            case NbtValue.BYTE_ARRAY:
                return NbtValue.of(type, readByteArray(in));
            case NbtValue.STRING:
                return NbtValue.of(type, readString(in));
            case NbtValue.LIST: {
                final int elementType = in.readUnsignedByte();
                final int length = readLength(in);
                if (elementType == NbtValue.END && length > 0) {
                    throw new IOException("NBT list of END with non-zero length");
                }
                final List<NbtValue> values = new ArrayList<>(Math.min(length, 1024));
                for (int i = 0; i < length; ++i) {
                    values.add(readPayload(in, elementType, depth + 1));
                }
                return NbtValue.list(values);
            }
            case NbtValue.COMPOUND: {
                final Map<String, NbtValue> values = new LinkedHashMap<>();
                while (true) {
                    final int childType = in.readUnsignedByte();
                    if (childType == NbtValue.END) {
                        return NbtValue.compound(values);
                    }
                    final String childName = readString(in);
                    values.put(childName, readPayload(in, childType, depth + 1));
                }
            }
            case NbtValue.INT_ARRAY: {
                final int length = readLength(in);
                final int[] values = new int[length];
                for (int i = 0; i < length; ++i) {
                    values[i] = in.readInt();
                }
                return NbtValue.of(type, values);
            }
            case NbtValue.LONG_ARRAY: {
                final int length = readLength(in);
                final long[] values = new long[length];
                for (int i = 0; i < length; ++i) {
                    values[i] = in.readLong();
                }
                return NbtValue.of(type, values);
            }
            default:
                throw new IOException("unknown NBT tag type " + type);
        }
    }

    private static void skipPayload(final DataInputStream in, final int type, final int depth) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new IOException("NBT nesting too deep");
        }
        switch (type) {
            case NbtValue.BYTE:
                in.skipBytes(1);
                break;
            case NbtValue.SHORT:
                in.skipBytes(2);
                break;
            case NbtValue.INT:
            case NbtValue.FLOAT:
                in.skipBytes(4);
                break;
            case NbtValue.LONG:
            case NbtValue.DOUBLE:
                in.skipBytes(8);
                break;
            case NbtValue.BYTE_ARRAY:
                skipFully(in, readLength(in));
                break;
            case NbtValue.STRING:
                skipFully(in, readStringLength(in));
                break;
            case NbtValue.LIST: {
                final int elementType = in.readUnsignedByte();
                final int length = readLength(in);
                if (elementType == NbtValue.END && length > 0) {
                    throw new IOException("NBT list of END with non-zero length");
                }
                for (int i = 0; i < length; ++i) {
                    skipPayload(in, elementType, depth + 1);
                }
                break;
            }
            case NbtValue.COMPOUND:
                while (true) {
                    final int childType = in.readUnsignedByte();
                    if (childType == NbtValue.END) {
                        break;
                    }
                    skipString(in);
                    skipPayload(in, childType, depth + 1);
                }
                break;
            case NbtValue.INT_ARRAY:
                skipFully(in, (long) readLength(in) * 4L);
                break;
            case NbtValue.LONG_ARRAY:
                skipFully(in, (long) readLength(in) * 8L);
                break;
            default:
                throw new IOException("unknown NBT tag type " + type);
        }
    }

    private static byte[] readByteArray(final DataInputStream in) throws IOException {
        final int length = readLength(in);
        final byte[] values = new byte[length];
        in.readFully(values);
        return values;
    }

    private static String readString(final DataInputStream in) throws IOException {
        final int length = readStringLength(in);
        final byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static int readStringLength(final DataInputStream in) throws IOException {
        final int length = in.readUnsignedShort();
        if (length > MAX_STRING_LENGTH) {
            throw new IOException("NBT string too long: " + length);
        }
        return length;
    }

    private static void skipString(final DataInputStream in) throws IOException {
        skipFully(in, readStringLength(in));
    }

    private static int readLength(final DataInputStream in) throws IOException {
        final int length = in.readInt();
        if (length < 0 || length > MAX_COLLECTION_SIZE) {
            throw new IOException("invalid NBT collection length " + length);
        }
        return length;
    }

    private static void skipFully(final DataInputStream in, final long bytes) throws IOException {
        if (bytes < 0 || bytes > Integer.MAX_VALUE) {
            throw new IOException("invalid NBT skip length " + bytes);
        }
        int remaining = (int) bytes;
        while (remaining > 0) {
            final int skipped = in.skipBytes(remaining);
            if (skipped <= 0) {
                if (in.read() < 0) {
                    throw new EOFException("truncated NBT data");
                }
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }
}
