package network.vonix.trimmy.trim;

import network.vonix.trimmy.data.NbtReader;
import network.vonix.trimmy.data.NbtValue;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class NbtReaderTest {
    private static void writeString(final DataOutputStream out, final String value) throws IOException {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static byte[] fixture() throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10); // root compound
            writeString(out, "");
            // nested compound with a list that must be skipped
            out.writeByte(10);
            writeString(out, "section");
            out.writeByte(9);
            writeString(out, "items");
            out.writeByte(10);
            out.writeInt(2);
            for (int i = 0; i < 2; ++i) {
                out.writeByte(3);
                writeString(out, "Y");
                out.writeInt(i);
                out.writeByte(0);
            }
            out.writeByte(0);
            // target long
            out.writeByte(4);
            writeString(out, "InhabitedTime");
            out.writeLong(6000L);
            // string after target
            out.writeByte(8);
            writeString(out, "Status");
            writeString(out, "full");
            out.writeByte(0);
        }
        return raw.toByteArray();
    }

    @Test
    public void streamsRootLongAndParsesFullTree() throws IOException {
        final byte[] bytes = fixture();
        assertEquals(6000L, NbtReader.readRootLongBytes(bytes, false, "InhabitedTime"));
        assertEquals(0L, NbtReader.readRootLongBytes(bytes, false, "Missing"));

        final NbtValue root = NbtReader.readBytes(bytes, false);
        assertTrue(root.isCompound());
        assertEquals(6000L, root.get("InhabitedTime").asLong());
        assertEquals("full", root.get("Status").asString());
        assertTrue(root.get("section").get("items").asList().size() == 2);
    }

    @Test
    public void readsPre118NestedLevelInhabitedTime() throws IOException {
        final ByteArrayOutputStream raw = new ByteArrayOutputStream();
        try (final DataOutputStream out = new DataOutputStream(raw)) {
            out.writeByte(10);
            writeString(out, "");
            out.writeByte(10);
            writeString(out, "Level");
            out.writeByte(4);
            writeString(out, "InhabitedTime");
            out.writeLong(7000L);
            out.writeByte(8);
            writeString(out, "Status");
            writeString(out, "full");
            out.writeByte(0);
            out.writeByte(0);
        }
        final byte[] bytes = raw.toByteArray();
        assertEquals(7000L, NbtReader.readChunkInhabitedTimeBytes(bytes, false));
        assertEquals(6000L, NbtReader.readChunkInhabitedTimeBytes(fixture(), false));
    }

    @Test
    public void rejectsTruncatedAndInvalidData() {
        try {
            NbtReader.readBytes(new byte[]{0x0A, 0x00, 0x00, 0x0A, 0x00, 0x01, 'a'}, false);
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("truncated") || expected.getMessage().contains("NBT"));
        }
        try {
            NbtReader.readBytes(new byte[]{0x02, 0x00, 0x00, 0x00, 0x01}, false);
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("compound"));
        }
    }
}
