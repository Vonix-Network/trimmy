package network.vonix.trimmy.fabric;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import network.vonix.trimmy.fabric.mixin.*;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** Fabric region-cache eviction using Mixin accessors (intermediary-safe). */
public final class FabricRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final Object chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(((IOWorkerAccessor) ((ChunkStorageAccessor) chunkStorage).trimmyGetWorker()).trimmyGetStorage());
        } catch (final Throwable ignored) {
        }
        try {
            final Object poi = level.getPoiManager();
            final Object simple = ((SectionStorageAccessor) poi).trimmyGetSimpleRegionStorage();
            evictRegionStorage(((IOWorkerAccessor) ((SimpleRegionStorageAccessor) simple).trimmyGetWorker()).trimmyGetStorage());
        } catch (final Throwable ignored) {
        }
        try {
            final Object manager = ((ServerLevelAccessor) level).trimmyGetEntityManager();
            final Object entityStorage = ((PersistentEntitySectionManagerAccessor) manager).trimmyGetPermanentStorage();
            final Object simple = ((EntityStorageAccessor) entityStorage).trimmyGetSimpleRegionStorage();
            evictRegionStorage(((IOWorkerAccessor) ((SimpleRegionStorageAccessor) simple).trimmyGetWorker()).trimmyGetStorage());
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionStorage(final RegionFileStorage storage) {
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = ((RegionFileStorageAccessor) (Object) storage).trimmyGetRegionCache();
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
