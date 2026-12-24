package network.vonix.trimmy.trim;

import network.vonix.trimmy.data.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads Flan (Flemmli97) 1.11.x claim JSON files directly from disk so a trim can
 * skip claimed chunks without depending on Flan at compile time.
 *
 * <p>Flan stores claims per dimension in {@code <dimension storage folder>/data/claims}
 * (for the overworld: {@code <world>/data/claims}). Every {@code *.json} file is a
 * JSON array of claim objects. A claim's bounds live in {@code PosxXzZY} as
 * {@code [minX, maxX, minZ, maxZ, minY]} and nested {@code SubClaims} are inside the
 * parent's array. A chunk is claimed when it overlaps the block box, matching Flan's
 * own {@code minX >> 4 .. maxX >> 4} chunk mapping.
 */
public final class FlanClaims implements ChunkClaims {
    private static final long MAX_CLAIM_CHUNKS = 10_000_000L;
    public static final FlanClaims EMPTY = new FlanClaims(Map.of(), 0);

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private FlanClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static FlanClaims loadDirectory(final Path claimsDirectory) throws IOException {
        if (claimsDirectory == null || !Files.isDirectory(claimsDirectory)) {
            return EMPTY;
        }
        final List<Path> files;
        try (final Stream<Path> walk = Files.walk(claimsDirectory)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".json"))
                    .sorted(Comparator.comparing(Path::toString))
                    .collect(Collectors.toList());
        }
        final Map<Long, BitSet> claimed = new HashMap<>();
        int claims = 0;
        for (final Path file : files) {
            try {
                final Object root = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
                if (root == null) {
                    continue;
                }
                if (!(root instanceof List)) {
                    throw new IOException("expected a JSON array in " + file);
                }
                for (final Object element : (List<?>) root) {
                    if (!(element instanceof Map)) {
                        continue;
                    }
                    claims += readClaim(element, claimed, file);
                }
            } catch (final RuntimeException e) {
                throw new IOException("invalid Flan claim data in " + file + ": " + e.getMessage(), e);
            }
        }
        return claims == 0 ? EMPTY : new FlanClaims(claimed, claims);
    }

    private static int readClaim(final Object claimObject, final Map<Long, BitSet> claimed,
                                 final Path file) throws IOException {
        if (!(claimObject instanceof Map)) {
            throw new IOException("claim entry is not a JSON object in " + file);
        }
        @SuppressWarnings("unchecked")
        final Map<String, Object> claim = (Map<String, Object>) claimObject;
        final Object positionElement = claim.get("PosxXzZY");
        if (!(positionElement instanceof List) || ((List<?>) positionElement).size() < 4) {
            throw new IOException("claim without PosxXzZY bounds in " + file);
        }
        final List<?> position = (List<?>) positionElement;
        final int minX = toInt(position.get(0));
        final int maxX = toInt(position.get(1));
        final int minZ = toInt(position.get(2));
        final int maxZ = toInt(position.get(3));
        markBox(claimed, minX, maxX, minZ, maxZ);
        int total = 1;
        final Object subClaimsElement = claim.get("SubClaims");
        if (subClaimsElement instanceof List) {
            for (final Object subClaim : (List<?>) subClaimsElement) {
                if (subClaim instanceof Map) {
                    total += readClaim(subClaim, claimed, file);
                }
            }
        }
        return total;
    }

    private static int toInt(final Object value) {
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("expected a number in PosxXzZY");
        }
        final long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("PosxXzZY value out of int range");
        }
        return (int) number;
    }

    private static void markBox(final Map<Long, BitSet> claimed, final int minX, final int maxX,
                                final int minZ, final int maxZ) throws IOException {
        final int minChunkX = Math.min(minX, maxX) >> 4;
        final int maxChunkX = Math.max(minX, maxX) >> 4;
        final int minChunkZ = Math.min(minZ, maxZ) >> 4;
        final int maxChunkZ = Math.max(minZ, maxZ) >> 4;
        final long width = (long) maxChunkX - minChunkX + 1;
        final long depth = (long) maxChunkZ - minChunkZ + 1;
        if (width <= 0 || depth <= 0 || width * depth > MAX_CLAIM_CHUNKS) {
            throw new IOException("Flan claim bounds are unreasonably large");
        }
        for (int chunkX = minChunkX; chunkX <= maxChunkX; ++chunkX) {
            final int regionX = chunkX >> 5;
            final int localX = chunkX & 31;
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; ++chunkZ) {
                final int regionZ = chunkZ >> 5;
                final int localZ = chunkZ & 31;
                final long key = regionKey(regionX, regionZ);
                claimed.computeIfAbsent(key, ignored -> new BitSet(1024)).set(localX + localZ * 32);
            }
        }
    }

    @Override
    public boolean isClaimed(final int chunkX, final int chunkZ) {
        final BitSet bits = claimedByRegion.get(regionKey(chunkX >> 5, chunkZ >> 5));
        return bits != null && bits.get((chunkX & 31) + (chunkZ & 31) * 32);
    }

    @Override
    public String providerName() {
        return "flan";
    }

    @Override
    public int claimCount() {
        return claimCount;
    }

    public int getClaimCount() {
        return claimCount;
    }

    public boolean isEmpty() {
        return claimCount == 0;
    }

    private static long regionKey(final int regionX, final int regionZ) {
        return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
    }
}
