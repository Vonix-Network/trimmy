#!/usr/bin/env python3
"""Generates the Trimmy multi-lane repository (VSU-style) from shared core sources.

Lanes:
  trimmy-1.18.2-fabric-forge
  trimmy-1.19.2-fabric-forge
  trimmy-1.20.1-fabric-forge
  trimmy-1.21.1-fabric-neoforge
  trimmy-26.1.2-neoforge

Usage: python3 scripts/generate-lanes.py
Requires local VSU/vonix-connections wrapper templates on the build host.
"""
from pathlib import Path
import os
import shutil

ROOT = Path(__file__).resolve().parent.parent
SHARED = ROOT / "shared"
TEMPLATES = ROOT / "scripts" / "templates"
VSU = Path("/home/vibegonex/DEV/vonix-server-utilities")
CONN = Path("/home/vibegonex/DEV/vonix-connections")

VERSION = "1.6.0"
GROUP = "network.vonix.trimmy"
MOD_ID = "trimmy"

VERSIONS = [
    {
        "mc": "1.16.5",
        "dir": "trimmy-1.16.5-fabric-forge",
        "loaders": ["fabric", "forge"],
        "java": 11,
        "loom": "1.7-SNAPSHOT",
        "gradle": "8.10.2",
        "fabric_loader": "0.15.11",
        "fabric_api": "0.42.0+1.16",
        "forge": "1.16.5-36.2.42",
        "forge_loader": "36",
        "mc_range": "[1.16.5,1.17)",
        "neoforge": None,
        "neoforge_range": None,
        "fabric_command_v1": True,
        "pack_format": 6,
        "old_cache": True,
        "comments": "1.16.5 Fabric+Forge",
    },
    {
        "mc": "1.17.1",
        "dir": "trimmy-1.17.1-fabric-forge",
        "loaders": ["fabric", "forge"],
        "java": 17,
        "loom": "1.7-SNAPSHOT",
        "gradle": "8.10.2",
        "fabric_loader": "0.19.2",
        "fabric_api": "0.46.1+1.17",
        "forge": "1.17.1-37.1.1",
        "forge_loader": "37",
        "mc_range": "[1.17.1,1.18)",
        "neoforge": None,
        "neoforge_range": None,
        "fabric_command_v1": True,
        "pack_format": 7,
        "old_cache": True,
        "comments": "1.17.1 Fabric+Forge",
    },
    {
        "mc": "1.18.2",
        "dir": "trimmy-1.18.2-fabric-forge",
        "loaders": ["fabric", "forge"],
        "java": 17,
        "loom": "1.7-SNAPSHOT",
        "gradle": "8.10.2",
        "fabric_loader": "0.19.2",
        "fabric_api": "0.77.0+1.18.2",
        "forge": "1.18.2-40.3.11",
        "forge_loader": "40",
        "mc_range": "[1.18.2,1.19)",
        "neoforge": None,
        "neoforge_range": None,
        "fabric_command_v1": True,
        "pack_format": 8,
        "comments": "1.18.2 Fabric+Forge",
    },
    {
        "mc": "1.19.2",
        "dir": "trimmy-1.19.2-fabric-forge",
        "loaders": ["fabric", "forge"],
        "java": 17,
        "loom": "1.7-SNAPSHOT",
        "gradle": "8.10.2",
        "fabric_loader": "0.19.2",
        "fabric_api": "0.77.0+1.19.2",
        "forge": "1.19.2-43.5.1",
        "forge_loader": "43",
        "mc_range": "[1.19.2,1.20)",
        "neoforge": None,
        "neoforge_range": None,
        "fabric_command_v1": False,
        "pack_format": 9,
        "comments": "1.19.2 Fabric+Forge",
    },
    {
        "mc": "1.20.1",
        "dir": "trimmy-1.20.1-fabric-forge",
        "loaders": ["fabric", "forge"],
        "java": 17,
        "loom": "1.7-SNAPSHOT",
        "gradle": "8.10.2",
        "fabric_loader": "0.19.2",
        "fabric_api": "0.92.9+1.20.1",
        "forge": "1.20.1-47.4.10",
        "forge_loader": "47",
        "mc_range": "[1.20.1,1.21)",
        "neoforge": None,
        "neoforge_range": None,
        "fabric_command_v1": False,
        "pack_format": 15,
        "comments": "1.20.1 Fabric+Forge",
    },
    {
        "mc": "1.21.1",
        "dir": "trimmy-1.21.1-fabric-neoforge",
        "loaders": ["fabric", "neoforge"],
        "java": 21,
        "loom": "1.11-SNAPSHOT",
        "gradle": "8.14.3",
        "fabric_loader": "0.16.0",
        "fabric_api": "0.116.10+1.21.1",
        "forge": None,
        "forge_loader": None,
        "mc_range": "[1.21.1,1.21.2)",
        "neoforge": "21.1.215",
        "neoforge_range": "[21.1,)",
        "fabric_command_v1": False,
        "pack_format": 15,
        "comments": "1.21.1 Fabric+NeoForge",
    },
]


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def copy_shared_sources(dest_java_root: Path):
    src = SHARED / "main" / "java"
    for f in sorted(src.rglob("*.java")):
        rel = f.relative_to(src)
        target = dest_java_root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(f, target)


def copy_shared_tests(dest_test_root: Path):
    src = SHARED / "test" / "java"
    for f in sorted(src.rglob("*.java")):
        rel = f.relative_to(src)
        target = dest_test_root / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(f, target)


def modern_mc_api(mc: str) -> bool:
    """1.21.11 renamed ResourceLocation to Identifier and replaced hasPermission(int)."""
    return mc == "1.21.11" or mc.startswith("26.")


