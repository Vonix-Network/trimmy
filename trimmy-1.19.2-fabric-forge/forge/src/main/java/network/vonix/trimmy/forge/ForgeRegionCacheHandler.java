package network.vonix.trimmy.forge;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** Forge region-cache eviction using access-transformed region storage fields. */
public final class ForgeRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(chunkStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();
            evictRegionStorage(sectionStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;
            evictRegionStorage(entityStorage.worker.storage);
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
