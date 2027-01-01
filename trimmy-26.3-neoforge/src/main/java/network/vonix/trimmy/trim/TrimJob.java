package network.vonix.trimmy.trim;

import network.vonix.trimmy.region.RegionFileReader;
import network.vonix.trimmy.region.RegionHeader;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Server-side region-file trim engine. Scans region files directly, reads InhabitedTime
 * from chunk NBT, skips claimed chunks, and either reports (dry-run) or deletes matching
 * chunk entries. A region is removed as a whole (with matching POI/entity files) when all
 * 1024 chunk positions qualify; partial trims zero only the deleted location entries and
 * clean matching POI/entity entries and external .mcc files.
 *
 * <p>Two selection modes exist:
 * <ul>
 *   <li>Inhabited mode (default, unchanged): a chunk is deleted when it is unclaimed and its
 *       InhabitedTime matches the filter.</li>
 *   <li>Unclaimed mode: a chunk is deleted when it is unclaimed. The filter may be
 *       {@code null}, which means no inhabited bound applies and every unclaimed chunk in the
 *       selection is eligible, including long-inhabited player builds that were never
 *       claimed.</li>
 * </ul>
 *
 * <p>Claim protection is evaluated before the inhabited filter in both modes and a claimed
 * chunk always blocks whole-region deletion.
 */
public final class TrimJob {
    private static final int SECTOR_SIZE = 4096;
    /** A region file shorter than a full header can never be read; skip it without retrying. */
    private static final long REGION_HEADER_BYTES = 8192L;

    public interface ProgressListener {
        void onProgress(int regionsDone, int regionsTotal);
    }

    private final Path regionDirectory;
    private final Path poiDirectory;
    private final Path entitiesDirectory;
    private final TrimShape shape;
    private final boolean inside;
    private final InhabitedTimeFilter filter;
    private final ChunkClaims claims;
    private final boolean dryRun;
    private volatile boolean cancelled;

    public TrimJob(final Path regionDirectory, final Path poiDirectory, final Path entitiesDirectory,
                   final TrimShape shape, final boolean inside, final InhabitedTimeFilter filter,
                   final ChunkClaims claims, final boolean dryRun) {
        this(regionDirectory, poiDirectory, entitiesDirectory, shape, inside, filter, claims, dryRun, false);
    }

    /**
     * @param unclaimedOnly when true the trim deletes every unclaimed chunk in the selection;
     *                      {@code filter} may be {@code null} to apply no inhabited bound
     */
    public TrimJob(final Path regionDirectory, final Path poiDirectory, final Path entitiesDirectory,
                   final TrimShape shape, final boolean inside, final InhabitedTimeFilter filter,
                   final ChunkClaims claims, final boolean dryRun, final boolean unclaimedOnly) {
        if (!unclaimedOnly && filter == null) {
            throw new IllegalArgumentException("inhabited mode requires an inhabited time filter");
        }
        this.regionDirectory = regionDirectory;
        this.poiDirectory = poiDirectory;
        this.entitiesDirectory = entitiesDirectory;
        this.shape = shape;
        this.inside = inside;
        this.filter = filter;
        this.claims = claims == null ? ClaimIndex.EMPTY : claims;
        this.dryRun = dryRun;
    }

    /** Requests a safe stop: the current region finishes, remaining regions are skipped. */
    public void cancel() {
        cancelled = true;
    }

    /** True when a cancel has been requested for this job. */
    public boolean isCancelled() {
        return cancelled;
    }

