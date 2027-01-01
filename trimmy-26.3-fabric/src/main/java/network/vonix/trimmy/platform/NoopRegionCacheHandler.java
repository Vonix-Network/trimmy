package network.vonix.trimmy.platform;

import net.minecraft.server.level.ServerLevel;

/**
 * No-op cache handler for lanes that do not evict Minecraft's region cache. Used by
 * pre-1.17/1.18 compatibility lanes where cached-handle layout differs; operators must
 * restart the server after a real trim on those lanes.
 */
public final class NoopRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
    }
}
