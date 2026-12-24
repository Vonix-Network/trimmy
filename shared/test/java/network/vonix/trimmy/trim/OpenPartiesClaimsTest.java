package network.vonix.trimmy.trim;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class OpenPartiesClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static byte[] utf(final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        final byte[] out = new byte[2 + bytes.length];
        out[0] = (byte) (bytes.length >>> 8);
        out[1] = (byte) bytes.length;
        System.arraycopy(bytes, 0, out, 2, bytes.length);
        return out;
    }

    private static void writeString(final DataOutputStream out, final String value) throws IOException {
        final byte[] bytes = utf(value);
        out.write(bytes);
    }

    private static void writePosition(final DataOutputStream out, final int x, final int z) throws IOException {
        out.writeByte(3);
        writeString(out, "x");
        out.writeInt(x);
        out.writeByte(3);
        writeString(out, "z");
        out.writeInt(z);
        out.writeByte(0);
    }

    private static void writeClaim(final DataOutputStream out, final int[]... positions) throws IOException {
        out.writeByte(10); // state (empty compound)
        writeString(out, "state");
        out.writeByte(0);
        out.writeByte(9);
        writeString(out, "positions");
        out.writeByte(10);
        out.writeInt(positions.length);
        for (final int[] position : positions) {
            writePosition(out, position[0], position[1]);
        }
        out.writeByte(0);
    }

    private static void writeDimension(final DataOutputStream out, final String dimensionId,
                                       final int[][][] claims) throws IOException {
        out.writeByte(10);
        writeString(out, dimensionId);
        out.writeByte(9);
        writeString(out, "claims");
        out.writeByte(10);
        out.writeInt(claims.length);
        for (final int[][] claim : claims) {
            writeClaim(out, claim);
        }
        out.writeByte(9);
        writeString(out, "anchors");
        out.writeByte(10);
        out.writeInt(0);
        out.writeByte(0);
    }

    private static void writeClaimsFile(final Path file, final Map<String, int[][][]> dimensions,
                                       final boolean gzip) throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            out.writeByte(10);
            writeString(out, "dimensions");
            for (final Map.Entry<String, int[][][]> entry : dimensions.entrySet()) {
                writeDimension(out, entry.getKey(), entry.getValue());
            }
            out.writeByte(0);
            out.writeByte(8);
            writeString(out, "username");
            writeString(out, "TestPlayer");
            out.writeByte(4);
            writeString(out, "lastConfirmedActivity");
            out.writeLong(0L);
            out.writeByte(0);
        }
        final byte[] bytes = raw.toByteArray();
        Files.createDirectories(file.getParent());
        if (gzip) {
            final ByteArrayOutputStream compressed = new ByteArrayOutputStream();
            try (final GZIPOutputStream gzipOut = new GZIPOutputStream(compressed)) {
                gzipOut.write(bytes);
            }
            Files.write(file, compressed.toByteArray());
        } else {
            Files.write(file, bytes);
        }
    }

    @Test
    public void readsPlayerClaimsNbtForRequestedDimensionIncludingNegativeCoordinates() throws IOException {
        final Path claimsDir = temporaryFolder.newFolder("world", "data", "openpartiesandclaims", "player-claims").toPath();
        final Map<String, int[][][]> dimensions = new LinkedHashMap<>();
        dimensions.put("minecraft:overworld", new int[][][]{
                {{0, 0}, {2, 2}, {-1, -1}},
                {{10, -3}}
        });
        dimensions.put("minecraft:the_nether", new int[][][]{{{5, 5}}});
        writeClaimsFile(claimsDir.resolve("11111111-1111-1111-1111-111111111111.nbt"), dimensions, false);

        final OpenPartiesClaims overworld = OpenPartiesClaims.loadDirectory(claimsDir, "minecraft:overworld");
        assertTrue(overworld.isClaimed(0, 0));
        assertTrue(overworld.isClaimed(2, 2));
        assertTrue(overworld.isClaimed(-1, -1));
        assertTrue(overworld.isClaimed(10, -3));
        assertFalse(overworld.isClaimed(1, 0));
        assertFalse(overworld.isClaimed(5, 5));
        assertTrue(overworld.claimCount() == 4);

        final OpenPartiesClaims nether = OpenPartiesClaims.loadDirectory(claimsDir, "minecraft:the_nether");
        assertTrue(nether.isClaimed(5, 5));
        assertFalse(nether.isClaimed(0, 0));

        final OpenPartiesClaims end = OpenPartiesClaims.loadDirectory(claimsDir, "minecraft:the_end");
        assertTrue(end.isEmpty());
    }

    @Test
    public void readsGzipCompressedClaimsFiles() throws IOException {
        final Path claimsDir = temporaryFolder.newFolder("gzip", "player-claims").toPath();
        final Map<String, int[][][]> dimensions = new LinkedHashMap<>();
        dimensions.put("minecraft:overworld", new int[][][]{{{7, 7}}});
        writeClaimsFile(claimsDir.resolve("22222222-2222-2222-2222-222222222222.nbt"), dimensions, true);

        final OpenPartiesClaims parsed = OpenPartiesClaims.loadDirectory(claimsDir, "minecraft:overworld");
        assertTrue(parsed.isClaimed(7, 7));
        assertFalse(parsed.isClaimed(7, 8));
    }

    @Test
    public void missingDirectoryMeansNoClaimsAndMalformedFileFailsClosed() throws IOException {
        final Path missing = temporaryFolder.getRoot().toPath().resolve("absent");
        assertTrue(OpenPartiesClaims.loadDirectory(missing, "minecraft:overworld").isEmpty());

        final Path claimsDir = temporaryFolder.newFolder("bad", "player-claims").toPath();
        Files.write(claimsDir.resolve("corrupt.nbt"), new byte[]{0x0A, 0x00, 0x10, 0x41});
        try {
            OpenPartiesClaims.loadDirectory(claimsDir, "minecraft:overworld");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("corrupt.nbt"));
        }
    }

    @Test
    public void claimIndexCombinesSources() {
        final ChunkClaims first = (x, z) -> x == 1 && z == 2;
        final ChunkClaims second = (x, z) -> x == -5 && z == 9;
        final ClaimIndex index = ClaimIndex.of(first, second);
        assertTrue(index.isClaimed(1, 2));
        assertTrue(index.isClaimed(-5, 9));
        assertFalse(index.isClaimed(0, 0));
    }
}
