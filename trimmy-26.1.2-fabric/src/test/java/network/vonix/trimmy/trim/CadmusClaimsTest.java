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
import java.util.zip.GZIPOutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class CadmusClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static void writeString(final DataOutputStream out, final String value) throws IOException {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static void tagString(final DataOutputStream out, final String name, final String value) throws IOException {
        out.writeByte(8);
        writeString(out, name);
        writeString(out, value);
    }

    private static void tagLongArray(final DataOutputStream out, final String name, final long... values) throws IOException {
        out.writeByte(12);
        writeString(out, name);
        out.writeInt(values.length);
        for (final long value : values) {
            out.writeLong(value);
        }
    }

    private static void tagByte(final DataOutputStream out, final String name, final int value) throws IOException {
        out.writeByte(1);
        writeString(out, name);
        out.writeByte(value);
    }

    private static void tagCompoundStart(final DataOutputStream out, final String name) throws IOException {
        out.writeByte(10);
        writeString(out, name);
    }

    private static void endCompound(final DataOutputStream out) throws IOException {
        out.writeByte(0);
    }

    private static void writeGzip(final Path file, final byte[] data) throws IOException {
        Files.createDirectories(file.getParent());
        final ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (final GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(data);
        }
        Files.write(file, compressed.toByteArray());
    }

    private static long blockPos(final int x, final int y, final int z) {
        return (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12) | ((long) y & 0xFFFL);
    }

    private static void writeCadmusV1(final Path file, final long... packed) throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            tagLongArray(out, "p:11111111-1111-1111-1111-111111111111", packed);
            endCompound(out);
        }
        writeGzip(file, raw.toByteArray());
    }

    private static void writeCadmusV2(final Path file, final long... packed) throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            tagCompoundStart(out, "cadmus:individual");
            tagLongArray(out, "11111111-1111-1111-1111-111111111111", packed);
            endCompound(out);
            endCompound(out);
        }
        writeGzip(file, raw.toByteArray());
    }

    @Test
    public void readsV1LongArrayAndV2ProviderLayoutsIncludingNegativeChunks() throws IOException {
        final Path world = temporaryFolder.newFolder("world").toPath();
        final long chunkLong = (6L << 32) | 6L; // legacy compound key for chunk (6,6)
        final Path v1 = world.resolve("data/cadmus_claims.dat");
        writeCadmusV1(v1, blockPos(0, 0, 0), blockPos(-2, 1, -3));
        CadmusClaims claims = CadmusClaims.load(world);
        assertTrue(claims.isClaimed(0, 0));
        assertTrue(claims.isClaimed(-2, -3));
        assertFalse(claims.isClaimed(1, 0));
        assertEquals(2, claims.claimCount());
        assertEquals("cadmus", claims.providerName());

        writeCadmusV2(v1, blockPos(5, 1, -7), blockPos(0, 0, 0));
        claims = CadmusClaims.load(world);
        assertTrue(claims.isClaimed(5, -7));
        assertTrue(claims.isClaimed(0, 0));
        assertFalse(claims.isClaimed(6, 6));

        // Legacy Cadmus 1.x compound keyed by ChunkPos.toLong string
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            tagCompoundStart(out, "t:team-a");
            tagByte(out, String.valueOf(chunkLong), 0);
            endCompound(out);
            endCompound(out);
        }
        writeGzip(v1, raw.toByteArray());
        claims = CadmusClaims.load(world);
        assertTrue(claims.isClaimed(6, 6));
        assertEquals(1, claims.claimCount());
    }

    @Test
    public void missingFileEmptyAndMalformedFailsClosed() throws IOException {
        final Path world = temporaryFolder.newFolder("missing").toPath();
        assertTrue(CadmusClaims.load(world).isEmpty());

        final Path file = world.resolve("data/cadmus_claims.dat");
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[]{0x0A, 0x00, 0x10, 0x41});
        try {
            CadmusClaims.load(world);
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("cadmus_claims.dat"));
        }
    }

    @Test
    public void blockPosDecodingHandlesNegativeCoordinates() {
        final int[] decoded = CadmusClaims.decodeBlockPos(blockPos(-1234, 1, -5678));
        assertEquals(-1234, decoded[0]);
        assertEquals(1, decoded[1]);
        assertEquals(-5678, decoded[2]);
    }
}
