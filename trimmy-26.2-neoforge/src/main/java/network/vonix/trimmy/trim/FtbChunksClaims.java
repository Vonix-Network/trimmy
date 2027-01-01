package network.vonix.trimmy.trim;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads FTB Chunks 1.18.x team claim files without depending on FTB at compile time.
 *
 * <p>FTB Chunks stores one SNBT file per team in {@code <world>/ftbchunks/<team-id>.snbt}.
 * Inside, {@code chunks} is a compound keyed by dimension id; each dimension value is a
 * list of compounds with {@code x} and {@code z} chunk coordinates (other fields like
 * {@code time} and {@code force_loaded} are ignored). Every listed chunk is treated as
 * claimed and is never deleted.
 */
public final class FtbChunksClaims implements ChunkClaims {
    public static final String PROVIDER = "ftbchunks";
    public static final FtbChunksClaims EMPTY = new FtbChunksClaims(Map.of(), 0);

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private FtbChunksClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static FtbChunksClaims loadDirectories(final List<Path> directories, final String dimensionId) throws IOException {
        if (directories == null || directories.isEmpty() || dimensionId == null) {
            return EMPTY;
        }
        final Map<Long, BitSet> claimed = new HashMap<>();
        int claims = 0;
        for (final Path directory : directories) {
            if (directory == null || !Files.isDirectory(directory)) {
                continue;
            }
            final List<Path> files;
            try (final Stream<Path> list = Files.list(directory)) {
                files = list.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".snbt"))
                        .sorted(Comparator.comparing(Path::toString))
                        .collect(Collectors.toList());
            }
            for (final Path file : files) {
                claims += loadFile(file, dimensionId, claimed);
            }
        }
        return claims == 0 ? EMPTY : new FtbChunksClaims(claimed, claims);
    }

    public static FtbChunksClaims loadDirectory(final Path directory, final String dimensionId) throws IOException {
        return loadDirectories(directory == null ? List.of() : List.of(directory), dimensionId);
    }

    @SuppressWarnings("unchecked")
    private static int loadFile(final Path file, final String dimensionId, final Map<Long, BitSet> claimed) throws IOException {
        try {
            final String text = Files.readString(file, StandardCharsets.UTF_8);
            final Object parsed = new SnbtParser(text).parse();
            if (!(parsed instanceof Map)) {
                throw new IOException("expected a compound root in " + file);
            }
            final Object chunksObject = ((Map<String, Object>) parsed).get("chunks");
            if (chunksObject == null) {
                return 0;
            }
            if (!(chunksObject instanceof Map)) {
                throw new IOException("expected 'chunks' to be a compound in " + file);
            }
            final Object dimensionObject = ((Map<String, Object>) chunksObject).get(dimensionId);
            if (dimensionObject == null) {
                return 0;
            }
            if (!(dimensionObject instanceof List)) {
                throw new IOException("expected chunk list for " + dimensionId + " in " + file);
            }
            int added = 0;
            for (final Object entry : (List<Object>) dimensionObject) {
                if (!(entry instanceof Map)) {
                    throw new IOException("expected chunk compound in " + file);
                }
                final Map<String, Object> chunk = (Map<String, Object>) entry;
                final long x = requireInt(chunk.get("x"), "x", file);
                final long z = requireInt(chunk.get("z"), "z", file);
                addChunk(claimed, (int) x, (int) z);
                added++;
            }
            return added;
        } catch (final RuntimeException e) {
            throw new IOException("invalid FTB Chunks data in " + file + ": " + describe(e), e);
        }
    }

    private static long requireInt(final Object value, final String field, final Path file) throws IOException {
        if (value instanceof Number) {
            final long number = ((Number) value).longValue();
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                throw new IOException("out-of-range " + field + " in " + file);
            }
            return number;
        }
        throw new IOException("missing/invalid '" + field + "' in " + file);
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
