package network.vonix.trimmy.platform;

import net.minecraft.server.level.ServerLevel;

/**
 * Loader-specific hook that drops Minecraft's cached region-file handles after a real
 * trim so later saves reopen the trimmed files instead of restoring stale headers.
 */
@FunctionalInterface
public interface RegionCacheHandler {
    void evict(ServerLevel level);
}
