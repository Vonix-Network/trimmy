# Compatibility

## Supported environment (Trimmy 1.0.0)

| Component | Supported | Tested |
| --- | --- | --- |
| Minecraft | 1.18.2 (`[1.18.2,1.19)`) | 1.18.2 |
| Server loader | Forge `40.2.x` (dependency range `[40,)`) | Forge `1.18.2-40.2.17` |
| Java runtime | Java 17 | Temurin 17 (CI and local test server) |
| Side | Server only | Dedicated server boot + command tests |
| Client | Not required | `displayTest = "IGNORE_SERVER_VERSION"` |
| Mod id | `trimmy` | — |
| License | MIT | — |

Other Minecraft versions and mod loaders are **not yet built**. See
[ROADMAP.md](ROADMAP.md) for the planned matrix.

## Server-only metadata

- `META-INF/mods.toml`:

```toml
modLoader="javafml"
loaderVersion="[40,)"
license="MIT"
[[mods]]
modId="trimmy"
version="1.0.0"
displayTest="IGNORE_SERVER_VERSION"
```

- Forge/Minecraft dependencies declare `versionRange="[40,)"` and
  `versionRange="[1.18.2,1.19)"`.
- No `fabric.mod.json` or NeoForge metadata is present in the 1.18.2 Forge jar.
- The jar contains no client code, assets, mixins, or networking; only server-side
  classes and the access transformer needed for region-cache eviction.

## Claim mod compatibility (1.18.2)

| Claim mod | Format reader | Tested against | Notes |
| --- | --- | --- | --- |
| Flan | `FlanClaims` | Flan 1.11.x (fixtures based on 1.11.9 1.18.2 source) | Subclaims + `!AdminClaims.json` supported; per-dimension `data/claims/*.json` |
| Open Parties and Claims | `OpenPartiesClaims` | OPAC 1.18.2 NBT layout (0.7+ through 0.34.x schema checked) | `player-claims/*.nbt`; gzip auto-detected; anchors ignored |
| FTB Chunks | `FtbChunksClaims` | FTB Chunks 1.18.x team SNBT (`<world>/ftbchunks/*.snbt`) | Also checks legacy `<world>/data/ftbchunks`; tolerant SNBT parser |
| ClaimChunk (Lupicus) | `ClaimChunkClaims` | `claimchunk.dat` version 100 (1.18–1.21 format) | Global `.dat`; filters by dimension id |

Additional claim mods (Cadmus, etc.) are not protected in 1.0.0. `trimmy status`
shows loaded provider counts; `total=0` on a server with claims indicates the
store path/format is not recognized. Always verify before a real trim.

## World format expectations

- Minecraft 1.18.2 Anvil region files (`region/r.X.Z.mca`, `poi/`, `entities/`,
  external `c.X.Z.mcc` chunks).
- Chunk NBT root compound with `InhabitedTime` as a `LONG` (missing treated as `0`).
- Supported region compression: gzip (1), zlib (2), uncompressed (3). LZ4 (4) is
  unsupported and causes the region to be skipped fail-safe.
- Region sizes/locations must fit the standard 4 KiB sector format; invalid/truncated
  region files are skipped without modification.

## Incompatible or unsupported

- **Other Minecraft versions** (1.19.x, 1.20.x, 1.21.x, 26.x): not built for 1.0.0.
  Do not drop the 1.18.2 jar into a different MC version server.
- **Fabric / NeoForge / Quilt**: not built for 1.18.2 in 1.0.0.
- **Clients**: do not install on clients; server-only.
- **Proxy/Bukkit/Spigot/Paper servers**: no Bukkit plugin exists.
- **Claim plugins outside modded claim mods** (GriefPrevention, Towny, Lands, etc.):
  not supported.
- **Worlds on other storage formats/compressors** (LZ4 region compression, custom
  region storage mods): regions skipped or behavior undefined; verify with a
  dry-run.
- **Forge versions below 40** or Minecraft not 1.18.2: metadata rejects loading.

## Mod interaction notes

- No mixins are used; the only bytecode access beyond public APIs is the Forge
  access transformer for region-cache fields (`ChunkStorage.worker`,
  `IOWorker.storage`, `RegionFileStorage.regionCache`, `SectionStorage.worker`,
  `ServerLevel.entityManager`, `PersistentEntitySectionManager.permanentStorage`,
  `EntityStorage.worker`).
- Trimmy does not register blocks/items/entities/worldgen, does not touch gameplay,
  and does not open sockets or make network requests.
- Trimmy reads claim files as plain files; claim mods do not need to be loaded for
  Trimmy to protect their data. If a claim mod is installed, `save-all flush` before
  scanning/trimming so its files on disk are current.
- Claim mods that upgrade their on-disk format in a future version may not match
  Trimmy 1.0.0’s readers; verify `TRIMMY_CLAIMS` counts and test on a copy before
  trimming a world with a changed claim mod version.

## Version matrix status

| MC | Forge | Fabric | NeoForge | Trimmy status |
| --- | --- | --- | --- | --- |
| 1.18.2 | ✔ 40.2.x | — | — | **Released 1.0.0** (Forge) |
| 1.19.2 | — | — | — | Planned |
| 1.20.1 | — | — | — | Planned |
| 1.21.1 | — | — | — | Planned (priority; Vonix live trim servers) |
| 26.1.2 | — | — | — | Planned (separate toolchain lane) |
