# Compatibility

## Supported matrix (Trimmy 1.6.0)

| Minecraft | Forge | NeoForge | Fabric | Java | CI lane directory |
| --- | --- | --- | --- | --- | --- |
| 1.16.5 | ✅ 36.2.x | — | ✅ loader 0.15.11 / API 0.42.0+1.16 | 11+ | `trimmy-1.16.5-fabric-forge` |
| 1.17.1 | ✅ 37.1.x | — | ✅ loader 0.19.2 / API 0.46.1+1.17 | 17 | `trimmy-1.17.1-fabric-forge` |
| 1.18.2 | ✅ 40.3.x | — | ✅ loader 0.19.2 / API 0.77.0+1.18.2 | 17 | `trimmy-1.18.2-fabric-forge` |
| 1.19.2 | ✅ 43.5.x | — | ✅ loader 0.19.2 / API 0.77.0+1.19.2 | 17 | `trimmy-1.19.2-fabric-forge` |
| 1.20.1 | ✅ 47.4.x | — | ✅ loader 0.19.2 / API 0.92.9+1.20.1 | 17 | `trimmy-1.20.1-fabric-forge` |
| 1.21.1 | — | ✅ 21.1.215 | ✅ loader 0.16.0 / API 0.116.10+1.21.1 | 21 | `trimmy-1.21.1-fabric-neoforge` |
| 1.21.11 | — | ✅ 21.11.45 (ModDevGradle 2.0.140) | ✅ loader 0.20.1 / API 0.141.7+1.21.11 | 21 | `trimmy-1.21.11-fabric`, `trimmy-1.21.11-neoforge` |
| 26.1.2 | — | ✅ 26.1.2.93 (ModDevGradle 2.0.140) | ✅ loader 0.20.1 / API 0.155.5+26.1.2 | 25 | `trimmy-26.1.2-fabric`, `trimmy-26.1.2-neoforge` |
| 26.2 | — | ✅ 26.2.0.95 (ModDevGradle 2.0.152) | ✅ loader 0.20.1 / API 0.161.2+26.2 | 25 | `trimmy-26.2-fabric`, `trimmy-26.2-neoforge` |
| 26.3 | — | ✅ 26.3.0.119 (ModDevGradle 2.0.152) | ✅ loader 0.20.1 / API 0.170.0+26.3 | 25 | `trimmy-26.3-fabric`, `trimmy-26.3-neoforge` |
| 26.4.1 | — | ✅ 26.4.1.9-beta (ModDevGradle 2.0.152) | ✅ loader 0.20.1 / API 0.170.1+26.4.1 | 25 | `trimmy-26.4.1-fabric`, `trimmy-26.4.1-neoforge` |
| 1.18.2–1.21.x | Paper/Spigot plugin (`trimmy-paper-1.6.0.jar`, Bukkit API 1.18.2 compiled, Java 17) | — | — | 17 | `trimmy-paper` |

All lanes are **server-side only**; clients do not need Trimmy. Fabric lanes
require Fabric API on the server; Forge/NeoForge lanes require only the loader.
Quilt servers can use the matching Fabric jar with Quilted Fabric API.

Tested/live status:

- **1.18.2 Forge** — built by CI and smoke-tested on a live dedicated Forge
  1.18.2-40.2.17 server (dry-run == trim, claims preserved, restart persistence).
- **All other lanes** — CI-built and unit-tested (113 shared tests per lane); the
  1.21.11 and 26.x lanes are newly ported in 1.6.0 and have not been live-server
  smoke-tested yet. Treat live behavior as requiring a dry-run verification on the
  target server before a real trim. The Paper/Spigot plugin is compiled and
  unit-tested only; run a dry-run before any real trim on Paper.
- **26.x specifics** — Minecraft 26.x ships unobfuscated; the Fabric lanes build
  against `com.mojang:minecraft` with no mappings (Loom `net.fabricmc.fabric-loom`,
  Java 25) and the NeoForge lanes use ModDevGradle. The 26.x `CommandSourceStack`
  permission API (`source.permissions()`, `PermissionLevel.byId(4)`) replaces
  `hasPermission(4)` in the command code, generated per lane.

## Metadata per lane

- **Forge** (`META-INF/mods.toml`): `modLoader="javafml"`, `license="MIT"`,
  `modId="trimmy"`, `displayTest="IGNORE_SERVER_VERSION"`, loader ranges
  `[36,)`, `[37,)`, `[40,)`, `[43,)`, `[47,)`; Minecraft ranges `[1.16.5,1.17)`,
  `[1.17.1,1.18)`, `[1.18.2,1.19)`, `[1.19.2,1.20)`, `[1.20.1,1.21)`.
- **NeoForge 1.21.1** (`META-INF/neoforge.mods.toml`): `loaderVersion="[4,)"`,
  `displayTest="IGNORE_SERVER_VERSION"`, neoforge `[21.1,)`, minecraft
  `[1.21.1,1.21.2)`.
- **NeoForge 26.1.2 / 26.2 / 26.3 / 26.4.1** (`META-INF/neoforge.mods.toml`):
  `loaderVersion="[11,)"`, `displayTest="IGNORE_SERVER_VERSION"`, neoforge
  `[<exact version>,)` (26.1.2.93 / 26.2.0.95 / 26.3.0.119 / 26.4.1.9-beta),
  minecraft `[<mc>]`.
