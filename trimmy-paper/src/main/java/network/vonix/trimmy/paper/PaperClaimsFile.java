package network.vonix.trimmy.paper;

import network.vonix.trimmy.data.Json;
import network.vonix.trimmy.trim.ChunkClaims;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional generic claim protection for Paper servers: {@code plugins/Trimmy/claims.json}
 * is a JSON array of claim rectangles:
 * {@code [{"world":"world","minX":0,"maxX":15,"minZ":0,"maxZ":15}]} (block coords,
 * inclusive; or minChunkX/maxChunkX/minChunkZ/maxChunkZ chunk coords).
 */
public final class PaperClaimsFile implements ChunkClaims {
    public static final String PROVIDER = "claimsfile";
    public static final String FILE_NAME = "claims.json";

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private PaperClaimsFile(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static PaperClaimsFile load(final Path pluginDataDirectory, final String worldName) throws IOException {
        if (pluginDataDirectory == null) {
            return new PaperClaimsFile(Map.of(), 0);
        }
        final Path file = pluginDataDirectory.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return new PaperClaimsFile(Map.of(), 0);
        }
        try {
            final Object root = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (!(root instanceof List)) {
                throw new IOException("expected a JSON array");
            }
            final Map<Long, BitSet> claimed = new HashMap<>();
            int count = 0;
            for (final Object item : (List<?>) root) {
                if (!(item instanceof Map)) {
                    throw new IOException("claim entry is not an object");
                }
                @SuppressWarnings("unchecked")
                final Map<String, Object> entry = (Map<String, Object>) item;
                final Object worldValue = entry.get("world");
                if (worldValue != null && !worldName.equals(String.valueOf(worldValue))) {
                    continue;
                }
                final int minChunkX;
                final int maxChunkX;
                final int minChunkZ;
                final int maxChunkZ;
                if (entry.containsKey("minChunkX")) {
                    minChunkX = intValue(entry.get("minChunkX"));
                    maxChunkX = intValue(entry.get("maxChunkX"));
                    minChunkZ = intValue(entry.get("minChunkZ"));
                    maxChunkZ = intValue(entry.get("maxChunkZ"));
                } else {
                    minChunkX = intValue(entry.get("minX")) >> 4;
                    maxChunkX = intValue(entry.get("maxX")) >> 4;
                    minChunkZ = intValue(entry.get("minZ")) >> 4;
                    maxChunkZ = intValue(entry.get("maxZ")) >> 4;
                }
                for (int cx = Math.min(minChunkX, maxChunkX); cx <= Math.max(minChunkX, maxChunkX); ++cx) {
                    for (int cz = Math.min(minChunkZ, maxChunkZ); cz <= Math.max(minChunkZ, maxChunkZ); ++cz) {
                        final long key = ((long) (cx >> 5) << 32) | ((cz >> 5) & 0xFFFFFFFFL);
                        claimed.computeIfAbsent(key, ignored -> new BitSet(1024))
                                .set((cx & 31) + (cz & 31) * 32);
                    }
                }
                count++;
            }
            return count == 0 ? new PaperClaimsFile(Map.of(), 0) : new PaperClaimsFile(claimed, count);
        } catch (final RuntimeException | IOException e) {
            throw new IOException("invalid " + FILE_NAME + " in " + file + ": "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
    }

    private static int intValue(final Object value) {
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("expected number, got " + value);
        }
        final long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("number out of range");
        }
        return (int) number;
    }

    @Override
    public boolean isClaimed(final int chunkX, final int chunkZ) {
        final BitSet bits = claimedByRegion.get(((long) (chunkX >> 5) << 32) | ((chunkZ >> 5) & 0xFFFFFFFFL));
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
}