def command_source(mc: str) -> str:
    template = (TEMPLATES / "TrimmyCommand.java.tmpl").read_text(encoding="utf-8")
    if mc in ("1.16.5", "1.17.1", "1.18.2"):
        comp_import = "import net.minecraft.network.chat.TextComponent;"
        send = 'source.sendSuccess(new TextComponent("[Trimmy] " + message), true);'
        broadcast_import = "import net.minecraft.Util;\nimport net.minecraft.network.chat.ChatType;\n"
        broadcast_body = 'server.getPlayerList().broadcastMessage(new TextComponent("[Trimmy] " + message), net.minecraft.network.chat.ChatType.SYSTEM, net.minecraft.Util.NIL_UUID);'
    elif mc == "1.19.2":
        comp_import = "import net.minecraft.network.chat.Component;"
        send = 'source.sendSuccess(Component.literal("[Trimmy] " + message), true);'
        broadcast_import = ""
        broadcast_body = 'server.getPlayerList().broadcastSystemMessage(Component.literal("[Trimmy] " + message), false);'
    else:
        comp_import = "import net.minecraft.network.chat.Component;"
        send = 'source.sendSuccess(() -> Component.literal("[Trimmy] " + message), true);'
        broadcast_import = ""
        broadcast_body = 'server.getPlayerList().broadcastSystemMessage(Component.literal("[Trimmy] " + message), false);'
    player_count = "server.getPlayerList().getPlayerCount()"
    if modern_mc_api(mc):
        dim_expr = "level.dimension().identifier().toString()"
        requires = ("source -> {\n"
                    "                    if (!source.isPlayer()) {\n"
                    "                        return true;\n"
                    "                    }\n"
                    "                    return source.permissions() instanceof net.minecraft.server.permissions.LevelBasedPermissionSet perms\n"
                    "                            && perms.level().isEqualOrHigherThan(net.minecraft.server.permissions.PermissionLevel.byId(4));\n"
                    "                }")
    else:
        dim_expr = "level.dimension().location().toString()"
        requires = "source -> source.hasPermission(4)"
    out = (template
            .replace("{COMPONENT_IMPORT}", comp_import)
            .replace("{BROADCAST_IMPORT}", broadcast_import)
            .replace("{SEND}", send)
            .replace("{BROADCAST_BODY}", broadcast_body)
            .replace("{PLAYER_COUNT}", player_count)
            .replace("{DIMENSION_ID_EXPR}", dim_expr)
            .replace("{REQUIRES}", requires))
    if modern_mc_api(mc):
        out = out.replace("candidate.dimension().location()", "candidate.dimension().identifier()")
    return out


def world_target_source(mc: str) -> str:
    template = (TEMPLATES / "WorldTarget.java.tmpl").read_text(encoding="utf-8")
    dim_expr = "level.dimension().identifier().toString()" if modern_mc_api(mc) else "level.dimension().location().toString()"
    return template.replace("{DIMENSION_ID_EXPR}", dim_expr)


