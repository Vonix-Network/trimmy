package network.vonix.trimmy.region;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Read-only view of a region file header (4 KiB location table). Used for POI and
 * entity region files, where only whether a chunk has an entry and its sector count
 * matter for byte accounting and cleanup.
 */
public final class RegionHeader {
    public static final int HEADER_BYTES = 8192;
    public static final int SECTOR_BYTES = 4096;

    private final int[] locations;
    private final long fileLength;

    private RegionHeader(final int[] locations, final long fileLength) {
        this.locations = locations;
        this.fileLength = fileLength;
    }

    /**
     * Reads a region header; returns null when the file is missing, shorter than two
     * sectors, or contains out-of-range location entries.
     */
    public static RegionHeader readHeader(final Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return null;
        }
        try (final RandomAccessFile file = new RandomAccessFile(path.toFile(), "r")) {
            final long length = file.length();
            if (length < HEADER_BYTES) {
                return null;
            }
            final byte[] header = new byte[SECTOR_BYTES];
            file.readFully(header);
            final int[] locations = new int[1024];
            for (int i = 0; i < locations.length; ++i) {
                final int location = readInt(header, i * 4);
                locations[i] = location;
                if (location == 0) {
                    continue;
                }
                final int sectorOffset = location >>> 8;
                final int sectorCount = location & 0xFF;
                if (sectorOffset < 2 || sectorCount < 1
                        || (long) (sectorOffset + sectorCount) * SECTOR_BYTES > length) {
                    return null;
                }
            }
            return new RegionHeader(locations, length);
        } catch (final IOException e) {
            return null;
        }
    }

    public boolean hasChunk(final int chunkX, final int chunkZ) {
        final int slot = slot(chunkX, chunkZ);
        return slot >= 0 && locations[slot] != 0;
    }

    public int sectorCount(final int chunkX, final int chunkZ) {
        final int slot = slot(chunkX, chunkZ);
        return slot < 0 ? 0 : locations[slot] & 0xFF;
    }

    public int location(final int chunkX, final int chunkZ) {
        final int slot = slot(chunkX, chunkZ);
        return slot < 0 ? 0 : locations[slot];
    }

    public long fileLength() {
        return fileLength;
    }

    private static int slot(final int chunkX, final int chunkZ) {
        final int localX = chunkX & 31;
        final int localZ = chunkZ & 31;
        return localX + localZ * 32;
    }

    static int readInt(final byte[] bytes, final int offset) {
        return ((bytes[offset] & 0xFF) << 24)
                | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }
}
