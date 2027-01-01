package network.vonix.trimmy.platform;

import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Best-effort region-cache eviction (reflection only). Uses reflection so it does not
 * hard-depend on internal field visibility; if the layout changed it safely does nothing.
 */
public final class ReflectiveRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final Object chunkSource = level.getChunkSource();
            final Object chunkMap = field(chunkSource, "chunkMap");
            final Object worker = field(chunkMap, "worker");
            final Object storage = field(worker, "storage");
            evictRegionStorage(storage);
        } catch (final Throwable ignored) {
        }
        try {
            final Object poi = level.getPoiManager();
            evictStorageChain(poi);
        } catch (final Throwable ignored) {
        }
        try {
            final Object manager = field(level, "entityManager");
            final Object entityStorage = field(manager, "permanentStorage");
            evictStorageChain(entityStorage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictStorageChain(final Object holder) throws Exception {
        Object node = holder;
        try {
            node = field(node, "simpleRegionStorage");
        } catch (final NoSuchFieldException ignored) {
        }
        try {
            node = field(node, "worker");
        } catch (final NoSuchFieldException ignored) {
        }
        try {
            node = field(node, "storage");
        } catch (final NoSuchFieldException ignored) {
        }
        evictRegionStorage(node);
    }

    private static void evictRegionStorage(final Object storage) throws Exception {
        final Object cacheObject = field(storage, "regionCache");
        if (!(cacheObject instanceof Map<?, ?> cache)) {
            return;
        }
        final List<Object> cached = new ArrayList<>(cache.values());
        cache.clear();
        for (final Object regionFile : cached) {
            closeQuietly(regionFile);
        }
    }

    private static void closeQuietly(final Object regionFile) {
        try {
            final Method close = regionFile.getClass().getMethod("close");
            close.invoke(regionFile);
        } catch (final Throwable ignored) {
        }
    }

    private static Object field(Object target, final String name) throws Exception {
        Class<?> current = target.getClass();
        while (current != null) {
            try {
                final Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (final NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
}
