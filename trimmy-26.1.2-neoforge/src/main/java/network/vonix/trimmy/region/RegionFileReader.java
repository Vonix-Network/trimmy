package network.vonix.trimmy.region;

import network.vonix.trimmy.data.NbtReader;

import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Original region-file chunk reader for 1.18.2 worlds. Validates the 4 KiB location
 * header on construction and extracts chunk InhabitedTime without loading the whole
 * region into memory.
 *
 * <p>Performance: the location table is parsed once; chunk payloads are read through a
 * per-instance sector buffer so the hot scan loop does not issue one small syscall per
 * chunk. The buffer is only consulted for reads that fit in it and is invalidated on
 * every seek, so results are byte-identical to a plain seek+read.
 */
public final class RegionFileReader implements Closeable {
    public static final int HEADER_BYTES = 8192;
    public static final int SECTOR_BYTES = 4096;
    private static final int MAX_CHUNK_BYTES = 64 * 1024 * 1024;
    /** Size of the read-ahead window used for the hot chunk-scan path. */
    private static final int READ_BUFFER_BYTES = 64 * 1024;

    private final Path file;
    private final RandomAccessFile raf;
    private final long fileLength;
    private final int[] locations = new int[1024];
    /** Reusable read-ahead window; null until the first buffered read. */
    private byte[] readBuffer;
    private long readBufferStart = -1L;
    private int readBufferLength;

    public RegionFileReader(final Path file) throws IOException {
        this.file = file;
        this.raf = new RandomAccessFile(file.toFile(), "r");
        try {
            this.fileLength = raf.length();
            if (fileLength < HEADER_BYTES) {
                throw new IOException("region file shorter than header: " + file);
            }
            final byte[] header = new byte[SECTOR_BYTES];
            raf.readFully(header);
            for (int i = 0; i < locations.length; ++i) {
                final int location = RegionHeader.readInt(header, i * 4);
                locations[i] = location;
                if (location == 0) {
                    continue;
                }
                validateLocation(location, i);
            }
        } catch (final IOException | RuntimeException e) {
            raf.close();
            throw e;
        }
    }

    private void validateLocation(final int location, final int slot) throws IOException {
        final int sectorOffset = location >>> 8;
        final int sectorCount = location & 0xFF;
        if (sectorOffset < 2 || sectorCount < 1
                || (long) sectorOffset * SECTOR_BYTES + 5L > fileLength) {
            throw new IOException("invalid region location entry in slot " + slot + " of " + file
                    + " (offset=" + sectorOffset + ", sectors=" + sectorCount + ", fileLength=" + fileLength + ")");
        }
        final long sectorStart = (long) sectorOffset * SECTOR_BYTES;
        final byte[] header = new byte[5];
        readFullyAt(sectorStart, header, header.length);
        final int length = ((header[0] & 0xFF) << 24) | ((header[1] & 0xFF) << 16)
                | ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
        final int compression = header[4] & 0xFF;
        if (length < 1) {
            throw new IOException("invalid chunk length in slot " + slot + " of " + file);
        }
        if ((compression & 0x80) == 0 && sectorStart + 4L + length > fileLength) {
            throw new IOException("chunk payload exceeds end of file in slot " + slot + " of " + file
                    + " (length=" + length + ", sectors=" + sectorCount + ", fileLength=" + fileLength + ")");
        }
    }

    /**
     * Reads {@code length} bytes at {@code position} through a reusable buffer so the
     * chunk-scan loop does not issue a small syscall per chunk. Falls back to a plain
     * positional read for payloads larger than the window. Results are byte-identical.
     */
    private void readFullyAt(final long position, final byte[] target, final int length) throws IOException {
        if (length <= READ_BUFFER_BYTES) {
            if (readBuffer == null) {
                readBuffer = new byte[READ_BUFFER_BYTES];
            }
            if (readBufferStart < 0 || position < readBufferStart
                    || position + length > readBufferStart + readBufferLength) {
                raf.seek(position);
                readBufferStart = position;
                readBufferLength = 0;
                final int wanted = (int) Math.max(0L, Math.min(READ_BUFFER_BYTES, fileLength - position));
                while (readBufferLength < wanted) {
                    final int read = raf.read(readBuffer, readBufferLength, wanted - readBufferLength);
                    if (read < 0) {
                        break;
                    }
                    readBufferLength += read;
                }
            }
            final int offset = (int) (position - readBufferStart);
            if (offset < 0 || offset + length > readBufferLength) {
                throw new IOException("unexpected end of region file " + file + " at " + position);
            }
            System.arraycopy(readBuffer, offset, target, 0, length);
            return;
        }
        raf.seek(position);
        raf.readFully(target, 0, length);
    }

