package network.vonix.trimmy.platform;

import network.vonix.trimmy.TrimmyCore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Snapshot of one server dimension's on-disk layout. Captured on the server thread so the
 * trim worker can scan/write region files off-thread; cache eviction runs back on the
 * server thread after a real trim through the loader-specific RegionCacheHandler.
 */
public final class WorldTarget {
    private final MinecraftServer server;
    private final ServerLevel level;
    private final String id;
    private final Path worldDirectory;
    private final Path dimensionDirectory;
    private final Path regionDirectory;
    private final Path poiDirectory;
    private final Path entitiesDirectory;

    private WorldTarget(final MinecraftServer server, final ServerLevel level, final String id,
                        final Path worldDirectory, final Path dimensionDirectory) {
        this.server = server;
        this.level = level;
        this.id = id;
        this.worldDirectory = worldDirectory;
        this.dimensionDirectory = dimensionDirectory;
        this.regionDirectory = dimensionDirectory.resolve("region");
        this.poiDirectory = dimensionDirectory.resolve("poi");
        this.entitiesDirectory = dimensionDirectory.resolve("entities");
    }

    public static WorldTarget of(final MinecraftServer server, final ServerLevel level) {
        final Path worldDirectory = server.getWorldPath(LevelResource.ROOT).normalize().toAbsolutePath();
        final String id = level.dimension().identifier().toString();
        final Path dimensionDirectory = dimensionDirectory(worldDirectory, id);
        return new WorldTarget(server, level, id, worldDirectory, dimensionDirectory);
    }

    private static Path dimensionDirectory(final Path worldDirectory, final String dimensionId) {
        if ("minecraft:overworld".equals(dimensionId)) {
            return worldDirectory;
        }
        if ("minecraft:the_nether".equals(dimensionId)) {
            return worldDirectory.resolve("DIM-1");
        }
        if ("minecraft:the_end".equals(dimensionId)) {
            return worldDirectory.resolve("DIM1");
        }
        final int colon = dimensionId.indexOf(':');
        final String namespace = colon > 0 ? dimensionId.substring(0, colon) : "minecraft";
        final String path = colon > 0 ? dimensionId.substring(colon + 1) : dimensionId;
        return worldDirectory.resolve("dimensions").resolve(namespace).resolve(path);
    }

    public String getId() {
        return id;
    }

    public ServerLevel getLevel() {
        return level;
    }

    public Path getWorldDirectory() {
        return worldDirectory;
    }

    public Path getDimensionDirectory() {
        return dimensionDirectory;
    }

    public Path getRegionDirectory() {
        return Files.isDirectory(regionDirectory) ? regionDirectory : null;
    }

    public Path getPoiDirectory() {
        return Files.isDirectory(poiDirectory) ? poiDirectory : null;
    }

    public Path getEntitiesDirectory() {
        return Files.isDirectory(entitiesDirectory) ? entitiesDirectory : null;
    }

    /**
     * Drops Minecraft's cached RegionFile handles (with in-memory region headers) after a
     * real trim so subsequent server saves reopen the trimmed files and never restore
     * zeroed header entries.
     */
    public void reloadChunkStorage() {
        final MinecraftServer serverRef = server;
        final ServerLevel levelRef = level;
        final Runnable task = () -> TrimmyCore.getRegionCacheHandler().evict(levelRef);
        if (Thread.currentThread() == serverRef.getRunningThread()) {
            task.run();
            return;
        }
        final CompletableFuture<Void> done = new CompletableFuture<>();
        serverRef.execute(() -> {
            try {
                task.run();
            } finally {
                done.complete(null);
            }
        });
        try {
            done.get(15, TimeUnit.SECONDS);
        } catch (final Exception ignored) {
            // Best effort: never fail the trim if the server is stopping.
        }
    }
}