def fabric_mixin_sources(mc: str) -> dict:
    modern = mc == "1.21.1"
    files = {}
    files["ChunkStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ChunkStorage.class)
public interface ChunkStorageAccessor {
    @Accessor("worker")
    IOWorker trimmyGetWorker();
}
'''
    files["IOWorkerAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(IOWorker.class)
public interface IOWorkerAccessor {
    @Accessor("storage")
    RegionFileStorage trimmyGetStorage();
}
'''
    files["RegionFileStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RegionFileStorage.class)
public interface RegionFileStorageAccessor {
    @Accessor("regionCache")
    Long2ObjectLinkedOpenHashMap<RegionFile> trimmyGetRegionCache();
}
'''
    files["ServerLevelAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerLevel.class)
public interface ServerLevelAccessor {
    @Accessor("entityManager")
    PersistentEntitySectionManager<Entity> trimmyGetEntityManager();
}
'''
    files["PersistentEntitySectionManagerAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PersistentEntitySectionManager.class)
public interface PersistentEntitySectionManagerAccessor {
    @Accessor("permanentStorage")
    EntityPersistentStorage<?> trimmyGetPermanentStorage();
}
'''
    if modern:
        files["SectionStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SectionStorage.class)
public interface SectionStorageAccessor {
    @Accessor("simpleRegionStorage")
    SimpleRegionStorage trimmyGetSimpleRegionStorage();
}
'''
        files["SimpleRegionStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SimpleRegionStorage.class)
public interface SimpleRegionStorageAccessor {
    @Accessor("worker")
    IOWorker trimmyGetWorker();
}
'''
        files["EntityStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityStorage.class)
public interface EntityStorageAccessor {
    @Accessor("simpleRegionStorage")
    SimpleRegionStorage trimmyGetSimpleRegionStorage();
}
'''
    else:
        files["SectionStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(SectionStorage.class)
public interface SectionStorageAccessor {
    @Accessor("worker")
    IOWorker trimmyGetWorker();
}
'''
        files["EntityStorageAccessor.java"] = '''package network.vonix.trimmy.fabric.mixin;

import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityStorage.class)
public interface EntityStorageAccessor {
    @Accessor("worker")
    IOWorker trimmyGetWorker();
}
'''
    return files


def fabric_mixin_json(mc: str) -> str:
    modern = mc == "1.21.1"
    mixins = [
        "ChunkStorageAccessor", "IOWorkerAccessor", "RegionFileStorageAccessor",
        "ServerLevelAccessor", "PersistentEntitySectionManagerAccessor",
        "SectionStorageAccessor", "EntityStorageAccessor"
    ]
    if modern:
        mixins.append("SimpleRegionStorageAccessor")
    else:
        pass
    java_ver = "JAVA_21" if modern else "JAVA_17"
    entries = ",\n".join(f'    "{m}"' for m in mixins)
    return ('''{
  "required": true,
  "minVersion": "0.8",
  "package": "network.vonix.trimmy.fabric.mixin",
  "compatibilityLevel": "%s",
  "mixins": [
%s
  ],
  "client": [],
  "server": [],
  "injectors": {
    "defaultRequire": 1
  }
}
''' % (java_ver, entries))


def fabric_handler_source(mc: str) -> str:
    modern = mc == "1.21.1"
    if modern:
        poi = '''            final Object poi = level.getPoiManager();
            final Object simple = ((SectionStorageAccessor) poi).trimmyGetSimpleRegionStorage();
            evictRegionStorage(((IOWorkerAccessor) ((SimpleRegionStorageAccessor) simple).trimmyGetWorker()).trimmyGetStorage());'''
        entity = '''            final Object manager = ((ServerLevelAccessor) level).trimmyGetEntityManager();
            final Object entityStorage = ((PersistentEntitySectionManagerAccessor) manager).trimmyGetPermanentStorage();
            final Object simple = ((EntityStorageAccessor) entityStorage).trimmyGetSimpleRegionStorage();
            evictRegionStorage(((IOWorkerAccessor) ((SimpleRegionStorageAccessor) simple).trimmyGetWorker()).trimmyGetStorage());'''
    else:
        poi = '''            final Object poi = level.getPoiManager();
            evictRegionStorage(((IOWorkerAccessor) ((SectionStorageAccessor) poi).trimmyGetWorker()).trimmyGetStorage());'''
        entity = '''            final Object manager = ((ServerLevelAccessor) level).trimmyGetEntityManager();
            final Object entityStorage = ((PersistentEntitySectionManagerAccessor) manager).trimmyGetPermanentStorage();
            evictRegionStorage(((IOWorkerAccessor) ((EntityStorageAccessor) entityStorage).trimmyGetWorker()).trimmyGetStorage());'''
    return f'''package network.vonix.trimmy.fabric;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import network.vonix.trimmy.fabric.mixin.*;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** Fabric region-cache eviction using Mixin accessors (intermediary-safe). */
public final class FabricRegionCacheHandler implements RegionCacheHandler {{
    @Override
    public void evict(final ServerLevel level) {{
        try {{
            final Object chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(((IOWorkerAccessor) ((ChunkStorageAccessor) chunkStorage).trimmyGetWorker()).trimmyGetStorage());
        }} catch (final Throwable ignored) {{
        }}
        try {{
{poi}
        }} catch (final Throwable ignored) {{
        }}
        try {{
{entity}
        }} catch (final Throwable ignored) {{
        }}
    }}

    private static void evictRegionStorage(final RegionFileStorage storage) {{
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = ((RegionFileStorageAccessor) (Object) storage).trimmyGetRegionCache();
        final ArrayList<RegionFile> cached = new ArrayList<>(cache.values());
        cache.clear();
        for (final RegionFile regionFile : cached) {{
            try {{
                regionFile.close();
            }} catch (final IOException ignored) {{
            }}
        }}
    }}
}}
'''


def fabric_entry_source(v1: bool, old_cache: bool = False) -> str:
    if v1:
        cb_import = "import net.fabricmc.fabric.api.command.v1.CommandRegistrationCallback;"
        cb_reg = "        CommandRegistrationCallback.EVENT.register((dispatcher, dedicated) -> TrimmyCommand.register(dispatcher));"
    else:
        cb_import = "import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;"
        cb_reg = "        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> TrimmyCommand.register(dispatcher));"
    handler = 'NoopRegionCacheHandler' if old_cache else 'FabricRegionCacheHandler'
    extra_import = 'import network.vonix.trimmy.platform.NoopRegionCacheHandler;\n' if old_cache else ''
    return f'''package network.vonix.trimmy.fabric;

import net.fabricmc.api.ModInitializer;
{cb_import}
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;
{extra_import}
public final class TrimmyFabric implements ModInitializer {{
    @Override
    public void onInitialize() {{
        TrimmyCore.configure(FabricLoader.getInstance().getConfigDir(), new {handler}());
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {{
            TrimmyCore.onServerStarting();
            TrimmyTicker.start(server);
        }});
{cb_reg}
    }}
}}
'''


FORGE_AT_SRG = '''# Region file caches (evicted after trim so the server does not restore stale headers)
public net.minecraft.world.level.chunk.storage.ChunkStorage f_63495_ # worker
public net.minecraft.world.level.chunk.storage.IOWorker f_63518_ # storage
public net.minecraft.world.level.chunk.storage.RegionFileStorage f_63699_ # regionCache
public net.minecraft.world.level.chunk.storage.SectionStorage f_63773_ # worker
public net.minecraft.server.level.ServerLevel f_143244_ # entityManager
public net.minecraft.world.level.entity.PersistentEntitySectionManager f_157493_ # permanentStorage
public net.minecraft.world.level.chunk.storage.EntityStorage f_156539_ # worker
'''

NEOFORGE_AT_1211 = '''# Region file caches (evicted after trim so the server does not restore stale headers)
public net.minecraft.world.level.chunk.storage.ChunkStorage worker
public net.minecraft.world.level.chunk.storage.IOWorker storage
public net.minecraft.world.level.chunk.storage.RegionFileStorage regionCache
public net.minecraft.world.level.chunk.storage.SectionStorage simpleRegionStorage
public net.minecraft.world.level.chunk.storage.SimpleRegionStorage worker
public net.minecraft.server.level.ServerLevel entityManager
public net.minecraft.world.level.entity.PersistentEntitySectionManager permanentStorage
public net.minecraft.world.level.chunk.storage.EntityStorage simpleRegionStorage
'''

FORGE_HANDLER_SOURCE = '''package network.vonix.trimmy.forge;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** Forge region-cache eviction using access-transformed region storage fields. */
public final class ForgeRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(chunkStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();
            evictRegionStorage(sectionStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;
            evictRegionStorage(entityStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionStorage(final RegionFileStorage storage) {
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = storage.regionCache;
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
'''

NEOFORGE_HANDLER_1211 = FORGE_HANDLER_SOURCE.replace(
    "package network.vonix.trimmy.forge;", "package network.vonix.trimmy.neoforge;"
).replace(
    "final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;\n            evictRegionStorage(chunkStorage.worker.storage);",
    "final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;\n            evictRegionStorage(((net.minecraft.world.level.chunk.storage.SimpleRegionStorage) ((SimpleRegionStorageAccessor) (Object) chunkStorage).trimmyGetSimpleStorage()).worker.storage);"
).replace(
    "final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();\n            evictRegionStorage(sectionStorage.worker.storage);",
    "final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();\n            evictRegionStorage(((SimpleRegionStorage) sectionStorage.simpleRegionStorage).worker.storage);"
).replace(
    "final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;\n            evictRegionStorage(entityStorage.worker.storage);",
    "final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;\n            evictRegionStorage(((SimpleRegionStorage) entityStorage.simpleRegionStorage).worker.storage);"
)


def neoforge_1211_handler_source() -> str:
    return '''package network.vonix.trimmy.neoforge;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** NeoForge 1.21.1 region-cache eviction (official runtime names, AT-open fields). */
public final class NeoForgeRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(((SimpleRegionStorage) chunkStorage.worker.storage));
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();
            final SimpleRegionStorage simple = sectionStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;
            final SimpleRegionStorage simple = entityStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionStorage(final Object storageObject) {
        if (!(storageObject instanceof RegionFileStorage storage)) {
            return;
        }
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = storage.regionCache;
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
'''
# The 1.21.1 ChunkStorage.worker is IOWorker -> storage RegionFileStorage (same as 1.18-1.20).
# Keep a direct implementation instead of the SimpleRegionStorage placeholder above.
NEOFORGE_HANDLER_1211 = '''package network.vonix.trimmy.neoforge;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionFileStorage;
import net.minecraft.world.level.chunk.storage.SectionStorage;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import network.vonix.trimmy.platform.RegionCacheHandler;

import java.io.IOException;
import java.util.ArrayList;

/** NeoForge 1.21.1 region-cache eviction (official runtime names, AT-open fields). */
public final class NeoForgeRegionCacheHandler implements RegionCacheHandler {
    @Override
    public void evict(final ServerLevel level) {
        try {
            final ChunkStorage chunkStorage = level.getChunkSource().chunkMap;
            evictRegionStorage(chunkStorage.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final SectionStorage<?> sectionStorage = (SectionStorage<?>) (Object) level.getPoiManager();
            final SimpleRegionStorage simple = sectionStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
        try {
            final EntityStorage entityStorage = (EntityStorage) level.entityManager.permanentStorage;
            final SimpleRegionStorage simple = entityStorage.simpleRegionStorage;
            evictRegionStorage(simple.worker.storage);
        } catch (final Throwable ignored) {
        }
    }

    private static void evictRegionStorage(final RegionFileStorage storage) {
        final Long2ObjectLinkedOpenHashMap<RegionFile> cache = storage.regionCache;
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
'''


def forge_entry_source(mc: str = "1.18.2", old_cache: bool = False) -> str:
    handler = 'NoopRegionCacheHandler' if old_cache else 'ForgeRegionCacheHandler'
    extra_import = 'import network.vonix.trimmy.platform.NoopRegionCacheHandler;\n' if old_cache else ''
    if mc == "1.16.5":
        event_import = "import net.minecraftforge.fml.event.server.FMLServerStartingEvent;"
        event_type = "FMLServerStartingEvent"
    elif mc == "1.17.1":
        event_import = "import net.minecraftforge.fmlserverevents.FMLServerStartingEvent;"
        event_type = "FMLServerStartingEvent"
    else:
        event_import = "import net.minecraftforge.event.server.ServerStartingEvent;"
        event_type = "ServerStartingEvent"
    return '''package network.vonix.trimmy.forge;

import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
{event_import}
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;
{extra_import}
@Mod(TrimmyCore.MOD_ID)
public final class TrimmyForge {
    public TrimmyForge() {
        TrimmyCore.configure(FMLPaths.CONFIGDIR.get(), new {handler}());
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(final {event_type} event) {
        TrimmyCore.onServerStarting();
        TrimmyTicker.start(event.getServer());
    }
}
'''.replace('{extra_import}', extra_import).replace('{handler}', handler).replace('{event_import}', event_import).replace('{event_type}', event_type)

NEOFORGE_1211_ENTRY_SOURCE = '''package network.vonix.trimmy.neoforge;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.TrimmyTicker;

@Mod(TrimmyCore.MOD_ID)
public final class TrimmyNeoForge {
    public TrimmyNeoForge() {
        TrimmyCore.configure(FMLPaths.CONFIGDIR.get(), new NeoForgeRegionCacheHandler());
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(final ServerStartingEvent event) {
        TrimmyCore.onServerStarting();
        TrimmyTicker.start(event.getServer());
    }
}
'''


def fabric_mod_json(v: dict) -> str:
    java = v["java"]
    mixins_line = "" if v.get("old_cache") else '  "mixins": ["trimmy.mixins.json"],\n'
    return f'''{{
  "schemaVersion": 1,
  "id": "{MOD_ID}",
  "version": "${{version}}",
  "name": "Trimmy",
  "description": "Server-side world trim mod by Vonix Network: inhabited-time filter, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk.",
  "authors": ["Vonix Network"],
  "contact": {{"sources": "https://github.com/Vonix-Network/trimmy", "issues": "https://github.com/Vonix-Network/trimmy/issues"}},
  "license": "MIT",
  "environment": "server",
  "entrypoints": {{"main": ["network.vonix.trimmy.fabric.TrimmyFabric"]}},
{{MIXINS_LINE}}  "depends": {{
    "fabricloader": ">={v["fabric_loader"]}",
    "minecraft": "~{v["mc"]}",
    "java": ">={java}",
    "fabric-api": "*"
  }}
}}
'''.replace("{MIXINS_LINE}", mixins_line)


def forge_mods_toml(v: dict) -> str:
    return f'''modLoader = "javafml"
loaderVersion = "[{v["forge_loader"]},)"
license = "MIT"
issueTrackerURL = "https://github.com/Vonix-Network/trimmy/issues"

[[mods]]
modId = "{MOD_ID}"
version = "${{version}}"
displayName = "Trimmy"
displayURL = "https://github.com/Vonix-Network/trimmy"
authors = "Vonix Network"
description = "Server-side world trim mod (inspired by Chunky and MCA Selector) with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk."
displayTest = "IGNORE_SERVER_VERSION"

[[dependencies.{MOD_ID}]]
modId = "forge"
mandatory = true
versionRange = "[{v["forge_loader"]},)"
ordering = "NONE"
side = "BOTH"

[[dependencies.{MOD_ID}]]
modId = "minecraft"
mandatory = true
versionRange = "{v["mc_range"]}"
ordering = "NONE"
side = "BOTH"
'''


def neoforge_mods_toml(v: dict) -> str:
    return f'''modLoader = "javafml"
loaderVersion = "[4,)"
license = "MIT"
issueTrackerURL = "https://github.com/Vonix-Network/trimmy/issues"

[[mods]]
modId = "{MOD_ID}"
version = "${{version}}"
displayName = "Trimmy"
displayURL = "https://github.com/Vonix-Network/trimmy"
authors = "Vonix Network"
description = "Server-side world trim mod (inspired by Chunky and MCA Selector) with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk."
displayTest = "IGNORE_SERVER_VERSION"

[[dependencies.{MOD_ID}]]
modId = "neoforge"
type = "required"
versionRange = "{v["neoforge_range"]}"
ordering = "NONE"
side = "BOTH"

[[dependencies.{MOD_ID}]]
modId = "minecraft"
type = "required"
versionRange = "{v["mc_range"]}"
ordering = "NONE"
side = "BOTH"
'''


def root_build_gradle(v: dict) -> str:
    java = v["java"]
    return f'''plugins {{
    id 'dev.architectury.loom' version '{v["loom"]}' apply false
    id 'architectury-plugin' version '3.4-SNAPSHOT'
    id 'com.gradleup.shadow' version '8.3.6' apply false
}}

architectury {{
    minecraft = project.minecraft_version
}}

allprojects {{
    group = rootProject.maven_group
    version = rootProject.mod_version
}}

subprojects {{
    repositories {{
        mavenCentral()
        maven {{ url = 'https://libraries.minecraft.net/' }}
        maven {{ url = 'https://maven.fabricmc.net/' }}
    }}

    apply plugin: 'dev.architectury.loom'
    apply plugin: 'architectury-plugin'
    apply plugin: 'maven-publish'

    base {{
        archivesName = "trimmy-${{rootProject.minecraft_version}}-${{project.name}}"
    }}

    loom {{
        silentMojangMappingsLicense()
    }}

    dependencies {{
        minecraft "net.minecraft:minecraft:${{rootProject.minecraft_version}}"
        mappings loom.officialMojangMappings()
    }}

    java {{
        withSourcesJar()
        sourceCompatibility = JavaVersion.VERSION_{java}
        targetCompatibility = JavaVersion.VERSION_{java}
    }}

    tasks.withType(JavaCompile).configureEach {{
        options.encoding = 'UTF-8'
        options.release = {java}
    }}

    test {{
        useJUnit()
        testLogging {{
            events "passed", "skipped", "failed"
        }}
    }}
}}
'''


def settings_gradle(v: dict) -> str:
    includes = "\n".join(f"include '{x}'" for x in ["common"] + v["loaders"])
    return f'''pluginManagement {{
    repositories {{
        maven {{ url = 'https://maven.fabricmc.net/' }}
        maven {{ url = 'https://maven.architectury.dev/' }}
        maven {{ url = 'https://files.minecraftforge.net/maven/' }}
        maven {{ url = 'https://maven.neoforged.net/releases/' }}
        gradlePluginPortal()
    }}
}}

plugins {{
    id 'org.gradle.toolchains.foojay-resolver-convention' version '0.8.0'
}}

rootProject.name = 'trimmy-{v["mc"]}'

{includes}
'''


def gradle_properties(v: dict) -> str:
    props = [
        "org.gradle.jvmargs=-Xmx2G",
        "org.gradle.parallel=true",
        "",
        f"mod_version = {VERSION}",
        f"maven_group = {GROUP}",
        "archives_name = trimmy",
        f"enabled_platforms = {','.join(v['loaders'])}",
        "",
        f"minecraft_version = {v['mc']}",
        f"fabric_loader_version = {v['fabric_loader']}",
        f"fabric_api_version = {v['fabric_api']}",
    ]
    if v["forge"]:
        props.append(f"forge_version = {v['forge']}")
    if v["neoforge"]:
        props.append(f"neoforge_version = {v['neoforge']}")
    return "\n".join(props) + "\n"


def platform_build(kind: str, mc: str) -> str:
    if kind == "fabric":
        dep_lines = '''    modImplementation "net.fabricmc:fabric-loader:$rootProject.fabric_loader_version"
    modImplementation "net.fabricmc.fabric-api:fabric-api:$rootProject.fabric_api_version"
'''
        platform_fn = "fabric()"
        dev_config = "developmentFabric"
        meta_file = "fabric.mod.json"
        extra = ""
    elif kind == "forge":
        dep_lines = '    forge "net.minecraftforge:forge:$rootProject.forge_version"\n'
        platform_fn = "forge()"
        dev_config = "developmentForge"
        meta_file = "META-INF/mods.toml"
        extra = "loom {\n    forge {}\n}\n\n"
    else:
        dep_lines = '    neoForge "net.neoforged:neoforge:$rootProject.neoforge_version"\n'
        platform_fn = "neoForge()"
        dev_config = "developmentNeoForge"
        meta_file = "META-INF/neoforge.mods.toml"
        extra = ""
    transform = {"fabric": "Fabric", "forge": "Forge", "neoforge": "NeoForge"}[kind]
    repos = ""
    if kind == "neoforge":
        repos = """repositories {
    mavenCentral()
    maven {
        name = 'NeoForged'
        url = 'https://maven.neoforged.net/releases'
    }
}

"""
    return f'''plugins {{
    id 'com.gradleup.shadow'
}}

{repos}{extra}architectury {{
    platformSetupLoomIde()
    {platform_fn}
}}

configurations {{
    common {{
        canBeResolved = true
        canBeConsumed = false
    }}
    compileClasspath.extendsFrom common
    runtimeClasspath.extendsFrom common
    {dev_config}.extendsFrom common
    shadowBundle {{
        canBeResolved = true
        canBeConsumed = false
    }}
}}

dependencies {{
{dep_lines}    common(project(path: ':common', configuration: 'namedElements')) {{ transitive = false }}
    shadowBundle project(path: ':common', configuration: 'transformProduction{transform}')
}}

processResources {{
    inputs.property 'version', project.version
    filesMatching('{meta_file}') {{
        expand version: inputs.properties.version
    }}
}}

shadowJar {{
    configurations = [project.configurations.shadowBundle]
    archiveClassifier = 'dev-shadow'
    exclude 'META-INF/*.SF'
    exclude 'META-INF/*.DSA'
    exclude 'META-INF/*.RSA'
}}

remapJar {{
    inputFile.set shadowJar.archiveFile
}}
'''


def generate_architectury_lane(v: dict):
    lane = ROOT / v["dir"]
    if lane.exists():
        shutil.rmtree(lane)
    lane.mkdir(parents=True)
    tpl = VSU / "vonix_server_utils-1.18.2-fabric-forge-template"
    for f in ["gradlew", "gradlew.bat"]:
        shutil.copy2(tpl / f, lane / f)
    os.chmod(lane / "gradlew", 0o755)
    (lane / "gradle" / "wrapper").mkdir(parents=True, exist_ok=True)
    # Wrapper jar from vonix-connections platform (generic wrapper jar)
    wrapper_platform = CONN / "platforms" / f"mc-{v['mc']}"
    wrapper_jar = wrapper_platform / "gradle" / "wrapper" / "gradle-wrapper.jar"
    if not wrapper_jar.exists():
        wrapper_jar = ROOT / "trimmy-1.18.2-fabric-forge" / "gradle" / "wrapper" / "gradle-wrapper.jar"
    shutil.copy2(wrapper_jar, lane / "gradle" / "wrapper" / "gradle-wrapper.jar")
    write(lane / "gradle" / "wrapper" / "gradle-wrapper.properties",
          f"distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\n"
          f"distributionUrl=https\\://services.gradle.org/distributions/gradle-{v['gradle']}-bin.zip\n"
          f"networkTimeout=10000\nvalidateDistributionUrl=true\n"
          f"zipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n")
    write(lane / "gradle.properties", gradle_properties(v))
    write(lane / "settings.gradle", settings_gradle(v))
    write(lane / "build.gradle", root_build_gradle(v))
    write(lane / ".gitignore", ".gradle/\nbuild/\nrun/\nout/\n")

    common = lane / "common"
    copy_shared_sources(common / "src" / "main" / "java")
    copy_shared_tests(common / "src" / "test" / "java")
    write(common / "src" / "main" / "java" / "network/vonix/trimmy/command/TrimmyCommand.java",
          command_source(v["mc"]))
    write(common / "src" / "main" / "java" / "network/vonix/trimmy/platform/WorldTarget.java",
          world_target_source(v["mc"]))
    write(common / "build.gradle", "architectury {\n    common rootProject.enabled_platforms.split(',')\n}\n\n"
                                   "dependencies {\n    testImplementation 'junit:junit:4.13.2'\n}\n")

    if "fabric" in v["loaders"]:
        fabric = lane / "fabric"
        write(fabric / "build.gradle", platform_build("fabric", v["mc"]))
        write(fabric / "src/main/resources/fabric.mod.json", fabric_mod_json(v))
        write(fabric / "src/main/java/network/vonix/trimmy/fabric/TrimmyFabric.java",
              fabric_entry_source(v["fabric_command_v1"], bool(v.get("old_cache"))))
        if not v.get("old_cache"):
            write(fabric / "src/main/resources/trimmy.mixins.json", fabric_mixin_json(v["mc"]))
            write(fabric / "src/main/java/network/vonix/trimmy/fabric/FabricRegionCacheHandler.java",
                  fabric_handler_source(v["mc"]))
            for name, content in fabric_mixin_sources(v["mc"]).items():
                write(fabric / "src/main/java/network/vonix/trimmy/fabric/mixin" / name, content)

    if "forge" in v["loaders"]:
        forge = lane / "forge"
        write(forge / "gradle.properties", "loom.platform = forge\n")
        write(forge / "build.gradle", platform_build("forge", v["mc"]))
        write(forge / "src/main/resources/META-INF/mods.toml", forge_mods_toml(v))
        write(forge / "src/main/resources/pack.mcmeta",
              '{\n  "pack": {\n    "description": "Trimmy resources",\n    "pack_format": %d\n  }\n}\n' % v["pack_format"])
        write(forge / "src/main/java/network/vonix/trimmy/forge/TrimmyForge.java", forge_entry_source(v["mc"], bool(v.get("old_cache"))))
        if not v.get("old_cache"):
            write(forge / "src/main/resources/META-INF/accesstransformer.cfg", FORGE_AT_SRG)
            write(forge / "src/main/java/network/vonix/trimmy/forge/ForgeRegionCacheHandler.java", FORGE_HANDLER_SOURCE)

    if "neoforge" in v["loaders"]:
        neo = lane / "neoforge"
        write(neo / "gradle.properties", "loom.platform = neoforge\n")
        write(neo / "build.gradle", platform_build("neoforge", v["mc"]))
        write(neo / "src/main/resources/META-INF/neoforge.mods.toml", neoforge_mods_toml(v))
        write(neo / "src/main/resources/META-INF/accesstransformer.cfg", NEOFORGE_AT_1211)
        write(neo / "src/main/java/network/vonix/trimmy/neoforge/TrimmyNeoForge.java", NEOFORGE_1211_ENTRY_SOURCE)
        write(neo / "src/main/java/network/vonix/trimmy/neoforge/NeoForgeRegionCacheHandler.java", NEOFORGE_HANDLER_1211)


# ---------------- 26.1.2 standalone NeoForge lane ----------------

NEOFORGE_26_ENTRY = '''package network.vonix.trimmy.neoforge;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.NeoForgeRegionCacheHandler;
import network.vonix.trimmy.platform.TrimmyTicker;

@Mod(TrimmyCore.MOD_ID)
public final class TrimmyNeoForge {
    public TrimmyNeoForge() {
        TrimmyCore.configure(null, new NeoForgeRegionCacheHandler());
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void onRegisterCommands(final RegisterCommandsEvent event) {
        TrimmyCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public void onServerStarting(final ServerStartingEvent event) {
        TrimmyCore.onServerStarting(event.getServer().getServerDirectory().resolve("config"));
        TrimmyTicker.start(event.getServer());
    }
}
'''

NEOFORGE_26_CACHE_HANDLER = '''package network.vonix.trimmy.platform;

import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Best-effort NeoForge 26.1.2 region-cache eviction. Uses reflection so it does not
 * hard-depend on internal field visibility; if the layout changed it safely does nothing.
 */
public final class NeoForgeRegionCacheHandler implements RegionCacheHandler {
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
'''


def generate_neoforge_26_lane():
    lane = ROOT / "trimmy-26.1.2-neoforge"
    if lane.exists():
        shutil.rmtree(lane)
    lane.mkdir(parents=True)
    tpl = VSU / "vonix_server_utils-26.1.2-neoforge-template"
    for f in ["gradlew", "gradlew.bat"]:
        shutil.copy2(tpl / f, lane / f)
    os.chmod(lane / "gradlew", 0o755)
    shutil.copytree(tpl / "gradle", lane / "gradle")
    write(lane / ".gitignore", ".gradle/\nbuild/\nrun/\nout/\n")
    write(lane / "gradle.properties", f'''org.gradle.jvmargs=-Xmx3G
org.gradle.daemon=false
org.gradle.parallel=true
org.gradle.configuration-cache=false

mod_version = {VERSION}
maven_group = {GROUP}
archives_name = trimmy

minecraft_version = 26.1.2
neoforge_version = 26.1.2.93
moddevgradle_version = 2.0.140
enabled_platforms = neoforge
single_loader = true
''')
    write(lane / "settings.gradle", '''pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        maven {
            name = "NeoForged"
            url = "https://maven.neoforged.net/releases"
            content { includeGroup "net.neoforged" }
        }
    }
}

plugins {
    id "org.gradle.toolchains.foojay-resolver-convention" version "0.8.0"
}

rootProject.name = "trimmy-26.1.2-neoforge"
''')
    write(lane / "build.gradle", '''plugins {
    id "net.neoforged.moddev" version "2.0.140"
    id "maven-publish"
}

version = mod_version
group = maven_group

base {
    archivesName = "trimmy-${minecraft_version}-neoforge"
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
    withSourcesJar()
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation "junit:junit:4.13.2"
    testRuntimeOnly "org.slf4j:slf4j-nop:2.0.13"
}

neoForge {
    version = neoforge_version
    runs {
        server {
            server()
            gameDirectory = project.file("runs/server")
        }
    }
    mods {
        trimmy {
            sourceSet sourceSets.main
        }
    }
}

processResources {
    inputs.property "version", project.version
    filesMatching("META-INF/neoforge.mods.toml") {
        expand version: project.version
    }
}

tasks.named("test") {
    useJUnit()
    testLogging {
        events "passed", "skipped", "failed"
    }
}
''')
    src_java = lane / "src/main/java"
    copy_shared_sources(src_java)
    copy_shared_tests(lane / "src/test/java")
    write(src_java / "network/vonix/trimmy/command/TrimmyCommand.java", command_source("26.1.2"))
    write(src_java / "network/vonix/trimmy/platform/WorldTarget.java", world_target_source("26.1.2"))
    write(src_java / "network/vonix/trimmy/platform/NeoForgeRegionCacheHandler.java", NEOFORGE_26_CACHE_HANDLER)
    write(src_java / "network/vonix/trimmy/neoforge/TrimmyNeoForge.java", NEOFORGE_26_ENTRY)
    write(lane / "src/main/resources/META-INF/neoforge.mods.toml", f'''modLoader = "javafml"
loaderVersion = "[11,)"
license = "MIT"
issueTrackerURL = "https://github.com/Vonix-Network/trimmy/issues"

[[mods]]
modId = "{MOD_ID}"
version = "${{version}}"
displayName = "Trimmy"
displayURL = "https://github.com/Vonix-Network/trimmy"
authors = "Vonix Network"
description = "Server-side world trim mod (inspired by Chunky and MCA Selector) with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk."
displayTest = "IGNORE_SERVER_VERSION"

[[dependencies.{MOD_ID}]]
modId = "neoforge"
type = "required"
versionRange = "[26.1.2.93,)"
ordering = "NONE"
side = "BOTH"

[[dependencies.{MOD_ID}]]
modId = "minecraft"
type = "required"
versionRange = "[26.1.2]"
ordering = "NONE"
side = "BOTH"
''')


# ---------------- standalone lanes for 1.21.11 and 26.x ----------------

REFLECTIVE_CACHE_HANDLER = NEOFORGE_26_CACHE_HANDLER.replace(
    "public final class NeoForgeRegionCacheHandler",
    "public final class ReflectiveRegionCacheHandler",
).replace(
    "Best-effort NeoForge 26.1.2 region-cache eviction",
    "Best-effort region-cache eviction (reflection only)",
)

STANDALONE_FABRIC_ENTRY = '''package network.vonix.trimmy.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.command.TrimmyCommand;
import network.vonix.trimmy.platform.ReflectiveRegionCacheHandler;
import network.vonix.trimmy.platform.TrimmyTicker;

public final class TrimmyFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        TrimmyCore.configure(FabricLoader.getInstance().getConfigDir(), new ReflectiveRegionCacheHandler());
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            TrimmyCore.onServerStarting();
            TrimmyTicker.start(server);
        });
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> TrimmyCommand.register(dispatcher));
    }
}
'''

STANDALONE_FABRIC_LANES = [
    {"mc": "1.21.11", "java": 21, "toolchain": 25, "gradle": "9.9.4", "minecraft_dep": "net.minecraft:minecraft:1.21.11",
     "mappings": True, "fabric_loader": "0.20.1", "fabric_api": "0.141.7+1.21.11"},
    {"mc": "26.1.2", "java": 25, "toolchain": 25, "gradle": "9.9.4", "minecraft_dep": "com.mojang:minecraft:26.1.2",
     "mappings": False, "fabric_loader": "0.20.1", "fabric_api": "0.155.5+26.1.2"},
    {"mc": "26.2", "java": 25, "toolchain": 25, "gradle": "9.9.4", "minecraft_dep": "com.mojang:minecraft:26.2",
     "mappings": False, "fabric_loader": "0.20.1", "fabric_api": "0.161.2+26.2"},
    {"mc": "26.3", "java": 25, "toolchain": 25, "gradle": "9.9.4", "minecraft_dep": "com.mojang:minecraft:26.3",
     "mappings": False, "fabric_loader": "0.20.1", "fabric_api": "0.170.0+26.3"},
    {"mc": "26.4.1", "java": 25, "toolchain": 25, "gradle": "9.9.4", "minecraft_dep": "com.mojang:minecraft:26.4.1",
     "mappings": False, "fabric_loader": "0.20.1", "fabric_api": "0.170.1+26.4.1"},
]

STANDALONE_NEOFORGE_LANES = [
    {"mc": "1.21.11", "java": 21, "gradle": "9.9.4", "neoforge": "21.11.45", "moddev": "2.0.140"},
    {"mc": "26.1.2", "java": 25, "gradle": "9.2.0", "neoforge": "26.1.2.93", "moddev": "2.0.140"},
    {"mc": "26.2", "java": 25, "gradle": "9.9.4", "neoforge": "26.2.0.95", "moddev": "2.0.152"},
    {"mc": "26.3", "java": 25, "gradle": "9.9.4", "neoforge": "26.3.0.119", "moddev": "2.0.152"},
    {"mc": "26.4.1", "java": 25, "gradle": "9.9.4", "neoforge": "26.4.1.9-beta", "moddev": "2.0.152"},
]


def copy_wrapper(lane: Path, tpl: Path, gradle: str):
    for f in ["gradlew", "gradlew.bat"]:
        shutil.copy2(tpl / f, lane / f)
    os.chmod(lane / "gradlew", 0o755)
    wrapper_dir = lane / "gradle" / "wrapper"
    if (tpl / "gradle" / "wrapper" / "gradle-wrapper.jar").exists():
        shutil.copytree(tpl / "gradle", lane / "gradle")
    else:
        wrapper_dir.mkdir(parents=True, exist_ok=True)
        shutil.copy2(ROOT / "trimmy-26.1.2-neoforge" / "gradle/wrapper/gradle-wrapper.jar",
                     wrapper_dir / "gradle-wrapper.jar")
    write(wrapper_dir / "gradle-wrapper.properties",
          "distributionBase=GRADLE_USER_HOME\ndistributionPath=wrapper/dists\n"
          f"distributionUrl=https\\://services.gradle.org/distributions/gradle-{gradle}-bin.zip\n"
          "networkTimeout=10000\nvalidateDistributionUrl=true\n"
          "zipStoreBase=GRADLE_USER_HOME\nzipStorePath=wrapper/dists\n")


def generate_standalone_fabric_lane(v: dict):
    lane = ROOT / f"trimmy-{v['mc']}-fabric"
    if lane.exists():
        shutil.rmtree(lane)
    lane.mkdir(parents=True)
    copy_wrapper(lane, VSU / "vonix_server_utils-26.1.2-neoforge-template", v["gradle"])
    write(lane / ".gitignore", ".gradle/\nbuild/\nrun/\nout/\n")
    write(lane / "gradle.properties", f'''org.gradle.jvmargs=-Xmx3G
org.gradle.daemon=false
org.gradle.parallel=true
org.gradle.configuration-cache=false

mod_version = {VERSION}
maven_group = {GROUP}
archives_name = trimmy
minecraft_version = {v["mc"]}
fabric_loader_version = {v["fabric_loader"]}
fabric_api_version = {v["fabric_api"]}
''')
    plugin = "id 'net.fabricmc.fabric-loom' version '1.20-SNAPSHOT'" if not v["mappings"] else "id 'fabric-loom' version '1.20.2'"
    mapping_dep = "" if not v["mappings"] else "    mappings loom.officialMojangMappings()\n"
    loader_scope = "implementation" if not v["mappings"] else "modImplementation"
    write(lane / "settings.gradle", '''pluginManagement {
    repositories {
        maven {
            name = 'Fabric'
            url = 'https://maven.fabricmc.net/'
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id 'org.gradle.toolchains.foojay-resolver-convention' version '0.8.0'
}

rootProject.name = 'trimmy-%s-fabric'
''' % v["mc"])
    write(lane / "build.gradle", f'''plugins {{
    {plugin}
}}

version = mod_version
group = maven_group

base {{
    archivesName = "trimmy-${{minecraft_version}}-fabric"
}}

java {{
    toolchain.languageVersion = JavaLanguageVersion.of({v["toolchain"]})
    withSourcesJar()
}}

repositories {{
    mavenCentral()
}}

dependencies {{
    minecraft "{v["minecraft_dep"]}"
{mapping_dep}    {loader_scope} "net.fabricmc:fabric-loader:${{fabric_loader_version}}"
    {loader_scope} "net.fabricmc.fabric-api:fabric-api:${{fabric_api_version}}"
    testImplementation "junit:junit:4.13.2"
    testRuntimeOnly "org.slf4j:slf4j-nop:2.0.13"
}}

tasks.withType(JavaCompile).configureEach {{
    it.options.release = {v["java"]}
}}

processResources {{
    inputs.property "version", project.version
    filesMatching("fabric.mod.json") {{
        expand version: project.version
    }}
}}

tasks.named("test") {{
    useJUnit()
    testLogging {{
        events "passed", "skipped", "failed"
    }}
}}
''')
    src_java = lane / "src/main/java"
    copy_shared_sources(src_java)
    copy_shared_tests(lane / "src/test/java")
    write(src_java / "network/vonix/trimmy/command/TrimmyCommand.java", command_source(v["mc"]))
    write(src_java / "network/vonix/trimmy/platform/WorldTarget.java", world_target_source(v["mc"]))
    write(src_java / "network/vonix/trimmy/platform/ReflectiveRegionCacheHandler.java", REFLECTIVE_CACHE_HANDLER)
    write(src_java / "network/vonix/trimmy/fabric/TrimmyFabric.java", STANDALONE_FABRIC_ENTRY)
    write(lane / "src/main/resources/fabric.mod.json", f'''{{
  "schemaVersion": 1,
  "id": "{MOD_ID}",
  "version": "${{version}}",
  "name": "Trimmy",
  "description": "Server-side world trim mod by Vonix Network: inhabited-time filter, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk.",
  "authors": ["Vonix Network"],
  "contact": {{"sources": "https://github.com/Vonix-Network/trimmy", "issues": "https://github.com/Vonix-Network/trimmy/issues"}},
  "license": "MIT",
  "environment": "server",
  "entrypoints": {{"main": ["network.vonix.trimmy.fabric.TrimmyFabric"]}},
  "depends": {{
    "fabricloader": ">={v["fabric_loader"]}",
    "minecraft": "~{v["mc"]}",
    "java": ">={v["java"]}",
    "fabric-api": "*"
  }}
}}
''')


def generate_standalone_neoforge_lane(v: dict, handler_class: str = "NeoForgeRegionCacheHandler"):
    lane = ROOT / f"trimmy-{v['mc']}-neoforge"
    if lane.exists():
        shutil.rmtree(lane)
    lane.mkdir(parents=True)
    copy_wrapper(lane, VSU / "vonix_server_utils-26.1.2-neoforge-template", v["gradle"])
    write(lane / ".gitignore", ".gradle/\nbuild/\nrun/\nout/\n")
    write(lane / "gradle.properties", f'''org.gradle.jvmargs=-Xmx3G
org.gradle.daemon=false
org.gradle.parallel=true
org.gradle.configuration-cache=false

mod_version = {VERSION}
maven_group = {GROUP}
archives_name = trimmy

minecraft_version = {v["mc"]}
neoforge_version = {v["neoforge"]}
moddevgradle_version = {v["moddev"]}
enabled_platforms = neoforge
single_loader = true
''')
    write(lane / "settings.gradle", f'''pluginManagement {{
    repositories {{
        gradlePluginPortal()
        mavenCentral()
        maven {{
            name = "NeoForged"
            url = "https://maven.neoforged.net/releases"
            content {{ includeGroup "net.neoforged" }}
        }}
    }}
}}

plugins {{
    id "org.gradle.toolchains.foojay-resolver-convention" version "0.8.0"
}}

rootProject.name = "trimmy-{v["mc"]}-neoforge"
''')
    write(lane / "build.gradle", f'''plugins {{
    id "net.neoforged.moddev" version "{v["moddev"]}"
    id "maven-publish"
}}

version = mod_version
group = maven_group

base {{
    archivesName = "trimmy-${{minecraft_version}}-neoforge"
}}

java {{
    toolchain.languageVersion = JavaLanguageVersion.of({v["java"]})
    withSourcesJar()
}}

repositories {{
    mavenCentral()
    maven {{ url = "https://libraries.minecraft.net/" }}
}}

dependencies {{
    testImplementation "junit:junit:4.13.2"
    testRuntimeOnly "org.slf4j:slf4j-nop:2.0.13"
}}

neoForge {{
    version = neoforge_version
    runs {{
        server {{
            server()
            gameDirectory = project.file("runs/server")
        }}
    }}
    mods {{
        trimmy {{
            sourceSet sourceSets.main
        }}
    }}
}}

processResources {{
    inputs.property "version", project.version
    filesMatching("META-INF/neoforge.mods.toml") {{
        expand version: project.version
    }}
}}

tasks.named("test") {{
    useJUnit()
    testLogging {{
        events "passed", "skipped", "failed"
    }}
}}
''')
    src_java = lane / "src/main/java"
    copy_shared_sources(src_java)
    copy_shared_tests(lane / "src/test/java")
    write(src_java / "network/vonix/trimmy/command/TrimmyCommand.java", command_source(v["mc"]))
    write(src_java / "network/vonix/trimmy/platform/WorldTarget.java", world_target_source(v["mc"]))
    handler_name = "ReflectiveRegionCacheHandler" if handler_class == "ReflectiveRegionCacheHandler" else "NeoForgeRegionCacheHandler"
    handler_src = REFLECTIVE_CACHE_HANDLER if handler_class == "ReflectiveRegionCacheHandler" else NEOFORGE_26_CACHE_HANDLER
    write(src_java / f"network/vonix/trimmy/platform/{handler_name}.java", handler_src)
    entry = NEOFORGE_26_ENTRY.replace("NeoForgeRegionCacheHandler", handler_name)
    write(src_java / "network/vonix/trimmy/neoforge/TrimmyNeoForge.java", entry)
    write(lane / "src/main/resources/META-INF/neoforge.mods.toml", f'''modLoader = "javafml"
loaderVersion = "[11,)"
license = "MIT"
issueTrackerURL = "https://github.com/Vonix-Network/trimmy/issues"

[[mods]]
modId = "{MOD_ID}"
version = "${{version}}"
displayName = "Trimmy"
displayURL = "https://github.com/Vonix-Network/trimmy"
authors = "Vonix Network"
description = "Server-side world trim mod (inspired by Chunky and MCA Selector) with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk."
displayTest = "IGNORE_SERVER_VERSION"

[[dependencies.{MOD_ID}]]
modId = "neoforge"
type = "required"
versionRange = "[{v["neoforge"]},)"
ordering = "NONE"
side = "BOTH"

[[dependencies.{MOD_ID}]]
modId = "minecraft"
type = "required"
versionRange = "[{v["mc"]}]"
ordering = "NONE"
side = "BOTH"
''')


if __name__ == "__main__":
    for version in VERSIONS:
        generate_architectury_lane(version)
        print("generated", version["dir"])
    for v in STANDALONE_FABRIC_LANES:
        generate_standalone_fabric_lane(v)
        print("generated trimmy-%s-fabric" % v["mc"])
    for v in STANDALONE_NEOFORGE_LANES:
        generate_standalone_neoforge_lane(v)
        print("generated trimmy-%s-neoforge" % v["mc"])
