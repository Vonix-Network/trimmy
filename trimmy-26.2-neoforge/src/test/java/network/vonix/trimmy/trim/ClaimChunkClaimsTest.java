package network.vonix.trimmy.trim;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ClaimChunkClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static void writeClaims(final Path file, final int version, final String[] dimensions,
                                    final int[][] positions) throws IOException {
        try (final DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            out.writeInt(version);
            out.writeInt(1);
            final UUID uuid = UUID.fromString("11111111-1111-1111-1111-111111111111");
            out.writeLong(uuid.getMostSignificantBits());
            out.writeLong(uuid.getLeastSignificantBits());
            out.writeInt(dimensions.length);
            for (final String dimension : dimensions) {
                out.writeInt(dimension.length());
                for (int i = 0; i < dimension.length(); ++i) {
                    out.writeChar(dimension.charAt(i));
                }
            }
            out.writeInt(positions.length);
            for (final int[] position : positions) {
                for (final int value : position) {
                    out.writeInt(value);
                }
            }
        }
    }

    @Test
    public void readsClaimChunkDatForRequestedDimensionIncludingNegativeBlockPositions() throws IOException {
        final Path file = temporaryFolder.newFolder("world", "data").toPath().resolve("claimchunk.dat");
        writeClaims(file, 100,
                new String[]{"minecraft:overworld", "minecraft:the_nether"},
                new int[][]{
                        {0, 0, 0, 64, 0},             // chunk 0,0 overworld
                        {0, 0, -17, 64, -1},          // chunk -2,-1 overworld
                        {0, 0, 16, 70, 32},           // chunk 1,2 overworld
                        {0, 1, 100, 64, 100}          // chunk 6,6 nether
                });

        final ClaimChunkClaims overworld = ClaimChunkClaims.loadFile(file, "minecraft:overworld");
        assertTrue(overworld.isClaimed(0, 0));
        assertTrue(overworld.isClaimed(-2, -1));
        assertTrue(overworld.isClaimed(1, 2));
        assertFalse(overworld.isClaimed(6, 6));
        assertEquals(3, overworld.claimCount());
        assertEquals("claimchunk", overworld.providerName());

        final ClaimChunkClaims nether = ClaimChunkClaims.loadFile(file, "minecraft:the_nether");
        assertTrue(nether.isClaimed(6, 6));
        assertFalse(nether.isClaimed(0, 0));
        assertEquals(1, nether.claimCount());

        assertTrue(ClaimChunkClaims.loadFile(file, "minecraft:the_end").isEmpty());
    }

    @Test
    public void missingFileIsEmptyAndBadVersionOrTruncatedFileFailsClosed() throws IOException {
        final Path missing = temporaryFolder.getRoot().toPath().resolve("no-such-file.dat");
        assertTrue(ClaimChunkClaims.loadFile(missing, "minecraft:overworld").isEmpty());

        final Path badVersion = temporaryFolder.newFile("bad-version.dat").toPath();
        writeClaims(badVersion, 99, new String[]{"minecraft:overworld"}, new int[][]{});
        try {
            ClaimChunkClaims.loadFile(badVersion, "minecraft:overworld");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("version"));
        }

        final Path truncated = temporaryFolder.newFile("truncated.dat").toPath();
        Files.write(truncated, new byte[]{0, 0, 0, 100, 0, 0, 0, 1});
        try {
            ClaimChunkClaims.loadFile(truncated, "minecraft:overworld");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("truncated"));
        }
    }
}
