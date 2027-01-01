package network.vonix.trimmy.trim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Read-only GriefPrevention (Bukkit/Paper, legacy/v16 flat-file data store) claim reader.
 *
 * <p>Claims live in {@code plugins/GriefPreventionData/ClaimData/<id>.yml}. Each file
 * contains {@code Lesser Boundary Corner} and {@code Greater Boundary Corner} values in
 * the form {@code world;x;y;z}. Every chunk overlapping the block box for the requested
 * Bukkit world is protected.
 */
public final class GriefPreventionClaims implements ChunkClaims {
    public static final String PROVIDER = "griefprevention";
    private static final Pattern BOUNDARY = Pattern.compile(
            "(?m)^\\s*[\"']?(Lesser|Greater) Boundary Corner[\"']?\\s*:\\s*(\\S.*?)\\s*$");

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private GriefPreventionClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static GriefPreventionClaims load(final Path pluginsDirectory, final String worldName) throws IOException {
        if (pluginsDirectory == null) {
            return new GriefPreventionClaims(Map.of(), 0);
        }
        return loadDirectory(pluginsDirectory.resolve("GriefPreventionData").resolve("ClaimData"), worldName);
    }

    public static GriefPreventionClaims loadDirectory(final Path claimDataDirectory, final String worldName)
            throws IOException {
        if (claimDataDirectory == null || !Files.isDirectory(claimDataDirectory)) {
            return new GriefPreventionClaims(Map.of(), 0);
        }
        final List<Path> files;
        try (final Stream<Path> list = Files.list(claimDataDirectory)) {
            files = list.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".yml"))
                    .sorted()
                    .collect(Collectors.toList());
        }
        final Map<Long, BitSet> claimed = new HashMap<>();
        int matchedClaims = 0;
        for (final Path file : files) {
            try {
                final String text = Files.readString(file, StandardCharsets.UTF_8);
                final Matcher matcher = BOUNDARY.matcher(text);
                String lesser = null;
                String greater = null;
                while (matcher.find()) {
                    if ("Lesser".equals(matcher.group(1))) {
                        lesser = matcher.group(2);
                    } else {
                        greater = matcher.group(2);
                    }
                }
                if (lesser == null || greater == null) {
                    throw new IOException("missing boundary corners");
                }
                final String[] lesserParts = parseLocation(lesser, file);
                final String[] greaterParts = parseLocation(greater, file);
                if (worldName != null && !worldName.equals(lesserParts[0])) {
                    continue;
                }
                if (!lesserParts[0].equals(greaterParts[0])) {
                    throw new IOException("boundary corners reference different worlds");
                }
                final int minX = Math.min(Integer.parseInt(lesserParts[1]), Integer.parseInt(greaterParts[1]));
                final int maxX = Math.max(Integer.parseInt(lesserParts[1]), Integer.parseInt(greaterParts[1]));
                final int minZ = Math.min(Integer.parseInt(lesserParts[3]), Integer.parseInt(greaterParts[3]));
                final int maxZ = Math.max(Integer.parseInt(lesserParts[3]), Integer.parseInt(greaterParts[3]));
                markBox(claimed, minX >> 4, maxX >> 4, minZ >> 4, maxZ >> 4);
                matchedClaims++;
            } catch (final RuntimeException | IOException e) {
                throw new IOException("invalid GriefPrevention claim data in " + file + ": " + describe(e), e);
            }
        }
        return matchedClaims == 0 ? new GriefPreventionClaims(Map.of(), 0)
                : new GriefPreventionClaims(claimed, matchedClaims);
    }

    private static String[] parseLocation(final String value, final Path file) throws IOException {
        final String trimmed = value.trim();
        final String unquoted = (trimmed.length() >= 2 && (trimmed.startsWith("\"") || trimmed.startsWith("'")))
                ? trimmed.substring(1, trimmed.length() - 1) : trimmed;
        final String[] parts = unquoted.split(";");
        if (parts.length < 4) {
            throw new IOException("invalid location '" + value + "' in " + file);
        }
        return parts;
    }

    private static String describe(final Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private static void markBox(final Map<Long, BitSet> claimed, final int minChunkX, final int maxChunkX,
                                final int minChunkZ, final int maxChunkZ) {
        for (int chunkX = minChunkX; chunkX <= maxChunkX; ++chunkX) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; ++chunkZ) {
                final long key = regionKey(chunkX >> 5, chunkZ >> 5);
                claimed.computeIfAbsent(key, ignored -> new BitSet(1024))
                        .set((chunkX & 31) + (chunkZ & 31) * 32);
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
