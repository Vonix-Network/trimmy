package network.vonix.trimmy.trim;

import network.vonix.trimmy.data.NbtReader;
import network.vonix.trimmy.data.NbtValue;

import java.io.IOException;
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
 * Reads Open Parties and Claims (thexaero/open-parties-and-claims) server claim data
 * directly from disk so trim can skip claimed chunks without a compile-time dependency.
 *
 * <p>OPAC 1.18.2 stores claims in
 * {@code <world>/data/openpartiesandclaims/player-claims/<uuid>.nbt} as NBT:
 * root compound {@code dimensions} -> dimension id ({@code minecraft:overworld}) ->
 * {@code claims} list -> each entry has {@code positions} list of {@code {x,z}} chunk
 * coordinates. Gzip-compressed files are auto-detected.
 */
public final class OpenPartiesClaims implements ChunkClaims {
    public static final OpenPartiesClaims EMPTY = new OpenPartiesClaims(Map.of(), 0);
    public static final String DIRECTORY = "openpartiesandclaims";

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private OpenPartiesClaims(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static OpenPartiesClaims load(final Path worldDirectory, final String dimensionId) throws IOException {
        if (worldDirectory == null || dimensionId == null) {
            return EMPTY;
        }
        final Path claimsDirectory = worldDirectory.resolve("data").resolve(DIRECTORY).resolve("player-claims");
        return loadDirectory(claimsDirectory, dimensionId);
    }

    public static OpenPartiesClaims loadDirectory(final Path claimsDirectory, final String dimensionId) throws IOException {
        if (claimsDirectory == null || !Files.isDirectory(claimsDirectory)) {
            return EMPTY;
        }
        final List<Path> files;
        try (final Stream<Path> list = Files.list(claimsDirectory)) {
            files = list.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".nbt"))
                    .sorted(Comparator.comparing(Path::toString))
                    .collect(Collectors.toList());
        }
        final Map<Long, BitSet> claimed = new HashMap<>();
        int claimTotal = 0;
        for (final Path file : files) {
            try {
                final byte[] bytes = Files.readAllBytes(file);
                final NbtValue root = NbtReader.readBytes(bytes, NbtReader.looksGzip(bytes));
                if (!root.isCompound()) {
                    throw new IOException("expected a compound root tag");
                }
                final NbtValue dimensions = root.get("dimensions");
                if (dimensions == null) {
                    continue;
                }
                if (!dimensions.isCompound()) {
                    throw new IOException("'dimensions' is not a compound");
                }
                final NbtValue dimension = dimensions.get(dimensionId);
                if (dimension == null) {
                    continue;
                }
                if (!dimension.isCompound()) {
                    throw new IOException("dimension entry is not a compound");
                }
                final NbtValue claims = dimension.get("claims");
                if (claims == null) {
                    continue;
                }
                if (!claims.isList()) {
                    throw new IOException("'claims' is not a list");
                }
                for (final NbtValue claim : claims.asList()) {
                    if (!claim.isCompound()) {
                        throw new IOException("claim entry is not a compound");
                    }
                    final NbtValue positions = claim.get("positions");
                    if (positions == null) {
                        continue;
                    }
                    if (!positions.isList()) {
                        throw new IOException("'positions' is not a list");
                    }
                    for (final NbtValue position : positions.asList()) {
                        if (!position.isCompound()) {
                            throw new IOException("claim position is not a compound");
                        }
                        final NbtValue x = position.get("x");
                        final NbtValue z = position.get("z");
                        if (x == null || z == null) {
                            throw new IOException("claim position missing x/z");
                        }
                        addChunk(claimed, x.asInt(), z.asInt());
                        claimTotal++;
                    }
                }
            } catch (final RuntimeException | IOException e) {
                throw new IOException("invalid Open Parties and Claims data in " + file + ": " + describe(e), e);
            }
        }
        return claimTotal == 0 ? EMPTY : new OpenPartiesClaims(claimed, claimTotal);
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
        return "opac";
    }

    @Override
    public int claimCount() {
        return claimCount;
    }

    public boolean isEmpty() {
        return claimedByRegion.isEmpty();
    }

    private static long regionKey(final int regionX, final int regionZ) {
        return ((long) regionX << 32) | (regionZ & 0xFFFFFFFFL);
    }
}