- **NeoForge 1.21.11** (`META-INF/neoforge.mods.toml`): `loaderVersion="[11,)"`,
  neoforge `[21.11.45,)`, minecraft `[1.21.11]`.
- **Fabric** (`fabric.mod.json`): `"id": "trimmy"`, `"license": "MIT"`,
  `"environment": "server"`, `depends` on fabricloader, minecraft (`~<mc>`),
  java (`>=11`/`>=17`/`>=21`/`>=25`), `fabric-api`. 1.16.5/1.17.1 lanes omit Mixin
  configs (no-op cache eviction); 1.21.11 and 26.x lanes use no mixins at all
  (reflection eviction).
- Jar naming: `trimmy-<mc>-<loader>-<version>.jar`; mod id stays `trimmy` on every
  lane and config path stays `config/trimmy.toml`.

## Claim mod compatibility

| Claim mod | Format reader | Tested against | Notes |
| --- | --- | --- | --- |
| Flan | `FlanClaims` | Flan 1.11.x (fixtures based on 1.11.9 1.18.2 source) | Subclaims + `!AdminClaims.json`; per-dimension `data/claims/*.json` |
| Open Parties and Claims | `OpenPartiesClaims` | OPAC 1.18.2 NBT layout (0.7+ through 0.34.x schema checked) | `player-claims/*.nbt`; gzip auto-detected; anchors ignored |
| FTB Chunks | `FtbChunksClaims` | FTB Chunks 1.18.x team SNBT (`<world>/ftbchunks/*.snbt`) | Also checks legacy `<world>/data/ftbchunks`; tolerant SNBT parser |
| ClaimChunk (Lupicus) | `ClaimChunkClaims` | `claimchunk.dat` version 100 (1.18–1.21 format) | Global `.dat`; filters by dimension id |
| Cadmus | `CadmusClaims` | Cadmus 1.x and 2.x layouts (fixtures derived from public Cadmus source schemas) | Protects all listed chunks |
| Force-loaded chunks | `ForcedChunksClaims` | Vanilla/Forge 1.18.2 `data/chunks.dat` live-verified layout | Both wrapped `data.Forced` and direct `Forced` |
| GriefPrevention | `GriefPreventionClaims` | legacy/v16 flat-file `ClaimData/*.yml` | Paper plugin |
| Generic claims file | `PaperClaimsFile` | Trimmy `claims.json` | Paper plugin |

The same readers are compiled into every lane. Claim mods may change their on-disk
formats between Minecraft versions; always run `trimmy status` on the target server
and confirm non-zero `TRIMMY_CLAIMS` counts before a real trim. Other Bukkit claim
plugins (Towny, Residence, Lands, RedProtect, WorldGuard) are not supported yet; see
[ROADMAP.md](ROADMAP.md).

## World format expectations

- Anvil region files (`region/r.X.Z.mca`, `poi/`, `entities/`, external
  `c.X.Z.mcc` chunks) for the target Minecraft version.
- Chunk NBT root compound: `InhabitedTime` as a top-level `LONG` (1.18+) or inside
  the root `Level` compound (1.16.5/1.17.1); missing treated as `0`.
- Supported region compression: gzip (1), zlib (2), uncompressed (3). LZ4 (4) is
  unsupported and causes the region to be skipped fail-safe.
- Region sizes/locations must fit the standard 4 KiB sector format; invalid/truncated
  region files are skipped without modification.

## Mod interaction notes

- **Fabric** uses Mixin accessor mixins for region-cache eviction; no gameplay
  mixins.
- **Forge 1.18/1.19/1.20** uses access transformers for SRG region-cache fields
  (`ChunkStorage.f_63495_ worker`, `IOWorker.f_63518_ storage`,
  `RegionFileStorage.f_63699_ regionCache`, `SectionStorage.f_63773_ worker`,
  `ServerLevel.f_143244_ entityManager`,
  `PersistentEntitySectionManager.f_157493_ permanentStorage`,
  `EntityStorage.f_156539_ worker`).
- **NeoForge 1.21.1** uses access transformers for official-named fields
  (`ChunkStorage.worker`, `IOWorker.storage`, `RegionFileStorage.regionCache`,
  `SectionStorage.simpleRegionStorage`, `SimpleRegionStorage.worker`,
  `ServerLevel.entityManager`, `PersistentEntitySectionManager.permanentStorage`,
  `EntityStorage.simpleRegionStorage`).
- **NeoForge 26.x and all 1.21.11+ lanes** use best-effort reflection for
  region-cache eviction; if the internal layout changed, eviction safely no-ops
  (trim results unaffected — restart the server to guarantee a clean cache).
- Trimmy does not register blocks/items/entities/worldgen, does not open sockets or
  make network requests, and contains no client assets.
- Claim mods do not need to be loaded for Trimmy to protect their data. Run
  `save-all flush` before scanning/trimming so claim files on disk are current.

## Incompatible or unsupported

- Minecraft versions outside the matrix above (do not drop a lane jar into another
  MC version).
- Clients (server-only), Bukkit/Spigot/Paper plugins, custom region storage mods,
  LZ4 region compression, claim plugins other than the four supported mods.
- Loader versions below the metadata minimums or Java versions below the lane
  requirement.
