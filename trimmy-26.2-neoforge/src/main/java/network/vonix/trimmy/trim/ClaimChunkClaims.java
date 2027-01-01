package network.vonix.trimmy.trim;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/**
 * Reads ClaimChunk (Lupicus) 1.18+ claim data from {@code <world>/data/claimchunk.dat}.
 *
 * <p>The file is a big-endian DataOutput stream: version (100), a player UUID table,
 * a dimension id table (UTF-16 char arrays), then {@code [playerIdx, dimIdx, blockX,
 * blockY, blockZ]} entries. A claimed block position covers the chunk
 * ({@code floorDiv(x, 16)}, {@code floorDiv(z, 16)}).
 */
public final class ClaimChunkClaims implements ChunkClaims {
    public static final String PROVIDER = "claimchunk";
    public static final int EXPECTED_VERSION = 100;
    public static final ClaimChunkClaims EMPTY = new ClaimChunkClaims(Map.of(), 0);
    private static final int MAX_TABLE_SIZE = 1_000_000;

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private ClaimChunkClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static ClaimChunkClaims loadFile(final Path file, final String dimensionId) throws IOException {
        if (file == null || !Files.isRegularFile(file) || dimensionId == null) {
            return EMPTY;
        }
        try (final DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            final int version = in.readInt();
            if (version != EXPECTED_VERSION) {
                throw new IOException("unsupported ClaimChunk data version " + version + " (expected " + EXPECTED_VERSION + ")");
            }
            final int playerCount = readSize(in, "player table");
            for (int i = 0; i < playerCount; ++i) {
                in.readLong();
                in.readLong();
            }
            final int dimensionCount = readSize(in, "dimension table");
            final String[] dimensions = new String[dimensionCount];
            for (int i = 0; i < dimensionCount; ++i) {
                final int length = in.readInt();
                if (length < 0 || length > 1024) {
                    throw new IOException("invalid dimension name length " + length);
                }
                final StringBuilder builder = new StringBuilder(length);
                for (int c = 0; c < length; ++c) {
                    builder.append(in.readChar());
                }
                dimensions[i] = builder.toString();
            }
            final int positionCount = readSize(in, "claim table");
            final Map<Long, BitSet> claimed = new HashMap<>();
            int claims = 0;
            for (int i = 0; i < positionCount; ++i) {
                final int playerIndex = in.readInt();
                final int dimensionIndex = in.readInt();
                final int x = in.readInt();
                in.readInt(); // y is unused for chunk lookup
                final int z = in.readInt();
                if (playerIndex < 0 || playerIndex >= playerCount) {
                    throw new IOException("claim references invalid player index " + playerIndex);
                }
                if (dimensionIndex < 0 || dimensionIndex >= dimensionCount) {
                    throw new IOException("claim references invalid dimension index " + dimensionIndex);
                }
                if (!dimensionId.equals(dimensions[dimensionIndex])) {
                    continue;
                }
                addChunk(claimed, Math.floorDiv(x, 16), Math.floorDiv(z, 16));
                claims++;
            }
            return claims == 0 ? EMPTY : new ClaimChunkClaims(claimed, claims);
        } catch (final EOFException e) {
            throw new IOException("truncated ClaimChunk data", e);
        }
    }

    private static int readSize(final DataInputStream in, final String table) throws IOException {
        final int size = in.readInt();
        if (size < 0 || size > MAX_TABLE_SIZE) {
            throw new IOException("invalid " + table + " size " + size);
        }
        return size;
    }

    private static void addChunk(final Map<Long, BitSet> claimed, final int chunkX, final int chunkZ) {
        final long key = regionKey(chunkX >> 5, chunkZ >> 5);
        claimed.computeIfAbsent(key, ignored -> new BitSet(1024))
                .set((chunkX & 31) + (chunkZ & 31) * 32);
    }

    @Override
    public boolean isClaimed(final int chunkX, final int chunkZ) {
        final BitSet bits = claimedByRegion.get(regionKey(chunkX >> 5, chunkZ >> 5));
        return bits != null && bits.get((chunkX & 31) + (chunkZ & 31) * 32);
    }

    @Override
    public String providerName() {
        return PROVIDER;
    }

    @Override
    public int claimCount() {
        return claimCount;
    }

    public boolean isEmpty() {
        return claimCount == 0;
    }

    private static long regionKey(final int regionX, final int regionZ) {
        return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
    }
}
