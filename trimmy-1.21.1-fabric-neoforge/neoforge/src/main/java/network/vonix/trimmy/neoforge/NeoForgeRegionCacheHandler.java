package network.vonix.trimmy.neoforge;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** NeoForge 1.21.1 region-cache eviction (official runtime names, AT-open fields). */
public final class NeoForgeRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(chunkStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();
            final SimpleRegionStorage simple = sectionStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;
            final SimpleRegionStorage simple = entityStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionStorage(final RegionFileStorage storage) {
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = storage.regionCache;
        final ArrayList<RegionFile> cached = new ArrayList<>(cache.values());
        cache.clear();
        for (final RegionFile regionFile : cached) {
            try {
                regionFile.close();
            } catch (final IOException ignored) {
            }
        }
    }
}
