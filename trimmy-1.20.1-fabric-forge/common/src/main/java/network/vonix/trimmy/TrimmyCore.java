package network.vonix.trimmy;

import network.vonix.trimmy.platform.RegionCacheHandler;

import java.nio.file.Path;

/**
 * Loader-neutral runtime state shared by every Trimmy platform module.
 */
public final class TrimmyCore {
    public static final String MOD_ID = "trimmy";
    public static final String VERSION = "1.3.0";

    private static TrimmyConfig config = new TrimmyConfig();
    private static volatile RegionCacheHandler regionCacheHandler = level -> {
    };

    private TrimmyCore() {
    }

    public static synchronized void configure(final Path configDirectory, final RegionCacheHandler handler) {
        if (handler != null) {
            regionCacheHandler = handler;
        }
        if (configDirectory != null) {
            config = TrimmyConfig.load(configDirectory);
        }
    }

    public static synchronized void onServerStarting(final Path configDirectory) {
        if (configDirectory != null) {
            config = TrimmyConfig.load(configDirectory);
        }
        config.reload();
        TrimmyLog.info("Trimmy {} ready (threshold={} ticks, confirmTimeout={}s)",
                VERSION, config.getInhabitedTimeTicks(), config.getConfirmTimeoutSeconds());
    }

    public static synchronized void onServerStarting() {
        onServerStarting(null);
    }

    public static synchronized TrimmyConfig getConfig() {
        return config;
    }

    public static RegionCacheHandler getRegionCacheHandler() {
        return regionCacheHandler;
    }
}
