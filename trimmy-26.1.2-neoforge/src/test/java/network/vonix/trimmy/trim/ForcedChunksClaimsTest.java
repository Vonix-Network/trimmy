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

public class ForcedChunksClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static void writeString(final DataOutputStream out, final String value) throws IOException {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static void writeForced(final Path file, final boolean wrapped, final long... chunks) throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            if (wrapped) {
                out.writeByte(10);
                writeString(out, "data");
            }
            out.writeByte(12);
            writeString(out, "Forced");
            out.writeInt(chunks.length);
            for (final long chunk : chunks) {
                out.writeLong(chunk);
            }
            if (wrapped) {
                out.writeByte(0);
            }
            out.writeByte(0);
        }
        Files.createDirectories(file.getParent());
        final ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (final GZIPOutputStream gzip = new GZIPOutputStream(compressed)) {
            gzip.write(raw.toByteArray());
        }
        Files.write(file, compressed.toByteArray());
    }

    private static long chunkPos(final int x, final int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    @Test
    public void readsForcedChunksInWrappedAndDirectLayouts() throws IOException {
        final Path world = temporaryFolder.newFolder("world").toPath();
        final Path file = world.resolve("data/chunks.dat");
        writeForced(file, true, chunkPos(6, 6), chunkPos(-4, -5));
        final ForcedChunksClaims claims = ForcedChunksClaims.load(world);
        assertTrue(claims.isClaimed(6, 6));
        assertTrue(claims.isClaimed(-4, -5));
        assertFalse(claims.isClaimed(0, 0));
        assertEquals(2, claims.claimCount());
        assertEquals("forceload", claims.providerName());

        writeForced(file, false, chunkPos(32, 1));
        final ForcedChunksClaims direct = ForcedChunksClaims.load(world);
        assertTrue(direct.isClaimed(32, 1));
        assertEquals(1, direct.claimCount());
    }

    @Test
    public void missingFileEmptyAndMalformedFailsClosed() throws IOException {
        final Path world = temporaryFolder.newFolder("missing").toPath();
        assertTrue(ForcedChunksClaims.load(world).isEmpty());

        final Path file = world.resolve("data/chunks.dat");
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[]{0x0A, 0x00, 0x05, 0x41});
        try {
            ForcedChunksClaims.load(world);
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("chunks.dat"));
        }
    }
}
