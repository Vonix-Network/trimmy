package network.vonix.trimmy.trim;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Combined claim protection across supported claim mods plus vanilla/Forge/NeoForge
 * force-loaded chunks. Any provider reporting a chunk as claimed blocks deletion; any
 * provider failing to read aborts the trim before a single chunk is touched.
 */
public final class ClaimIndex implements ChunkClaims {
    public static final ClaimIndex EMPTY = new ClaimIndex(Collections.emptyList());

    private final List<ChunkClaims> sources;

    private ClaimIndex(final List<ChunkClaims> sources) {
        this.sources = sources;
    }

    /**
     * Loads every claim provider for one dimension.
     *
     * @param worldDirectory     world save root (folder containing level.dat/data)
     * @param dimensionDirectory dimension storage folder (world, world/DIM-1, ...)
     * @param dimensionId        dimension id such as minecraft:overworld
     */
    public static ClaimIndex load(final Path worldDirectory, final Path dimensionDirectory,
                                  final String dimensionId) throws IOException {
        final List<ChunkClaims> loaded = new ArrayList<>(6);
        try {
            loaded.add(FlanClaims.loadDirectory(
                    dimensionDirectory == null ? null : dimensionDirectory.resolve("data").resolve("claims")));
        } catch (final IOException e) {
            throw new IOException("Flan: " + describe(e), e);
        }
        try {
            loaded.add(OpenPartiesClaims.loadDirectory(
                    worldDirectory == null ? null : worldDirectory.resolve("data")
                            .resolve(OpenPartiesClaims.DIRECTORY).resolve("player-claims"),
                    dimensionId));
        } catch (final IOException e) {
            throw new IOException("Open Parties and Claims: " + describe(e), e);
        }
        try {
            final List<Path> ftbDirs = new ArrayList<>(2);
            if (worldDirectory != null) {
                ftbDirs.add(worldDirectory.resolve("ftbchunks"));
                final Path legacy = worldDirectory.resolve("data").resolve("ftbchunks");
                if (Files.isDirectory(legacy)) {
                    ftbDirs.add(legacy);
                }
            }
            loaded.add(FtbChunksClaims.loadDirectories(ftbDirs, dimensionId));
        } catch (final IOException e) {
            throw new IOException("FTB Chunks: " + describe(e), e);
        }
        try {
            loaded.add(ClaimChunkClaims.loadFile(
                    worldDirectory == null ? null : worldDirectory.resolve("data").resolve("claimchunk.dat"),
                    dimensionId));
        } catch (final IOException e) {
            throw new IOException("ClaimChunk: " + describe(e), e);
        }
        try {
            loaded.add(CadmusClaims.load(dimensionDirectory));
        } catch (final IOException e) {
            throw new IOException("Cadmus: " + describe(e), e);
        }
        try {
            loaded.add(ForcedChunksClaims.load(dimensionDirectory));
        } catch (final IOException e) {
            throw new IOException("Force-loaded chunks: " + describe(e), e);
        }
        return new ClaimIndex(Collections.unmodifiableList(loaded));
    }

    public static ClaimIndex of(final ChunkClaims... sources) {
        return new ClaimIndex(Arrays.asList(sources));
    }

    /** Combines already-loaded claim sources into one index (used by the Paper plugin). */
    public static ClaimIndex combine(final List<ChunkClaims> sources) {
        return sources == null || sources.isEmpty()
                ? EMPTY
                : new ClaimIndex(Collections.unmodifiableList(new ArrayList<>(sources)));
    }

    public List<ChunkClaims> sources() {
        return sources;
    }

    @Override
    public boolean isClaimed(final int chunkX, final int chunkZ) {
        for (final ChunkClaims source : sources) {
            if (source.isClaimed(chunkX, chunkZ)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String providerName() {
        return "all";
    }

    @Override
    public int claimCount() {
        int total = 0;
        for (final ChunkClaims source : sources) {
            total += source.claimCount();
        }
        return total;
    }

    /** Stable machine-readable provider summary, e.g. {@code flan=1 opac=2 ...}. */
    public String providerSummary() {
        final StringBuilder builder = new StringBuilder();
        for (final ChunkClaims source : sources) {
            if (builder.length() > 0) {
                builder.append(' ');
            }
            builder.append(source.providerName()).append('=').append(source.claimCount());
        }
        return builder.toString();
    }

    private static String describe(final Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }
}
