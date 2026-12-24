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
 */
public final class RegionFileReader implements Closeable {
    public static final int HEADER_BYTES = 8192;
    public static final int SECTOR_BYTES = 4096;
    private static final int MAX_CHUNK_BYTES = 64 * 1024 * 1024;

    private final Path file;
    private final RandomAccessFile raf;
    private final long fileLength;
    private final int[] locations = new int[1024];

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
        raf.seek(sectorStart);
        final int length = raf.readInt();
        final int compression = raf.readUnsignedByte();
        if (length < 1) {
            throw new IOException("invalid chunk length in slot " + slot + " of " + file);
        }
        if ((compression & 0x80) == 0 && sectorStart + 4L + length > fileLength) {
            throw new IOException("chunk payload exceeds end of file in slot " + slot + " of " + file
                    + " (length=" + length + ", sectors=" + sectorCount + ", fileLength=" + fileLength + ")");
        }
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
        raf.seek(((long) (location >>> 8)) * SECTOR_BYTES + 4L);
        return (raf.readUnsignedByte() & 0x80) != 0;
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
        raf.seek(sectorStart);
        final int length = raf.readInt();
        final int compressionByte = raf.readUnsignedByte();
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
            raf.readFully(compressed);
        }
        final byte[] nbt = decompress(compressed, compression);
        return NbtReader.readRootLongBytes(nbt, false, "InhabitedTime");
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
