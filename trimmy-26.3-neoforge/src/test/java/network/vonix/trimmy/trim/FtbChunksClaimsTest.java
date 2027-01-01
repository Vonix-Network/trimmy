package network.vonix.trimmy.trim;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class FtbChunksClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void readsTeamSnbtClaimsPerDimensionIncludingQuotedAndUnquotedKeys() throws IOException {
        final Path dir = temporaryFolder.newFolder("world", "ftbchunks").toPath();
        Files.writeString(dir.resolve("11111111-1111-1111-1111-111111111111.snbt"),
                "{\n"
                        + "    chunks: {\n"
                        + "        \"minecraft:overworld\": [\n"
                        + "            {x: 0, z: 0, time: 123456789L},\n"
                        + "            {x: -3, z: 7, time: 1L, force_loaded: 2L}\n"
                        + "        ],\n"
                        + "        \"minecraft:the_nether\": [{x: 5, z: -5, time: 9L}]\n"
                        + "    },\n"
                        + "    max_claim_chunks: 500,\n"
                        + "    last_login_time: 42L\n"
                        + "}\n", StandardCharsets.UTF_8);
        // Second team file with whitespace-separated list entries (older SNBT style).
        Files.writeString(dir.resolve("22222222-2222-2222-2222-222222222222.snbt"),
                "{\n chunks: { \"minecraft:overworld\": [\n {x: 10, z: 10, time: 5L}\n {x: 11, z: 10, time: 6L}\n ] }\n}\n",
                StandardCharsets.UTF_8);

        final FtbChunksClaims overworld = FtbChunksClaims.loadDirectory(dir, "minecraft:overworld");
        assertTrue(overworld.isClaimed(0, 0));
        assertTrue(overworld.isClaimed(-3, 7));
        assertTrue(overworld.isClaimed(10, 10));
        assertTrue(overworld.isClaimed(11, 10));
        assertFalse(overworld.isClaimed(123, 123));
        assertFalse(overworld.isClaimed(5, -5));
        assertEquals(4, overworld.claimCount());
        assertEquals("ftbchunks", overworld.providerName());

        final FtbChunksClaims nether = FtbChunksClaims.loadDirectory(dir, "minecraft:the_nether");
        assertTrue(nether.isClaimed(5, -5));
        assertFalse(nether.isClaimed(0, 0));
        assertEquals(1, nether.claimCount());

        assertTrue(FtbChunksClaims.loadDirectory(dir, "minecraft:the_end").isEmpty());
    }

    @Test
    public void missingDirectoryIsEmptyAndMalformedSnbtFailsClosed() throws IOException {
        final Path missing = temporaryFolder.getRoot().toPath().resolve("missing");
        assertTrue(FtbChunksClaims.loadDirectory(missing, "minecraft:overworld").isEmpty());

        final Path dir = temporaryFolder.newFolder("bad-ftbchunks").toPath();
        Files.writeString(dir.resolve("bad.snbt"), "{ chunks: { \"minecraft:overworld\": [ {x: 1, z: 2 ",
                StandardCharsets.UTF_8);
        try {
            FtbChunksClaims.loadDirectory(dir, "minecraft:overworld");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("bad.snbt"));
        }
    }

    @Test
    public void invalidCoordinateFailsClosed() throws IOException {
        final Path dir = temporaryFolder.newFolder("invalid-ftbchunks").toPath();
        Files.writeString(dir.resolve("broken.snbt"),
                "{ chunks: { \"minecraft:overworld\": [ {x: 1, z: \"oops\"} ] } }", StandardCharsets.UTF_8);
        try {
            FtbChunksClaims.loadDirectory(dir, "minecraft:overworld");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("broken.snbt"));
        }
    }
}
