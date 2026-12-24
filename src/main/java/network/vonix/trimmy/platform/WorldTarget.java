package network.vonix.trimmy.platform;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Snapshot of one server dimension's on-disk layout. Captured on the server thread so the
 * trim worker can scan/write region files off-thread; cache eviction runs back on the
 * server thread after a real trim.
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
        final Path dimensionDirectory = DimensionType
                .getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT))
                .normalize().toAbsolutePath();
        return new WorldTarget(server, level, level.dimension().location().toString(), worldDirectory, dimensionDirectory);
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
        final Runnable task = () -> evictChunkStorageCaches(levelRef);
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

    private static void evictChunkStorageCaches(final ServerLevel world) {
        try {
            final ChunkStorage chunkStorage = world.getChunkSource().chunkMap;
            evictRegionCache(chunkStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) world.getPoiManager();
            evictRegionCache(sectionStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) world.entityManager.permanentStorage;
            evictRegionCache(entityStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionCache(final RegionFileStorage storage) {
        final List<RegionFile> cached = new ArrayList<>(storage.regionCache.values());
        storage.regionCache.clear();
        for (final RegionFile regionFile : cached) {
            try {
                regionFile.close();
            } catch (final IOException ignored) {
            }
        }
    }
}
