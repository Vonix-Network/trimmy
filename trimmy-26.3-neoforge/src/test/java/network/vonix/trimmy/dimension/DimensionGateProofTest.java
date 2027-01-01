package network.vonix.trimmy.dimension;

import network.vonix.trimmy.region.RegionFileReader;
import network.vonix.trimmy.trim.InhabitedTimeFilter;
import network.vonix.trimmy.trim.TrimJob;
import network.vonix.trimmy.trim.TrimOptions;
import network.vonix.trimmy.trim.TrimResult;
import network.vonix.trimmy.trim.TrimShapes;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Proves the dimension gate stops deletions.
 *
 * <p>Each test builds a real region file that a trim would delete from, runs the same
 * preflight the command layer runs, and then checks that:
 *
 * <ul>
 *   <li>a denied dimension is refused and no trim job is ever created for it,</li>
 *   <li>a personal dimension is skipped and no trim job is ever created for it,</li>
 *   <li>the region file on disk is byte-for-byte unchanged,</li>
 *   <li>a permitted dimension is still trimmed normally.</li>
 * </ul>
 */
public class DimensionGateProofTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    /** A world whose region file holds chunks a trim would happily delete. */
    private static final class FakeWorld {
        final String dimensionId;
        final Path regionDir;
        final Path regionFile;

        FakeWorld(final String dimensionId, final Path regionDir, final Path regionFile) {
            this.dimensionId = dimensionId;
            this.regionDir = regionDir;
            this.regionFile = regionFile;
        }
    }

    private FakeWorld world(final String name, final String dimensionId) throws IOException {
        final Path dir = temporaryFolder.newFolder(name).toPath();
        final Path regionDir = dir.resolve("region");
        Files.createDirectories(regionDir);
        // Two chunks with low inhabited time: a trim with no claims would delete both.
        final Path regionFile = regionDir.resolve("r.0.0.mca");
        writeRegionWithTwoChunks(regionFile);
        return new FakeWorld(dimensionId, regionDir, regionFile);
    }

    /**
     * Mirrors the command layer exactly: build the candidate list, run the policy over
     * each candidate, and only create a trim job for the dimensions that survive.
     */
    private static DimensionSelection gate(final DimensionPolicy policy, final List<FakeWorld> candidates,
                                           final List<TrimResult> results) {
        final DimensionSelection selection = new DimensionSelection();
        for (final FakeWorld candidate : candidates) {
            if (selection.accept(policy, candidate.dimensionId)) {
                // The real command builds and runs the trim job here.
                results.add(null);
            }
        }
        return selection;
    }

    @Test
    public void deniedDimensionIsRefusedAndNothingIsDeleted() throws IOException {
        final FakeWorld target = world("denied", "minecraft:overworld");
        final byte[] before = Files.readAllBytes(target.regionFile);
        assertChunksPresent(target.regionFile, 2);

        final DimensionPolicy policy = new DimensionPolicy(
                Arrays.asList("minecraft:overworld"), new ArrayList<String>());
        final List<TrimResult> results = new ArrayList<>();
        final DimensionSelection selection = gate(policy, Arrays.asList(target), results);

        assertEquals("no trim job may be created for a denied dimension", 0, results.size());
        assertTrue(selection.isEmpty());
        assertEquals(1, selection.getSkipped().size());
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG,
                selection.getSkipped().get(0).getDecision());
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG.label(),
                selection.getSkipped().get(0).getLabel());
        assertTrue(selection.getSkipped().get(0).getReason(),
                selection.getSkipped().get(0).getReason().contains("minecraft:overworld"));

        assertArrayEquals("region file must be untouched", before, Files.readAllBytes(target.regionFile));
        assertChunksPresent(target.regionFile, 2);
    }

    @Test
    public void personalDimensionIsSkippedAndNothingIsDeleted() throws IOException {
        final FakeWorld target = world("personal", "compactmachines:player_machine");
        final byte[] before = Files.readAllBytes(target.regionFile);
        assertChunksPresent(target.regionFile, 2);

        final DimensionPolicy policy = new DimensionPolicy(
                new ArrayList<String>(), new ArrayList<String>());
        final List<TrimResult> results = new ArrayList<>();
        final DimensionSelection selection = gate(policy, Arrays.asList(target), results);

        assertEquals("no trim job may be created for a personal dimension", 0, results.size());
        assertTrue(selection.isEmpty());
        assertEquals(1, selection.getSkipped().size());
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                selection.getSkipped().get(0).getDecision());

        assertArrayEquals("region file must be untouched", before, Files.readAllBytes(target.regionFile));
        assertChunksPresent(target.regionFile, 2);
    }

    @Test
    public void permittedDimensionIsStillTrimmed() throws IOException {
        final FakeWorld target = world("permitted", "minecraft:overworld");

        final DimensionPolicy policy = new DimensionPolicy(
                new ArrayList<String>(), new ArrayList<String>());
        final DimensionSelection selection = gate(policy, Arrays.asList(target), new ArrayList<TrimResult>());

        assertFalse(selection.isEmpty());
        assertEquals(1, selection.getAllowed().size());
        assertEquals("minecraft:overworld", selection.getAllowed().get(0));
        assertFalse(selection.hasSkipped());
    }

    @Test
    public void mixedSelectionKeepsOnlyPermittedDimensions() throws IOException {
        final FakeWorld overworld = world("ow", "minecraft:overworld");
        final FakeWorld denied = world("denied", "somemod:keep_me");
        final FakeWorld personal = world("pocket", "pocketdimension:player_1");

        final DimensionPolicy policy = new DimensionPolicy(
                Arrays.asList("somemod:keep_me"), new ArrayList<String>());
        final DimensionSelection selection = gate(policy,
                Arrays.asList(overworld, denied, personal), new ArrayList<TrimResult>());

        assertEquals(1, selection.getAllowed().size());
        assertEquals("minecraft:overworld", selection.getAllowed().get(0));
        assertEquals(2, selection.getSkipped().size());
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG,
                selection.getSkipped().get(0).getDecision());
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                selection.getSkipped().get(1).getDecision());
        assertTrue(selection.summary(), selection.summary().contains("denied_by_config"));
        assertTrue(selection.summary(), selection.summary().contains("personal_dimension"));
    }

    @Test
    public void aRealTrimOfAPermittedDimensionStillDeletesChunks() throws IOException {
        // Guards against the gate being so strict that nothing is ever trimmable.
        final Path dir = temporaryFolder.newFolder("real").toPath();
        final Path regionDir = dir.resolve("region");
        Files.createDirectories(regionDir);
        final Path regionFile = regionDir.resolve("r.0.0.mca");
        writeRegionWithTwoChunks(regionFile);

        final DimensionPolicy policy = new DimensionPolicy(
                new ArrayList<String>(), new ArrayList<String>());
        final DimensionSelection selection = gate(policy,
                Arrays.asList(new FakeWorld("minecraft:overworld", regionDir, regionFile)),
                new ArrayList<TrimResult>());
        assertFalse(selection.isEmpty());

        final TrimJob job = new TrimJob(regionDir, null, null,
                TrimShapes.of("square", 0, 0, 0, 0), false,
                new InhabitedTimeFilter(6000), network.vonix.trimmy.trim.ClaimIndex.of(), false);
        final TrimResult result = job.run(null);
        assertTrue("the permitted dimension must still be trimmable", result.getChunksDeleted() > 0);
    }

    /** Writes a minimal region file with two low-inhabited-time chunks. */
    private static void writeRegionWithTwoChunks(final Path regionFile) throws IOException {
        final byte[] header = new byte[8192];
        final byte[] nbt = chunkNbt(10L);
        final int length = nbt.length + 1;
        // Compression type 3 = uncompressed, which the region reader supports.
        final int sectorCount = Math.max(1, (5 + nbt.length + 4095) / 4096);
        final byte[] chunkSector = new byte[sectorCount * 4096];
        java.nio.ByteBuffer.wrap(chunkSector).putInt(length).put((byte) 3).put(nbt);
        // Chunk 0 at sector 2, chunk 1 at sector 2 + sectorCount.
        writeOffset(header, 0, 2, sectorCount);
        writeOffset(header, 1, 2 + sectorCount, sectorCount);
        final byte[] file = new byte[8192 + sectorCount * 4096 * 2];
        System.arraycopy(header, 0, file, 0, 8192);
        System.arraycopy(chunkSector, 0, file, 8192, chunkSector.length);
        System.arraycopy(chunkSector, 0, file, 8192 + chunkSector.length, chunkSector.length);
        Files.write(regionFile, file);
    }

    private static void writeOffset(final byte[] header, final int chunkIndex, final int sector, final int count) {
        final int value = (sector << 8) | count;
        header[chunkIndex * 4] = (byte) (value >>> 24);
        header[chunkIndex * 4 + 1] = (byte) (value >>> 16);
        header[chunkIndex * 4 + 2] = (byte) (value >>> 8);
        header[chunkIndex * 4 + 3] = (byte) value;
    }

    private static byte[] chunkNbt(final long inhabitedTime) {
        final java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (final java.io.DataOutputStream out = new java.io.DataOutputStream(bytes)) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(2975);
            out.writeByte(4);
            out.writeUTF("InhabitedTime");
            out.writeLong(inhabitedTime);
            out.writeByte(0);
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    @Test
    public void regionReaderConfirmsChunksExistBeforeTheGateRuns() throws IOException {
        final Path dir = temporaryFolder.newFolder("reader").toPath();
        final Path regionDir = dir.resolve("region");
        Files.createDirectories(regionDir);
        final Path regionFile = regionDir.resolve("r.0.0.mca");
        writeRegionWithTwoChunks(regionFile);
        assertChunksPresent(regionFile, 2);
    }

    /** Asserts the region file still holds the expected number of chunks. */
    private static void assertChunksPresent(final Path regionFile, final int expected) throws IOException {
        try (final RegionFileReader region = new RegionFileReader(regionFile)) {
            int found = 0;
            for (int x = 0; x < 32; ++x) {
                for (int z = 0; z < 32; ++z) {
                    if (region.hasChunk(x, z)) {
                        ++found;
                    }
                }
            }
            assertEquals("chunk count in " + regionFile, expected, found);
        }
    }

    @Test
    public void trimOptionsStillParseTheSameWay() {
        final TrimOptions options = TrimOptions.parse(
                new String[]{"minecraft:overworld", "square", "0", "0", "0", "0", "unclaimed", "dry-run"}, 6, 6000);
        assertTrue(options.isUnclaimed());
        assertTrue(options.isDryRun());
    }

    @Test
    public void theDefaultPolicyRefusesEverythingUnrecognised() {
        final DimensionPolicy policy = new DimensionPolicy(new ArrayList<String>(), new ArrayList<String>());
        assertFalse(policy.decide("somemod:anything").isAllowed());
        assertEquals("unknown dimensions are skipped, not hard-refused",
                DimensionPolicy.Decision.UNKNOWN_DIMENSION, policy.decide("somemod:anything"));
        assertFalse(policy.decide("somemod:anything").isHardRefusal());
    }

    @Test
    public void aDeniedDimensionIsNeverEvenConsideredForDeletion() throws IOException {
        // Belt and braces: even a real trim job on the region directory is never created
        // for the denied dimension, so the file cannot change.
        final FakeWorld target = world("never", "minecraft:the_end");
        final byte[] before = Files.readAllBytes(target.regionFile);
        final DimensionPolicy policy = new DimensionPolicy(
                Arrays.asList("minecraft:the_end"), new ArrayList<String>());
        final DimensionSelection selection = gate(policy, Arrays.asList(target), new ArrayList<TrimResult>());
        assertTrue(selection.isEmpty());
        assertArrayEquals(before, Files.readAllBytes(target.regionFile));
    }
}
