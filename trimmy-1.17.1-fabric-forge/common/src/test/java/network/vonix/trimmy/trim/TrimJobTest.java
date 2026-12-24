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
}