    public TrimResult run(final ProgressListener listener) {
        final TrimResult result = new TrimResult();
        result.dryRun = dryRun;
        final long startTime = System.currentTimeMillis();
        if (regionDirectory == null || !Files.isDirectory(regionDirectory)) {
            result.elapsedMillis = 0L;
            return result;
        }
        final List<Path> regions = listRegions(regionDirectory);
        final int totalRegions = regions.size();
        int doneRegions = 0;
        for (final Path region : regions) {
            // Cancel checks run between regions only: every region is applied atomically,
            // so a cancelled job leaves each processed region in a consistent state.
            if (cancelled) {
                result.cancelled = true;
                break;
            }
            final int[] coordinates = parseRegionCoordinates(region.getFileName().toString());
            if (coordinates == null) {
                continue;
            }
            try {
                processRegion(region, coordinates[0], coordinates[1], result);
            } catch (final IOException e) {
                result.skippedRegions++;
                result.addWarning("region " + region.getFileName() + " failed: "
                        + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            }
            ++doneRegions;
            if (listener != null) {
                listener.onProgress(doneRegions, totalRegions);
            }
        }
        result.elapsedMillis = System.currentTimeMillis() - startTime;
        return result;
    }

    private List<Path> listRegions(final Path directory) {
        try (final Stream<Path> stream = Files.list(directory)) {
            return stream.filter(Files::isRegularFile)
                    .filter(path -> parseRegionCoordinates(path.getFileName().toString()) != null)
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .collect(Collectors.toList());
        } catch (final IOException e) {
            return List.of();
        }
    }

    private void processRegion(final Path regionFile, final int regionX, final int regionZ,
                               final TrimResult result) throws IOException {
        // Empty or truncated region files (created but never written by the server, or
        // damaged) can never be read. Skip them immediately — with no retry delay — and
        // report them once in the aggregated warnings instead of one log line per file.
        final long size = fileSize(regionFile);
        if (size < REGION_HEADER_BYTES) {
            result.skippedRegions++;
            // Cause-only message: the count is aggregated by TrimResult, so a world with
            // hundreds of empty region files produces one warning line, not hundreds.
            result.addWarning("region file is empty or shorter than a region header; skipped");
            return;
        }
        // Region-level shape test: a region is a 512x512 block square. When the shape
        // cannot touch it (or fully contains it) every position shares one answer, so the
        // scan skips the region entirely or skips the per-chunk test.
        final double regionMinX = (double) (regionX << 9);
        final double regionMinZ = (double) (regionZ << 9);
        final double regionMaxX = regionMinX + 512.0D;
        final double regionMaxZ = regionMinZ + 512.0D;
        final boolean regionInShape = shape.containsBox(regionMinX, regionMinZ, regionMaxX, regionMaxZ);
        final boolean regionMayIntersect = shape.mayIntersectBox(regionMinX, regionMinZ, regionMaxX, regionMaxZ);
        // inside mode: only chunks inside the shape are candidates, so a non-intersecting
        // region has no work at all; a fully contained region makes every chunk a candidate.
        // outside mode: every chunk is a candidate unless the whole region is inside the
        // shape; a non-intersecting region makes every chunk a candidate.
        if (inside && !regionMayIntersect) {
            return;
        }
        if (!inside && regionInShape) {
            return;
        }
        final boolean allCandidates = inside ? regionInShape : !regionMayIntersect;
        try (final RegionFileReader region = openRegion(regionFile, result)) {
            if (region == null) {
                result.skippedRegions++;
                return;
            }
            result.regionsScanned++;
            final String fileName = regionFile.getFileName().toString();
            final Path poiPath = poiDirectory == null ? null : poiDirectory.resolve(fileName);
            final Path entitiesPath = entitiesDirectory == null ? null : entitiesDirectory.resolve(fileName);
            final RegionHeader poiHeader = RegionHeader.readHeader(poiPath);
            final RegionHeader entitiesHeader = RegionHeader.readHeader(entitiesPath);
            final long regionFileSize = size;
            final long poiFileSize = poiHeader == null ? fileSize(poiPath) : poiHeader.fileLength();
            final long entitiesFileSize = entitiesHeader == null ? fileSize(entitiesPath) : entitiesHeader.fileLength();

            final List<Integer> eligibleSlots = new ArrayList<>();
            final List<Path> externalFiles = new ArrayList<>();
            long chunkAllocatedBytes = 0L;
            long externalBytes = 0L;
            long poiEntityBytes = 0L;
            int existingChunks = 0;
            int eligiblePositions = 0;
            int localKeptInhabited = 0;
            int localSkippedClaimed = 0;
            int localUnclaimedEligible = 0;

            try {
                for (int offsetX = 0; offsetX < 32; ++offsetX) {
                    for (int offsetZ = 0; offsetZ < 32; ++offsetZ) {
                        final int chunkX = (regionX << 5) + offsetX;
                        final int chunkZ = (regionZ << 5) + offsetZ;
                        final boolean candidate;
                        if (allCandidates) {
                            candidate = true;
                        } else {
                            final int chunkCenterX = (chunkX << 4) + 8;
                            final int chunkCenterZ = (chunkZ << 4) + 8;
                            candidate = inside == shape.isBounding(chunkCenterX, chunkCenterZ);
                        }
                        if (!candidate) {
                            continue;
                        }
                        final boolean hasChunk = region.hasChunk(chunkX, chunkZ);
                        if (claims.isClaimed(chunkX, chunkZ)) {
                            if (hasChunk) {
                                existingChunks++;
                                localSkippedClaimed++;
                            }
                            continue;
                        }
                        if (!hasChunk) {
                            eligiblePositions++;
                            continue;
                        }
                        existingChunks++;
                        // With no inhabited filter (unbounded unclaimed mode) the chunk
                        // qualifies without reading or decompressing its NBT at all.
                        if (filter != null) {
                            final long inhabitedTime = region.readInhabitedTime(chunkX, chunkZ);
                            if (!filter.matches(inhabitedTime)) {
                                localKeptInhabited++;
                                continue;
                            }
                        }
                        eligiblePositions++;
                        localUnclaimedEligible++;
                        final int slot = offsetX + offsetZ * 32;
                        eligibleSlots.add(slot);
                        chunkAllocatedBytes += (long) region.sectorCount(chunkX, chunkZ) * SECTOR_SIZE;
                        if (region.isExternal(chunkX, chunkZ)) {
                            final Path external = regionDirectory.resolve("c." + chunkX + "." + chunkZ + ".mcc");
                            if (Files.exists(external)) {
                                externalFiles.add(external);
                                externalBytes += fileSize(external);
                            }
                        }
                        if (poiHeader != null && poiHeader.hasChunk(chunkX, chunkZ)) {
                            poiEntityBytes += (long) poiHeader.sectorCount(chunkX, chunkZ) * SECTOR_SIZE;
                        }
                        if (entitiesHeader != null && entitiesHeader.hasChunk(chunkX, chunkZ)) {
                            poiEntityBytes += (long) entitiesHeader.sectorCount(chunkX, chunkZ) * SECTOR_SIZE;
                        }
                    }
                }
            } catch (final IOException e) {
                result.addWarning("skipped unreadable region " + regionFile.getFileName()
                        + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
                result.skippedRegions++;
                return;
            }

            result.keptInhabited += localKeptInhabited;
            result.skippedClaimed += localSkippedClaimed;
            result.unclaimedEligible += localUnclaimedEligible;
            final boolean wholeRegion = eligiblePositions == 1024;
            if (wholeRegion) {
                final long freed = regionFileSize + poiFileSize + entitiesFileSize + externalBytes;
                result.estimatedBytes += freed;
                result.reclaimableBytes += freed;
                result.wholeRegions++;
                result.chunksDeleted += existingChunks;
                if (!dryRun) {
                    deleteExternalFiles(externalFiles);
                    deleteIfExists(regionFile);
                    deleteIfExists(poiPath);
                    deleteIfExists(entitiesPath);
                }
            } else if (!eligibleSlots.isEmpty()) {
                result.estimatedBytes += chunkAllocatedBytes + externalBytes + poiEntityBytes;
                result.reclaimableBytes += externalBytes;
                result.chunksDeleted += eligibleSlots.size();
                if (!dryRun) {
                    applyPartialTrim(regionFile, poiPath, entitiesPath, regionX, regionZ, eligibleSlots);
                    deleteExternalFiles(externalFiles);
                }
            }
        }
    }

    private static RegionFileReader openRegion(final Path regionFile, final TrimResult result) {
        IOException lastError = null;
        for (int attempt = 0; attempt < 10; ++attempt) {
            try {
                return new RegionFileReader(regionFile);
            } catch (final IOException e) {
                lastError = e;
                try {
                    Thread.sleep(250L);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        result.addWarning("cannot open region " + regionFile.getFileName()
                + ": " + (lastError == null ? "unknown error" : lastError.getMessage()));
        return null;
    }

    private void applyPartialTrim(final Path regionFile, final Path poiPath, final Path entitiesPath,
                                  final int regionX, final int regionZ, final List<Integer> slots) throws IOException {
        try (final RandomAccessFile region = new RandomAccessFile(regionFile.toFile(), "rw");
             final RandomAccessFile poi = openIfValid(poiPath);
             final RandomAccessFile entities = openIfValid(entitiesPath)) {
            for (final int slot : slots) {
                final int offsetX = slot & 31;
                final int offsetZ = slot >> 5;
                final int chunkX = (regionX << 5) + offsetX;
                final int chunkZ = (regionZ << 5) + offsetZ;
                zeroChunkEntry(region, regionFile, chunkX, chunkZ, slot * 4);
                zeroChunkEntry(poi, poiPath, chunkX, chunkZ, slot * 4);
                zeroChunkEntry(entities, entitiesPath, chunkX, chunkZ, slot * 4);
            }
        }
    }

    private static void zeroChunkEntry(final RandomAccessFile file, final Path path, final int chunkX, final int chunkZ,
                                       final int headerOffset) throws IOException {
        if (file == null || file.length() < SECTOR_SIZE) {
            return;
        }
        file.seek(headerOffset);
        final int location = file.readInt();
        if (location == 0) {
            return;
        }
        if (path != null) {
            final int sectorOffset = (location >>> 8) & 0xFFFFFF;
            final long offset = (long) sectorOffset * SECTOR_SIZE + 4L;
            if (offset >= 0 && offset < file.length()) {
                file.seek(offset);
                if ((file.readUnsignedByte() & 0x80) != 0) {
                    deleteIfExists(path.getParent().resolve("c." + chunkX + "." + chunkZ + ".mcc"));
                }
            }
        }
        file.seek(headerOffset);
        file.writeInt(0);
    }

    private static RandomAccessFile openIfValid(final Path path) throws IOException {
        if (path == null || Files.notExists(path) || Files.size(path) < SECTOR_SIZE) {
            return null;
        }
        return new RandomAccessFile(path.toFile(), "rw");
    }

    private static long fileSize(final Path path) {
        if (path == null) {
            return 0L;
        }
        try {
            return Files.size(path);
        } catch (final IOException e) {
            return 0L;
        }
    }

    private static void deleteExternalFiles(final List<Path> externalFiles) {
        for (final Path external : externalFiles) {
            deleteIfExists(external);
        }
    }

    private static void deleteIfExists(final Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (final IOException e) {
            // Best effort; the trim report has already counted the chunk.
        }
    }

    static int[] parseRegionCoordinates(final String fileName) {
        if (!fileName.startsWith("r.")) {
            return null;
        }
        final int extension = fileName.indexOf(".mca");
        if (extension < 2) {
            return null;
        }
        final String coordinates = fileName.substring(2, extension);
        final int separator = coordinates.indexOf('.');
        if (separator < 1) {
            return null;
        }
        try {
            final int regionX = Integer.parseInt(coordinates.substring(0, separator));
            final int regionZ = Integer.parseInt(coordinates.substring(separator + 1));
            return new int[]{regionX, regionZ};
        } catch (final NumberFormatException e) {
            return null;
        }
    }
}
