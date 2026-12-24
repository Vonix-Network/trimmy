package network.vonix.trimmy.trim;

import network.vonix.trimmy.data.NbtReader;
import network.vonix.trimmy.data.NbtValue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

/**
 * Protects chunks force-loaded by vanilla {@code /forceload} or Forge/NeoForge's
 * chunk manager. Stored per dimension in {@code <dimension folder>/data/chunks.dat}
 * as gzip NBT: root {@code data} compound containing a {@code Forced} long array of
 * {@code ChunkPos.asLong(x, z)} values. Some versions/loaders write {@code Forced}
 * directly at root; both layouts are accepted.
 */
public final class ForcedChunksClaims implements ChunkClaims {
    public static final String PROVIDER = "forceload";
    public static final String FILE_NAME = "chunks.dat";
    public static final ForcedChunksClaims EMPTY = new ForcedChunksClaims(Map.of(), 0);

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private ForcedChunksClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static ForcedChunksClaims load(final Path dimensionDirectory) throws IOException {
        if (dimensionDirectory == null) {
            return EMPTY;
        }
        return loadFile(dimensionDirectory.resolve("data").resolve(FILE_NAME));
    }

    public static ForcedChunksClaims loadFile(final Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return EMPTY;
        }
        try {
            final byte[] bytes = Files.readAllBytes(file);
            final NbtValue root = NbtReader.readBytes(bytes, NbtReader.looksGzip(bytes));
            if (!root.isCompound()) {
                throw new IOException("expected a compound root tag");
            }
            NbtValue forced = root.get("Forced");
            if (forced == null) {
                final NbtValue data = root.get("data");
                if (data == null) {
                    return EMPTY;
                }
                if (!data.isCompound()) {
                    throw new IOException("'data' is not a compound");
                }
                forced = data.get("Forced");
            }
            if (forced == null) {
                return EMPTY;
            }
            if (!forced.isLongArray()) {
                throw new IOException("'Forced' is not a long array");
            }
            final long[] values = forced.asLongArray();
            final Map<Long, BitSet> claimed = new HashMap<>();
            for (final long value : values) {
                final int chunkX = (int) (value >> 32);
                final int chunkZ = (int) value;
                addChunk(claimed, chunkX, chunkZ);
            }
            return values.length == 0 ? EMPTY : new ForcedChunksClaims(claimed, values.length);
        } catch (final RuntimeException | IOException e) {
            throw new IOException("invalid force-loaded chunk data in " + file + ": " + describe(e), e);
        }
    }

    private static String describe(final Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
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
