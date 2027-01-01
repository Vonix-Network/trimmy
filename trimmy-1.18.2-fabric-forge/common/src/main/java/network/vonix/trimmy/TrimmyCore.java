package network.vonix.trimmy;

import network.vonix.trimmy.platform.RegionCacheHandler;

import java.nio.file.Path;

/**
 * Loader-neutral runtime state shared by every Trimmy platform module.
 */
public final class TrimmyCore {
    public static final String MOD_ID = "trimmy";
    public static final String VERSION = "1.6.0";

    private static TrimmyConfig config = new TrimmyConfig();
    private static volatile Path configDirectory;
    private static volatile RegionCacheHandler regionCacheHandler = level -> {
    };

    private TrimmyCore() {
    }

    public static synchronized void configure(final Path configDirectory, final RegionCacheHandler handler) {
        if (handler != null) {
            regionCacheHandler = handler;
        }
        if (configDirectory != null) {
            TrimmyCore.configDirectory = configDirectory;
            config = TrimmyConfig.load(configDirectory);
        }
    }

    public static synchronized void onServerStarting(final Path configDirectory) {
        if (configDirectory != null) {
            TrimmyCore.configDirectory = configDirectory;
            config = TrimmyConfig.load(configDirectory);
        }
        config.reload();
        TrimmyLog.info("Trimmy {} ready (threshold={} ticks, confirmTimeout={}s, schedule={}, backup={})",
                VERSION, config.getInhabitedTimeTicks(), config.getConfirmTimeoutSeconds(),
                config.isScheduleEnabled() ? "enabled every " + config.getScheduleIntervalMinutes() + "min"
                        : "disabled",
                config.getBackupCommand().isEmpty() ? "no hook" : "configured");
    }

    public static synchronized void onServerStarting() {
        onServerStarting(null);
    }

    public static synchronized TrimmyConfig getConfig() {
        return config;
    }

    /** The directory holding trimmy.toml; reports are written next to it. */
    public static Path getConfigDirectory() {
        return configDirectory;
    }

    public static RegionCacheHandler getRegionCacheHandler() {
        return regionCacheHandler;
    }
}
