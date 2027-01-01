package network.vonix.trimmy.platform;

import net.minecraft.server.MinecraftServer;
import network.vonix.trimmy.command.TrimmyCommand;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Drives {@link TrimmyCommand#onServerTick(MinecraftServer)} once per second on the
 * server thread. Uses a plain daemon scheduled executor so every loader/version works
 * without a loader-specific tick event; the command throttles and never throws.
 */
public final class TrimmyTicker {
    private static ScheduledExecutorService ticker;

    private TrimmyTicker() {
    }

    /** Starts the ticker once for this server; later calls are ignored. */
    public static synchronized void start(final MinecraftServer server) {
        if (ticker != null) {
            return;
        }
        ticker = Executors.newSingleThreadScheduledExecutor(runnable -> {
            final Thread thread = new Thread(runnable, "trimmy-scheduler");
            thread.setDaemon(true);
            return thread;
        });
        ticker.scheduleAtFixedRate(() -> {
            try {
                server.execute(() -> TrimmyCommand.onServerTick(server));
            } catch (final Throwable ignored) {
                // The ticker must never take the server down.
            }
        }, 1000L, 1000L, TimeUnit.MILLISECONDS);
    }
}
