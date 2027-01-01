package network.vonix.trimmy.trim;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.Deflater;

/**
 * Builds minimal but structurally valid 1.18.2 region files for trim tests.
 */
final class TestWorlds {
    private TestWorlds() {
    }

    static final class Entry {
        final int slot;
        final long inhabitedTime;
        final boolean external;
        final byte[] nbt;

        Entry(final int slot, final long inhabitedTime) {
            this(slot, inhabitedTime, false);
        }

        Entry(final int slot, final long inhabitedTime, final boolean external) {
            this.slot = slot;
            this.inhabitedTime = inhabitedTime;
            this.external = external;
            this.nbt = chunkNbt(inhabitedTime);
        }
    }

    static byte[] chunkNbt(final long inhabitedTime) {
        try {
            final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            final DataOutputStream out = new DataOutputStream(bytes);
            out.writeByte(10); // root TAG_Compound
            out.writeUTF("");
            // DataVersion (int)
            out.writeByte(3);
            out.writeUTF("DataVersion");
            out.writeInt(2975);
            // sections: list of one compound with Y int (exercises tag skipping)
            out.writeByte(9);
            out.writeUTF("sections");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(3);
            out.writeUTF("Y");
            out.writeInt(0);
            out.writeByte(0);
            // InhabitedTime (long) at chunk root (1.18+ format)
            out.writeByte(4);
            out.writeUTF("InhabitedTime");
            out.writeLong(inhabitedTime);
            // Status (string)
            out.writeByte(8);
            out.writeUTF("Status");
            out.writeUTF("full");
            out.writeByte(0); // END
            out.flush();
            return compress(bytes.toByteArray());
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static byte[] compress(final byte[] data) {
        final Deflater deflater = new Deflater();
        deflater.setInput(data);
        deflater.finish();
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        final byte[] buffer = new byte[1024];
        while (!deflater.finished()) {
            final int count = deflater.deflate(buffer);
            out.write(buffer, 0, count);
        }
        deflater.end();
        return out.toByteArray();
    }

    /**
     * Writes a region file with entries starting at the given chunk slot (0..1023).
     * External entries also write their .mcc file next to the region file.
     */
    static Path writeRegion(final Path regionDirectory, final int regionX, final int regionZ, final Entry... entries) throws IOException {
        Files.createDirectories(regionDirectory);
        final Path regionFile = regionDirectory.resolve("r." + regionX + "." + regionZ + ".mca");
        final Map<Integer, Entry> sorted = new TreeMap<>();
        for (final Entry entry : entries) {
            sorted.put(entry.slot, entry);
        }
        final byte[] header = new byte[8192];
        final ByteArrayOutputStream sectors = new ByteArrayOutputStream();
        int nextSector = 2;
        for (final Entry entry : sorted.values()) {
            final byte[] nbt = entry.nbt;
            final int chunkX = (regionX << 5) + (entry.slot & 31);
            final int chunkZ = (regionZ << 5) + (entry.slot >> 5);
            if (entry.external) {
                final Path mcc = regionDirectory.resolve("c." + chunkX + "." + chunkZ + ".mcc");
                Files.write(mcc, nbt);
                final ByteBuffer sector = ByteBuffer.allocate(4096);
                sector.putInt(nbt.length + 1);
                sector.put((byte) (2 | 128));
                headerPutInt(header, entry.slot * 4, (nextSector << 8) | 1);
                headerPutInt(header, 4096 + entry.slot * 4, (int) (System.currentTimeMillis() / 1000L));
                sectors.write(sector.array());
                nextSector += 1;
            } else {
                final int length = nbt.length + 1;
                final int payloadSize = 5 + nbt.length;
                final int sectorCount = Math.max(1, (payloadSize + 4095) / 4096);
                final byte[] chunkSector = new byte[sectorCount * 4096];
                ByteBuffer.wrap(chunkSector).putInt(length).put((byte) 2).put(nbt);
                headerPutInt(header, entry.slot * 4, (nextSector << 8) | sectorCount);
                headerPutInt(header, 4096 + entry.slot * 4, (int) (System.currentTimeMillis() / 1000L));
                sectors.write(chunkSector);
                nextSector += sectorCount;
            }
        }
        final ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(header);
        file.write(sectors.toByteArray());
        Files.write(regionFile, file.toByteArray());
        return regionFile;
    }

    private static void headerPutInt(final byte[] header, final int offset, final int value) {
        header[offset] = (byte) (value >>> 24);
        header[offset + 1] = (byte) (value >>> 16);
        header[offset + 2] = (byte) (value >>> 8);
        header[offset + 3] = (byte) value;
    }
}