    public boolean hasChunk(final int chunkX, final int chunkZ) {
        return locations[slot(chunkX, chunkZ)] != 0;
    }

    public int location(final int chunkX, final int chunkZ) {
        return locations[slot(chunkX, chunkZ)];
    }

    public int sectorCount(final int chunkX, final int chunkZ) {
        return locations[slot(chunkX, chunkZ)] & 0xFF;
    }

    public boolean isExternal(final int chunkX, final int chunkZ) throws IOException {
        final int location = locations[slot(chunkX, chunkZ)];
        if (location == 0) {
            return false;
        }
        final byte[] flag = new byte[1];
        readFullyAt(((long) (location >>> 8)) * SECTOR_BYTES + 4L, flag, 1);
        return (flag[0] & 0x80) != 0;
    }

    /**
     * Reads the chunk's NBT and returns its top-level InhabitedTime long (0 if absent).
     * Throws IOException for unsupported/corrupt chunk data so the caller can skip the
     * whole region fail-safe.
     */
    public long readInhabitedTime(final int chunkX, final int chunkZ) throws IOException {
        final int location = locations[slot(chunkX, chunkZ)];
        if (location == 0) {
            return 0L;
        }
        final int sectorOffset = location >>> 8;
        final int sectorCount = location & 0xFF;
        final long sectorStart = (long) sectorOffset * SECTOR_BYTES;
        if (sectorStart + 5L > fileLength) {
            throw new IOException("truncated chunk header for chunk " + chunkX + "," + chunkZ);
        }
        final byte[] header = new byte[5];
        readFullyAt(sectorStart, header, header.length);
        final int length = ((header[0] & 0xFF) << 24) | ((header[1] & 0xFF) << 16)
                | ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
        final int compressionByte = header[4] & 0xFF;
        final int compression = compressionByte & 0x7F;
        if (length < 1 || length > MAX_CHUNK_BYTES) {
            throw new IOException("invalid chunk length " + length + " for chunk " + chunkX + "," + chunkZ);
        }
        final byte[] compressed;
        if ((compressionByte & 0x80) != 0) {
            final Path external = file.getParent().resolve("c." + chunkX + "." + chunkZ + ".mcc");
            if (!Files.isRegularFile(external)) {
                throw new IOException("missing external chunk file " + external);
            }
            compressed = Files.readAllBytes(external);
        } else {
            if (sectorStart + 4L + length > fileLength) {
                throw new IOException("chunk payload exceeds end of file for chunk " + chunkX + "," + chunkZ
                        + " (length=" + length + ", sectors=" + sectorCount + ", fileLength=" + fileLength + ")");
            }
            compressed = new byte[length - 1];
            readFullyAt(sectorStart + 5L, compressed, compressed.length);
        }
        final byte[] nbt = decompress(compressed, compression);
        return NbtReader.readChunkInhabitedTimeBytes(nbt, false);
    }

    private static byte[] decompress(final byte[] data, final int compression) throws IOException {
        switch (compression) {
            case 1:
                try (final GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) {
                    return in.readAllBytes();
                }
            case 2:
                try (final InflaterInputStream in = new InflaterInputStream(new ByteArrayInputStream(data))) {
                    return in.readAllBytes();
                }
            case 3:
                return data;
            case 4:
                throw new IOException("LZ4 region compression is not supported by Trimmy");
            default:
                throw new IOException("unsupported region compression type " + compression);
        }
    }

    private static int slot(final int chunkX, final int chunkZ) {
        return (chunkX & 31) + (chunkZ & 31) * 32;
    }

    @Override
    public void close() throws IOException {
        raf.close();
    }
}
