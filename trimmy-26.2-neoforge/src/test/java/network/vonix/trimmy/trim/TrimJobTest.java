package network.vonix.trimmy.trim;

import network.vonix.trimmy.region.RegionFileReader;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TrimJobTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private Path newWorld() throws IOException {
        return temporaryFolder.newFolder("world").toPath();
    }

    private static TrimShape shape(final double centerX, final double centerZ, final double radius) {
        return TrimShapes.of("square", centerX, centerZ, radius, radius);
    }

    private FlanClaims claims(final Path world, final String... claimArrays) throws IOException {
        final Path claims = world.resolve("data").resolve("claims");
        Files.createDirectories(claims);
        int index = 0;
        for (final String json : claimArrays) {
            Files.writeString(claims.resolve("player-" + (++index) + ".json"), json, StandardCharsets.UTF_8);
        }
        return FlanClaims.loadDirectory(claims);
    }

    private static long inhabitedTime(final Path regionFile, final int chunkX, final int chunkZ) throws IOException {
        try (final RegionFileReader region = new RegionFileReader(regionFile)) {
            assertTrue("expected chunk " + chunkX + "," + chunkZ, region.hasChunk(chunkX, chunkZ));
            return region.readInhabitedTime(chunkX, chunkZ);
        }
    }

    private static boolean hasChunk(final Path regionFile, final int chunkX, final int chunkZ) throws IOException {
        try (final RegionFileReader region = new RegionFileReader(regionFile)) {
            return region.hasChunk(chunkX, chunkZ);
        }
    }

    @Test
    public void dryRunReportsInhabitedAndClaimProtectionWithoutModifyingFiles() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),    // inside selection -> kept
                new TestWorlds.Entry(1, 100),   // eligible
                new TestWorlds.Entry(2, 7000),  // above threshold -> kept
                new TestWorlds.Entry(3, 500),   // eligible
                new TestWorlds.Entry(4, 50));   // claimed -> skipped
        final byte[] before = Files.readAllBytes(region);
        final FlanClaims flanClaims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[64,79,0,15,60]}]");

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), flanClaims, true);
        final TrimResult result = job.run(null);

        assertEquals(2L, result.getChunksDeleted());
        assertEquals(1L, result.getKeptInhabited());
        assertEquals(1L, result.getSkippedClaimed());
        assertEquals(1, result.getRegionsScanned());
        assertEquals(0, result.getWholeRegions());
        assertEquals(0, result.getSkippedRegions());
        assertTrue(result.getEstimatedBytes() > 0);
        assertTrue(result.isDryRun());
        assertArrayEquals("dry-run must not change region file", before, Files.readAllBytes(region));
        assertTrue(hasChunk(region, 1, 0));
        assertTrue(hasChunk(region, 3, 0));
    }

    @Test
    public void trimDeletesOnlyLowInhabitedUnclaimedChunksAndCleansPoiEntries() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path poiDir = world.resolve("poi");
        final Path entitiesDir = world.resolve("entities");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100),
                new TestWorlds.Entry(2, 7000),
                new TestWorlds.Entry(3, 500),
                new TestWorlds.Entry(4, 50));
        final Path poi = TestWorlds.writeRegion(poiDir, 0, 0,
                new TestWorlds.Entry(1, 0),
                new TestWorlds.Entry(2, 0),
                new TestWorlds.Entry(3, 0),
                new TestWorlds.Entry(4, 0));
        final FlanClaims flanClaims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[64,79,0,15,60]}]");

        final TrimJob job = new TrimJob(regionDir, poiDir, entitiesDir, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), flanClaims, false);
        final TrimResult result = job.run(null);

        assertEquals(2L, result.getChunksDeleted());
        assertEquals(1L, result.getKeptInhabited());
        assertEquals(1L, result.getSkippedClaimed());
        assertEquals(0, result.getWholeRegions());
        assertFalse(result.isDryRun());

        assertFalse(hasChunk(region, 1, 0));
        assertFalse(hasChunk(region, 3, 0));
        assertTrue(hasChunk(region, 0, 0));
        assertEquals(10L, inhabitedTime(region, 0, 0));
        assertTrue(hasChunk(region, 2, 0));
        assertEquals(7000L, inhabitedTime(region, 2, 0));
        assertTrue(hasChunk(region, 4, 0));
        assertEquals(50L, inhabitedTime(region, 4, 0));

        assertFalse(hasChunk(poi, 1, 0));
        assertFalse(hasChunk(poi, 3, 0));
        assertTrue(hasChunk(poi, 2, 0));
        assertTrue(hasChunk(poi, 4, 0));
    }

    @Test
    public void wholeRegionIsDeletedOnlyWhenEveryChunkQualifies() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path poiDir = world.resolve("poi");
        final Path whole = TestWorlds.writeRegion(regionDir, 2, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 20));
        final Path wholePoi = TestWorlds.writeRegion(poiDir, 2, 0, new TestWorlds.Entry(0, 0));
        final TrimJob dryRun = new TrimJob(regionDir, poiDir, world.resolve("entities"), shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, true);
        final TrimResult dryResult = dryRun.run(null);
        assertEquals(2L, dryResult.getChunksDeleted());
        assertEquals(1, dryResult.getWholeRegions());
        assertTrue(Files.exists(whole));
        assertTrue(Files.exists(wholePoi));

        final TrimJob real = new TrimJob(regionDir, poiDir, world.resolve("entities"), shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, false);
        final TrimResult realResult = real.run(null);
        assertEquals(2L, realResult.getChunksDeleted());
        assertEquals(1, realResult.getWholeRegions());
        assertFalse("whole region file should be deleted", Files.exists(whole));
        assertFalse("matching POI region file should be deleted", Files.exists(wholePoi));
    }

    @Test
    public void chunkClaimedByAnyConnectedClaimSourceIsNeverDeleted() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(1, 10),
                new TestWorlds.Entry(2, 20));
        final ClaimIndex claims = ClaimIndex.of((x, z) -> x == 1 && z == 0);
        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), claims, false);
        final TrimResult result = job.run(null);
        assertEquals(1L, result.getChunksDeleted());
        assertEquals(1L, result.getSkippedClaimed());
        assertTrue(hasChunk(region, 1, 0));
        assertEquals(10L, inhabitedTime(region, 1, 0));
        assertFalse(hasChunk(region, 2, 0));
    }

    @Test
    public void externalChunkFileIsAccountedInDryRunAndDeletedOnTrim() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 1, 0,
                new TestWorlds.Entry(0, 10, true),
                new TestWorlds.Entry(1, 7000));
        final Path mcc = regionDir.resolve("c.32.0.mcc");
        assertTrue(Files.exists(mcc));
        final long mccSize = Files.size(mcc);

        final TrimJob dry = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, true);
        final TrimResult dryResult = dry.run(null);
        assertEquals(1L, dryResult.getChunksDeleted());
        assertEquals(1L, dryResult.getKeptInhabited());
        assertTrue("estimated bytes should include .mcc payload", dryResult.getEstimatedBytes() >= mccSize);
        assertTrue(Files.exists(mcc));

        final TrimJob real = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, false);
        final TrimResult realResult = real.run(null);
        assertEquals(1L, realResult.getChunksDeleted());
        assertFalse(hasChunk(region, 0, 0));
        assertTrue(hasChunk(region, 1, 0));
        assertFalse(".mcc file for deleted chunk should be removed", Files.exists(mcc));
    }

    @Test
    public void unpaddedFinalSectorIsAccepted() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(1, 100),
                new TestWorlds.Entry(2, 7000));
        final byte[] bytes = Files.readAllBytes(region);
        // Last chunk is in slot 2: trim its trailing zero padding to a non-4KiB-aligned file size.
        final int location = ((bytes[8] & 0xFF) << 24) | ((bytes[9] & 0xFF) << 16)
                | ((bytes[10] & 0xFF) << 8) | (bytes[11] & 0xFF);
        final int sectorOffset = location >>> 8;
        final int payloadLength = ((bytes[sectorOffset * 4096] & 0xFF) << 24)
                | ((bytes[sectorOffset * 4096 + 1] & 0xFF) << 16)
                | ((bytes[sectorOffset * 4096 + 2] & 0xFF) << 8)
                | (bytes[sectorOffset * 4096 + 3] & 0xFF);
        final int end = sectorOffset * 4096 + 4 + payloadLength;
        assertTrue(end < bytes.length);
        Files.write(region, java.util.Arrays.copyOf(bytes, end));
        assertTrue(Files.size(region) % 4096 != 0);

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, false);
        final TrimResult result = job.run(null);
        assertEquals(1L, result.getChunksDeleted());
        assertEquals(1L, result.getKeptInhabited());
        assertEquals(0, result.getSkippedRegions());
        assertFalse(hasChunk(region, 1, 0));
        assertTrue(hasChunk(region, 2, 0));
    }

    @Test
    public void boundaryThresholdIsInclusiveAndUnreadableRegionIsSkippedFailSafe() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(1, 6000),
                new TestWorlds.Entry(2, 6001));
        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, false);
        final TrimResult result = job.run(null);
        assertEquals(1L, result.getChunksDeleted());
        assertFalse(hasChunk(region, 1, 0));
        assertTrue(hasChunk(region, 2, 0));

        // Corrupt a second region: it must be skipped and left untouched.
        final Path broken = regionDir.resolve("r.1.0.mca");
        Files.write(broken, new byte[]{1, 2, 3, 4, 5});
        final byte[] brokenBefore = Files.readAllBytes(broken);
        final TrimResult skipped = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), FlanClaims.EMPTY, false).run(null);
        assertEquals(1, skipped.getSkippedRegions());
        assertArrayEquals(brokenBefore, Files.readAllBytes(broken));
    }

    @Test
    public void unclaimedModeWithoutBoundDeletesLongInhabitedUnclaimedChunks() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100),
                new TestWorlds.Entry(2, 7000),  // long inhabited but unclaimed -> deleted
                new TestWorlds.Entry(3, 500),
                new TestWorlds.Entry(4, 50));   // claimed -> skipped
        final FlanClaims flanClaims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[64,79,0,15,60]}]");

        // null filter = no inhabited bound.
        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                null, flanClaims, false, true);
        final TrimResult result = job.run(null);

        // Candidates are the chunks outside the single-chunk shape: 1, 2, 3 and 4.
        // Chunk 4 is claimed, so 1, 2 and 3 are deleted even though chunk 2 is long inhabited.
        assertEquals(3L, result.getChunksDeleted());
        assertEquals("claimed chunk is still protected", 1L, result.getSkippedClaimed());
        assertEquals(0L, result.getKeptInhabited());
        assertEquals(3L, result.getUnclaimedEligible());

        assertFalse(hasChunk(region, 1, 0));
        assertFalse("long inhabited but unclaimed chunk must go", hasChunk(region, 2, 0));
        assertFalse(hasChunk(region, 3, 0));
        assertTrue("claimed chunk must survive", hasChunk(region, 4, 0));
        assertEquals(50L, inhabitedTime(region, 4, 0));
    }

    @Test
    public void unclaimedModeWithBoundKeepsChunksAboveTheBound() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100),
                new TestWorlds.Entry(2, 7000),  // above the bound -> kept
                new TestWorlds.Entry(3, 500),
                new TestWorlds.Entry(4, 50));   // claimed -> skipped
        final FlanClaims flanClaims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[64,79,0,15,60]}]");

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), flanClaims, false, true);
        final TrimResult result = job.run(null);

        // Candidates outside the shape: 1, 2, 3 and 4. Chunk 4 is claimed, chunk 2 is above
        // the bound, so only chunks 1 and 3 are deleted.
        assertEquals(2L, result.getChunksDeleted());
        assertEquals(1L, result.getKeptInhabited());
        assertEquals(1L, result.getSkippedClaimed());
        assertEquals(2L, result.getUnclaimedEligible());

        assertFalse(hasChunk(region, 1, 0));
        assertTrue(hasChunk(region, 2, 0));
        assertEquals(7000L, inhabitedTime(region, 2, 0));
        assertFalse(hasChunk(region, 3, 0));
        assertTrue(hasChunk(region, 4, 0));
    }

    @Test
    public void unclaimedModeDryRunCountsSplitAndChangesNothing() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100),
                new TestWorlds.Entry(2, 7000),
                new TestWorlds.Entry(3, 500),
                new TestWorlds.Entry(4, 50));
        final byte[] before = Files.readAllBytes(region);
        final FlanClaims flanClaims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[64,79,0,15,60]}]");

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                null, flanClaims, true, true);
        final TrimResult result = job.run(null);

        assertTrue(result.isDryRun());
        assertEquals(3L, result.getChunksDeleted());
        assertEquals(1L, result.getSkippedClaimed());
        assertEquals(3L, result.getUnclaimedEligible());
        assertArrayEquals("dry-run must not change region file", before, Files.readAllBytes(region));
        assertTrue(hasChunk(region, 2, 0));
    }

    @Test
    public void unclaimedModeStillHonoursTheShapeSide() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100));

        // outside the single-chunk shape -> chunk (1,0) is not a candidate.
        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                null, FlanClaims.EMPTY, false, true);
        final TrimResult result = job.run(null);
        assertEquals(1L, result.getChunksDeleted());
        assertTrue(hasChunk(region, 0, 0));
        assertFalse(hasChunk(region, 1, 0));
    }

    @Test
    public void inhabitedModeStillRequiresAFilter() {
        try {
            new TrimJob(java.nio.file.Paths.get("."), null, null, shape(0, 0, 0), false,
                    null, FlanClaims.EMPTY, true, false);
            org.junit.Assert.fail("expected rejection");
        } catch (final IllegalArgumentException expected) {
            // expected
        }
    }

    @Test
    public void unclaimedModeFailsClosedWhenAClaimSourceCannotBeRead() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 100));

        // A malformed Flan claims file must abort the whole trim, even in unclaimed mode.
        final Path claimsDir = world.resolve("data").resolve("claims");
        Files.createDirectories(claimsDir);
        Files.writeString(claimsDir.resolve("player-1.json"), "{ this is not valid json", StandardCharsets.UTF_8);

        try {
            ClaimIndex.load(world, world, "minecraft:overworld");
            org.junit.Assert.fail("expected the claim read to fail");
        } catch (final IOException expected) {
            // expected: the caller aborts the trim and deletes nothing
        }

        // Nothing was touched by the failed load.
        assertTrue(hasChunk(region, 0, 0));
        assertTrue(hasChunk(region, 1, 0));
    }

    @Test
    public void unclaimedModeNeverDeletesAClaimedChunkEvenWhenUnbounded() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0,
                new TestWorlds.Entry(0, 10),
                new TestWorlds.Entry(1, 7000),
                new TestWorlds.Entry(2, 500));
        // Claim chunk (1,0): blocks x=16..31 -> PosxXzZY [16,31,0,15].
        final ChunkClaims claims = claims(world, "[{\"ID\":\"c1\",\"PosxXzZY\":[16,31,0,15]}]");

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                null, claims, false, true);
        final TrimResult result = job.run(null);
        // Candidates are the chunks outside the single-chunk shape: 1 and 2.
        assertEquals(1L, result.getChunksDeleted());
        assertEquals(1L, result.getSkippedClaimed());
        assertEquals(1L, result.getUnclaimedEligible());
        assertTrue(hasChunk(region, 0, 0));
        // The claimed chunk survives even though it is long-inhabited and unbounded.
        assertTrue(hasChunk(region, 1, 0));
        assertFalse(hasChunk(region, 2, 0));
    }

    // ---------------------------------------------------------------- cancellation

    @Test
    public void cancelStopsBetweenRegionsAndKeepsCompletedWork() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        // Chunk slot 1 is outside a one-chunk (0,0) shape, so it is eligible in outside mode.
        final Path first = TestWorlds.writeRegion(regionDir, 0, 0, new TestWorlds.Entry(1, 10));
        final Path second = TestWorlds.writeRegion(regionDir, 1, 0, new TestWorlds.Entry(1, 10));
        final Path third = TestWorlds.writeRegion(regionDir, 2, 0, new TestWorlds.Entry(1, 10));

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, false);
        final TrimResult result = job.run((done, total) -> {
            if (done == 1) {
                job.cancel();
            }
        });

        assertTrue("cancel must be reported", result.isCancelled());
        assertEquals("only the first region may be processed", 1, result.getRegionsScanned());
        assertEquals(1L, result.getChunksDeleted());
        assertFalse("first region was processed", hasChunk(first, 1, 0));
        assertTrue("second region untouched", hasChunk(second, 1, 0));
        assertTrue("third region untouched", hasChunk(third, 1, 0));
    }

    @Test
    public void cancelBeforeTheFirstRegionDeletesNothing() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path region = TestWorlds.writeRegion(regionDir, 0, 0, new TestWorlds.Entry(0, 10));
        final byte[] before = Files.readAllBytes(region);

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, false);
        job.cancel();
        final TrimResult result = job.run(null);

        assertTrue(result.isCancelled());
        assertEquals(0L, result.getChunksDeleted());
        assertEquals(0, result.getRegionsScanned());
        assertArrayEquals(before, Files.readAllBytes(region));
    }

    // -------------------------------------------------- empty / short region handling

    @Test
    public void shortRegionFileIsSkippedWithoutRetryDelay() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        Files.createDirectories(regionDir);
        Files.write(regionDir.resolve("r.0.0.mca"), new byte[]{1, 2, 3, 4});

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, true);
        final long start = System.currentTimeMillis();
        final TrimResult result = job.run(null);
        final long elapsed = System.currentTimeMillis() - start;

        assertEquals(1, result.getSkippedRegions());
        assertEquals(0, result.getRegionsScanned());
        assertEquals(1, result.getWarningCount());
        assertTrue(result.getWarnings().toString(),
                result.getWarnings().get(0).contains("empty or shorter than a region header"));
        assertTrue("short regions must not go through the 2.5s retry loop (took " + elapsed + "ms)",
                elapsed < 2_000L);
    }

    @Test
    public void manyShortRegionsAggregateIntoOneWarning() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        Files.createDirectories(regionDir);
        for (int x = 0; x < 5; ++x) {
            Files.write(regionDir.resolve("r." + x + ".0.mca"), new byte[0]);
        }
        TestWorlds.writeRegion(regionDir, 9, 9, new TestWorlds.Entry(0, 10));

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, true);
        final TrimResult result = job.run(null);

        assertEquals(5, result.getSkippedRegions());
        assertEquals(5, result.getWarningCount());
        assertEquals("five identical cause-only warnings collapse into one entry",
                1, result.getWarnings().size());
        assertTrue(result.getWarnings().get(0), result.getWarnings().get(0).contains("(x5)"));
        assertEquals(1, result.getRegionsScanned());
    }

    // -------------------------------------------------- region-level shape short-circuit

    @Test
    public void insideTrimNeverOpensRegionsOutsideTheShape() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path near = TestWorlds.writeRegion(regionDir, 0, 0, new TestWorlds.Entry(0, 10));
        final Path far = TestWorlds.writeRegion(regionDir, 5, 5, new TestWorlds.Entry(0, 10));
        final byte[] farBefore = Files.readAllBytes(far);

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), true,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, false);
        final TrimResult result = job.run(null);

        assertEquals(1, result.getRegionsScanned());
        assertEquals(1L, result.getChunksDeleted());
        assertFalse(hasChunk(near, 0, 0));
        assertArrayEquals("far region must not even be opened", farBefore, Files.readAllBytes(far));
    }

    @Test
    public void outsideTrimDeletesChunksInRegionsThatCannotIntersectTheShape() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        final Path near = TestWorlds.writeRegion(regionDir, 0, 0, new TestWorlds.Entry(0, 10));
        final Path far = TestWorlds.writeRegion(regionDir, 5, 5, new TestWorlds.Entry(0, 10));

        // outside + a one-chunk shape at origin: the far region cannot intersect the shape,
        // so every chunk in it is a candidate and must be deleted.
        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                new InhabitedTimeFilter(6000), ClaimIndex.EMPTY, false);
        final TrimResult result = job.run(null);

        assertEquals("only the far region's chunk qualifies", 1L, result.getChunksDeleted());
        // The far region is entirely empty except one eligible chunk, so it is removed as a
        // whole region (all 1024 positions are candidates).
        assertFalse("far region file must be deleted", Files.exists(far));
        // The near region keeps its single in-shape chunk.
        assertTrue(hasChunk(near, 0, 0));
    }

    @Test
    public void unboundedUnclaimedNeedsNoInhabitedTimeRead() throws IOException {
        final Path world = newWorld();
        final Path regionDir = world.resolve("region");
        // A structurally valid region whose chunk payload is garbage: reading InhabitedTime
        // would throw, but unbounded unclaimed mode must not need it at all.
        final Path region = regionDir.resolve("r.0.0.mca");
        writeCorruptPayloadRegion(region);

        final TrimJob job = new TrimJob(regionDir, null, null, shape(0, 0, 0), false,
                null, ClaimIndex.EMPTY, false, true);
        final TrimResult result = job.run(null);

        assertEquals(0, result.getSkippedRegions());
        assertEquals(1L, result.getChunksDeleted());
        assertFalse(hasChunk(region, 1, 0));
    }

    /** Writes a region with one chunk (slot 1, i.e. chunk 1,0) whose NBT cannot be decompressed. */
    private static void writeCorruptPayloadRegion(final Path regionFile) throws IOException {
        Files.createDirectories(regionFile.getParent());
        final byte[] header = new byte[8192];
        final int payloadLength = 1 + 32;
        final byte[] sector = new byte[4096];
        java.nio.ByteBuffer.wrap(sector).putInt(payloadLength).put((byte) 2);
        for (int i = 0; i < 32; ++i) {
            sector[5 + i] = (byte) 0xFF;
        }
        headerPutInt(header, 4, (2 << 8) | 1);
        final byte[] file = new byte[8192 + 4096];
        System.arraycopy(header, 0, file, 0, 8192);
        System.arraycopy(sector, 0, file, 8192, 4096);
        Files.write(regionFile, file);
    }

    private static void headerPutInt(final byte[] header, final int offset, final int value) {
        header[offset] = (byte) (value >>> 24);
        header[offset + 1] = (byte) (value >>> 16);
        header[offset + 2] = (byte) (value >>> 8);
        header[offset + 3] = (byte) value;
    }
}
