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
 * Reads Cadmus (terrarium-earth/Cadmus, 1.19.4+) claim save data without a compile-time
 * dependency.
 *
 * <p>Path: {@code <dimension folder>/data/cadmus_claims.dat} (gzip NBT SavedData).
 * Supported layouts:
 * <ul>
 *   <li>Cadmus 1.x (1.19.4/1.20.1): root keys prefixed {@code p:}/{@code t:}/{@code a:}
 *       mapping to either a {@code LONG_ARRAY} of packed {@code BlockPos.asLong(chunkX,
 *       type, chunkZ)} values or a legacy compound keyed by chunk-pos long strings.</li>
 *   <li>Cadmus 2.x (1.21+): root keys are team-provider ids whose compound values map
 *       team UUID strings to {@code LONG_ARRAY}s of packed {@code BlockPos.asLong(x,
 *       loaded, z)} chunk positions.</li>
 * </ul>
 * Every listed chunk is protected regardless of claim type/force-load flag.
 */
public final class CadmusClaims implements ChunkClaims {
    public static final String PROVIDER = "cadmus";
    public static final String FILE_NAME = "cadmus_claims.dat";
    public static final CadmusClaims EMPTY = new CadmusClaims(Map.of(), 0);

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private CadmusClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static CadmusClaims load(final Path dimensionDirectory) throws IOException {
        if (dimensionDirectory == null) {
            return EMPTY;
        }
        return loadFile(dimensionDirectory.resolve("data").resolve(FILE_NAME));
    }

    public static CadmusClaims loadFile(final Path file) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return EMPTY;
        }
        try {
            final byte[] bytes = Files.readAllBytes(file);
            final NbtValue root = NbtReader.readBytes(bytes, NbtReader.looksGzip(bytes));
            if (!root.isCompound()) {
                throw new IOException("expected a compound root tag");
            }
            final Map<Long, BitSet> claimed = new HashMap<>();
            int total = 0;
            for (final Map.Entry<String, NbtValue> entry : root.asCompound().entrySet()) {
                final String key = entry.getKey();
                final NbtValue value = entry.getValue();
                if (key.startsWith("p:") || key.startsWith("t:") || key.startsWith("a:")) {
                    total += readLegacyEntry(value, claimed, file);
                } else if (value.isCompound()) {
                    // Cadmus 2.x: provider compound -> team UUID -> chunk long array/legacy map
                    for (final Map.Entry<String, NbtValue> team : value.asCompound().entrySet()) {
                        total += readLegacyEntry(team.getValue(), claimed, file);
                    }
                }
            }
            return total == 0 ? EMPTY : new CadmusClaims(claimed, total);
        } catch (final RuntimeException | IOException e) {
            throw new IOException("invalid Cadmus claim data in " + file + ": " + describe(e), e);
        }
    }

    private static int readLegacyEntry(final NbtValue value, final Map<Long, BitSet> claimed,
                                       final Path file) throws IOException {
        if (value.isLongArray()) {
            final long[] packed = value.asLongArray();
            for (final long position : packed) {
                final int[] coords = decodeBlockPos(position);
                addChunk(claimed, coords[0], coords[2]);
            }
            return packed.length;
        }
        if (value.isCompound()) {
            int count = 0;
            for (final String chunkKey : value.asCompound().keySet()) {
                final long packedPos;
                try {
                    packedPos = Long.parseLong(chunkKey);
                } catch (final NumberFormatException e) {
                    throw new IOException("invalid legacy Cadmus chunk key '" + chunkKey + "' in " + file);
                }
                final long x = packedPos >> 32;
                final long z = packedPos & 0xFFFFFFFFL;
                if (z > Integer.MAX_VALUE) {
                    // cast to signed int chunk coordinate
                }
                addChunk(claimed, (int) x, (int) (long) z);
                count++;
            }
            return count;
        }
        throw new IOException("unsupported Cadmus claim entry in " + file);
    }

    /** Decode Minecraft BlockPos.asLong: x (26 bits signed), z (26 bits signed), y (12 bits). */
    static int[] decodeBlockPos(final long packed) {
        int x = (int) ((packed >> 38) & 0x3FFFFFFL);
        if ((x & 0x2000000) != 0) {
            x -= 0x4000000;
        }
        int z = (int) ((packed >> 12) & 0x3FFFFFFL);
        if ((z & 0x2000000) != 0) {
            z -= 0x4000000;
        }
        int y = (int) (packed & 0xFFFL);
        if ((y & 0x800) != 0) {
            y -= 0x1000;
        }
        return new int[]{x, y, z};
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
