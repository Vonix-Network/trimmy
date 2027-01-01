package network.vonix.trimmy.platform;

/**
 * Paper has no Minecraft region cache to evict, so the handler is a no-op. The parameter
 * is Object so this package compiles without any Minecraft server classes.
 */
public interface RegionCacheHandler {
    void evict(Object level);
}
