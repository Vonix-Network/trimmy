# Architecture

Trimmy is a multi-lane Minecraft server mod (VSU-style repository: seven Minecraft
version projects covering thirteen mod loader cells, plus a Paper/Spigot plugin project)
with a loader-neutral trim core. This document describes the repository/source
layout, loader glue, execution flow, threading model, region/NBT engine, byte
accounting, and extension points.

## Repository and source layout

```text
trimmy/
├── shared/
│   ├── main/java/network/vonix/trimmy/    canonical loader-neutral core
│   │   ├── TrimmyCore.java                runtime state (config dir + RegionCacheHandler)
│   │   ├── TrimmyConfig.java              config/trimmy.toml (TOML parser)
│   │   ├── TrimmyLog.java                 slf4j/java.util.logging facade
│   │   ├── BackupRunner.java              pre-trim backup hook (fail-closed)
│   │   ├── data/                          Json, Toml, NbtReader, NbtValue
│   │   ├── region/                        RegionFileReader, RegionHeader
│   │   ├── dimension/                     DimensionPolicy, DimensionSelection
│   │   ├── trim/                          TrimJob, shapes, filters, claim readers,
│   │   │                                  TrimSchedule, TrimReport
│   │   └── platform/                      RegionCacheHandler, TrimmyTicker
│   └── test/java/network/vonix/trimmy/    shared 113-test suite
├── scripts/
│   ├── generate-lanes.py                  generates every mod lane from shared/ + templates
│   ├── generate-paper.py                  generates the Paper/Spigot lane from shared/
│   └── templates/                         TrimmyCommand.java.tmpl, WorldTarget.java.tmpl
├── trimmy-1.16.5-fabric-forge/    common/ + fabric/ + forge/
├── trimmy-1.17.1-fabric-forge/    common/ + fabric/ + forge/
├── trimmy-1.18.2-fabric-forge/    common/ + fabric/ + forge/
├── trimmy-1.19.2-fabric-forge/    common/ + fabric/ + forge/
├── trimmy-1.20.1-fabric-forge/    common/ + fabric/ + forge/
├── trimmy-1.21.1-fabric-neoforge/ common/ + fabric/ + neoforge/
├── trimmy-26.1.2-neoforge/        standalone NeoForge/ModDevGradle project
├── trimmy-paper/                  standalone Paper/Spigot plugin (Bukkit API 1.18.2)
└── .github/workflows/             build.yml (14-lane CI) + release.yml (14-asset release)
```

Each generated lane contains the shared core plus version-specific files:

```text
<lane>/common/src/main/java/network/vonix/trimmy/
├── (shared core: TrimmyCore, TrimmyConfig, data/, region/, trim/)
├── command/TrimmyCommand.java     generated per MC version (sendSuccess/Component,
│                                  permission predicate, dimension identifier API)
└── platform/WorldTarget.java      dimension folder resolution + server-thread
                                   cache-eviction delegation

<lane>/<loader>/src/main/java/...
├── network/vonix/trimmy/<loader>/
│   ├── Trimmy<Loader>.java        loader entrypoint (@Mod / ModInitializer)
│   └── <Loader>RegionCacheHandler.java   AT/Mixin/reflection cache eviction
└── (Fabric) network/vonix/trimmy/fabric/mixin/*Accessor.java  Mixin accessors
```

Resources per loader: Fabric `fabric.mod.json` + `trimmy.mixins.json`; Forge
`META-INF/mods.toml` + `META-INF/accesstransformer.cfg` + `pack.mcmeta`; NeoForge
1.21.1 `META-INF/neoforge.mods.toml` + `accesstransformer.cfg`; NeoForge 26.1.2
`META-INF/neoforge.mods.toml`. Mod id is always `trimmy`, license MIT, server-only
metadata (`environment: server` / `displayTest = "IGNORE_SERVER_VERSION"`).

## Shared core packages

| Package/file | Role |
| --- | --- |
| `TrimmyCore` | `MOD_ID`, `VERSION`, config lifecycle, installed `RegionCacheHandler` |
| `TrimmyConfig` | `config/trimmy.toml` load/save/validate using `data.Toml` (legacy `trimmy.json` migrated once) |
| `data/Json` | Dependency-free JSON parser/escaper (Flan claims) |
| `data/Toml` | Dependency-free TOML parser/escaper (Trimmy configuration) |
| `dimension/DimensionPolicy` | Decides whether a dimension may be trimmed; fails closed |
| `dimension/DimensionSelection` | Collects allowed and skipped dimensions with their reasons |
| `data/NbtReader`/`NbtValue` | Original NBT reader: streaming root-long + full tree |
| `region/RegionFileReader`/`RegionHeader` | Original region header/chunk reader/validator |
| `trim/TrimJob` | Region-level trim and dry-run engine (cancel flag, aggregated warnings, region-level shape short-circuit, no-NBT fast path) |
| `trim/TrimShapes` | Chunk-aligned `square`/`circle` selections with region-level bounding helpers |
| `trim/InhabitedTimeFilter`/`TrimOptions`/`TrimResult` | Filter, command token parser, counters (cancelled flag + aggregated warnings) |
| `trim/TrimSchedule` | Pure scheduler state machine (interval, warning lead, player guard, retry) |
| `trim/TrimReport` | Per-dimension JSON report builder/writer |
| `BackupRunner` | Runs `backupCommand` with a timeout and captured output; failure aborts the trim |
| `platform/TrimmyTicker` | One-second daemon ticker that drives the scheduler on the server thread |
| `trim/ClaimIndex` + mod providers (`FlanClaims`, `OpenPartiesClaims`, `FtbChunksClaims`, `ClaimChunkClaims`, `CadmusClaims`, `ForcedChunksClaims`) + `GriefPreventionClaims` + `SnbtParser` | Fail-closed claim and force-load protection |

## Component view

```mermaid
flowchart TD
    Console["Server console / op<br/>/trimmy ..."] --> Cmd["TrimmyCommand<br/>parse + confirmation"]
    Cmd --> Config["TrimmyConfig<br/>config/trimmy.toml"]
    Cmd --> Worker["trimmy-worker<br/>single daemon thread"]
    Worker --> Target["WorldTarget<br/>dimension/world paths"]
    Worker --> Claims["ClaimIndex.load(...)"]
    Claims --> Flan["FlanClaims"]
    Claims --> Opac["OpenPartiesClaims"]
    Claims --> Ftb["FtbChunksClaims"]
    Claims --> Cc["ClaimChunkClaims"]
    Worker --> Job["TrimJob"]
    Job --> Shape["TrimShapes<br/>chunk-aligned square/circle"]
    Job --> Filter["InhabitedTimeFilter"]
    Job --> Reader["RegionFileReader"]
    Job --> Header["RegionHeader<br/>POI/entities"]
    Reader --> Nbt["NbtReader<br/>streaming InhabitedTime"]
    Job --> Result["TrimResult<br/>counters + bytes"]
    Worker --> CmdOut["server.execute(...)<br/>TRIMMY_* output"]
    Worker --> Evict["WorldTarget.reloadChunkStorage()<br/>server-thread cache eviction"]
```

## Threading model

- **Server thread** — command parsing/validation, config reads, capturing
  `WorldTarget` paths, sending messages (`server.execute`), and region-cache
  eviction.
- **Worker thread (`trimmy-worker`)** — a single daemon `ExecutorService` runs
  `status`, dry-runs and confirmed trims. Keeping trims off the server thread
  avoids freezing ticks while scanning/modifying region files.
- **Concurrency guard** — `TrimmyCommand.RUNNING` (`AtomicBoolean`) permits only one
  status/dry-run/trim job at a time. A pending real trim is held in a `volatile`
  field and expires after `confirmTimeoutSeconds`.
- **Message ordering** — worker messages are dispatched onto the server thread via
  `server.execute(...)` so command source output is thread-safe.
- **Cache eviction** — after a real trim, `WorldTarget.reloadChunkStorage()` submits
  a task to the server thread and waits up to 15 seconds (best effort) before the
  final result is reported.

## Command lifecycle

### Dry-run

1. Command validates dimension, shape, coordinates and options on the server thread.
2. Captures `WorldTarget` object(s) for selected dimension(s) (or all dimensions).
3. Worker scans each dimension: loads `ClaimIndex` (fail-closed), runs `TrimJob`
   with `dryRun=true`, prints progress and `TRIMMY_SCAN`; prints
   `TRIMMY_SCAN_TOTAL` when more than one dimension was processed.
4. No writes, no cache eviction, no confirmation.

### Real trim

1. Command validates; `all` rejected; prints warning + filter + claim notice.
2. Stores a `PendingTrim` (world id, shape, coords, parsed options, expiry).
3. `/trimmy confirm` checks pending/expiry/concurrency, resolves the world again,
   submits the worker job with `dryRun=false`.
4. Worker loads claims fail-closed, runs `TrimJob`, evicts region caches, prints
   `Deleted N chunks from <dim> in S seconds.` and `TRIMMY_RESULT`.
5. `RUNNING` is released in `finally`.

### Status / reload / cancel

- `status` runs on the worker, loads claims per loaded dimension, prints
  `TRIMMY_STATUS`, one `TRIMMY_CLAIMS` (or `TRIMMY_CLAIMS_ERROR`) per dimension, and
  human summaries.
- `reload` synchronously reloads `TrimmyConfig` on the command thread.
- `cancel` clears the pending confirmation.

## Region engine

### Header validation

`RegionFileReader` opens the `.mca` file, requires at least 8,192 bytes (two
sectors), reads the first 4 KiB location table and validates every non-zero entry:

- `sectorOffset = location >>> 8`, `sectorCount = location & 0xFF`.
- `sectorOffset >= 2`, `sectorCount >= 1`, and
  `(sectorOffset + sectorCount) * 4096 <= fileLength`.
- The sector’s 4-byte length field must be `>= 1`.
- For non-external chunks (`compression & 0x80 == 0`), `length + 4 <= sectorCount *
  4096`.

Any violation throws `IOException`; `TrimJob` counts the region in
`skipped_regions` and leaves it untouched.

### Scanning a region

For each of 32×32 positions in the region:

```text
chunkX = regionX * 32 + offsetX
chunkZ = regionZ * 32 + offsetZ
candidate = shape.contains(chunkCentre) XOR inside
if not candidate: continue
hasChunk = header has non-zero location
if claims.isClaimed(chunkX, chunkZ):
    if hasChunk: existingChunks++, skippedClaimed++
    continue                       # claimed positions block whole-region deletion
if not hasChunk:
    eligiblePositions++
    continue
existingChunks++
inhabited = RegionFileReader.readInhabitedTime(chunkX, chunkZ)
if not filter.matches(inhabited):
    keptInhabited++
    continue
eligiblePositions++
eligibleSlots.add(slot)
chunkAllocatedBytes += sectorCount * 4096
if external (.mcc): record external file + bytes
if poi/entities headers have chunk: add their sector bytes
```

If any chunk read/NBT/decompression error occurs during the scan, the region is
counted in `skipped_regions` and **no writes** are performed for that region (scan
completes before apply; kept/skipped counters are committed only after a clean
scan).

### Whole-region vs partial decisions

- `wholeRegion = eligiblePositions == 1024`.
  - All 1,024 positions must be candidates, unclaimed, and either empty or
    qualifying. Empty unclaimed slots count toward eligibility; claimed positions
    never do.
  - Whole region: `estimated_bytes` and `reclaimable_bytes` add the region file size
    + matching POI file size + matching entities file size + external `.mcc` bytes.
    `chunks_deleted` adds existing chunks in the region. Real trim deletes external
    `.mcc` files and then the region/POI/entities files.
- Partial with `eligibleSlots` non-empty:
  - `estimated_bytes += chunkAllocatedBytes + externalBytes + poiEntityBytes`.
  - `reclaimable_bytes += externalBytes` only.
  - `chunks_deleted += eligibleSlots.size()`.
  - Real trim opens region/POI/entities files `rw`, zeroes the 4-byte header
    location entry for each deleted slot in all three files, and deletes external
    `.mcc` files. Header zeroing does not truncate/compact the `.mca` file.

### Chunk payload reading

- Location entry points to a sector with `[int length][byte compression][payload
  length-1 bytes]`.
- Compression low 7 bits: `1` gzip, `2` zlib, `3` uncompressed, `4` LZ4
  (unsupported → region skipped fail-safe), other → error.
- High bit `0x80` marks an external chunk stored in `c.<chunkX>.<chunkZ>.mcc` next
  to the region file; the header sector only carries the compression byte and
  Trimmy reads/decompresses the `.mcc` payload.
- NBT parsing uses `NbtReader.readRootLongBytes(...)`: streams through the root
  compound and extracts the top-level `InhabitedTime` `LONG` without building the
  whole chunk tree. Missing `InhabitedTime` → `0`.

## NBT reader

`NbtReader` is an original implementation of the 13 NBT tag types (End, Byte,
Short, Int, Long, Float, Double, ByteArray, String, List, Compound, IntArray,
LongArray):

- `read(InputStream, gzip)` builds an `NbtValue` tree used by claim readers.
- `readRootLong(InputStream, gzip, name)` streams/skips nested payloads to extract
  one top-level long efficiently for chunks.
- Bounds: max depth 512, collection length max 16,000,000, string length max
  1,048,576; gzip auto-detection helper `looksGzip(byte[])`.
- Malformed/truncated/unknown tags throw `IOException` (fail-closed/skip region).

## Claim loading

`ClaimIndex.load(worldDirectory, dimensionDirectory, dimensionId)` runs before the
trim engine and loads all mod providers plus force-loaded chunks (`flan`, `opac`,
`ftbchunks`, `claimchunk`, `cadmus`, `forceload`). Each provider returns a
`BitSet`-per-region map (`regionKey = (regionX << 32) | regionZ`) for O(1) chunk
lookup; `ClaimIndex` ORs the providers. Provider failures abort the whole
trim/dry-run with a message naming the provider. The Paper plugin adds
GriefPrevention and `claims.json` providers through `ClaimIndex.combine(...)`. See
[CLAIM-PROTECTION.md](CLAIM-PROTECTION.md).

## Region cache eviction (per lane)

Minecraft caches `RegionFile` instances with in-memory headers. After a real trim,
a later server save in a partially trimmed region could rewrite the old header and
restore zeroed entries. `WorldTarget.reloadChunkStorage()` schedules
`TrimmyCore.getRegionCacheHandler().evict(level)` on the server thread (waiting up to
15 seconds) after each real trim. The handler closes/clears caches for:

- `ServerLevel.getChunkSource().chunkMap.worker.storage.regionCache`
  (`ChunkStorage.worker`, `IOWorker.storage`, `RegionFileStorage.regionCache`)
- `world.getPoiManager()` (`SectionStorage.worker.storage.regionCache` on
  1.18–1.20; `SectionStorage.simpleRegionStorage.worker.storage.regionCache` on
  1.21.1)
- `world.entityManager.permanentStorage` (`EntityStorage.worker.storage.regionCache`
  on 1.18–1.20; `EntityStorage.simpleRegionStorage.worker.storage.regionCache` on
  1.21.1)

Per-lane implementation:

| Lanes | Mechanism |
| --- | --- |
| 1.18.2/1.19.2/1.20.1 Forge | `META-INF/accesstransformer.cfg` opening the SRG fields (`f_63495_`, `f_63518_`, `f_63699_`, `f_63773_`, `f_143244_`, `f_157493_`, `f_156539_`) |
| 1.21.1 NeoForge | `accesstransformer.cfg` opening official-named fields (`worker`, `storage`, `regionCache`, `simpleRegionStorage`, `entityManager`, `permanentStorage`) |
| 1.18.2–1.21.1 Fabric | `@Mixin` `@Accessor` interfaces in `network.vonix.trimmy.fabric.mixin` + `trimmy.mixins.json` (intermediary-safe) |
| 26.1.2 NeoForge | Best-effort reflection over the same cache chain; safely no-ops if internals changed |
| Paper/Spigot plugin | No NMS/cache eviction; documentation requires `save-off` + immediate restart after a real trim |

`RegionFile.close()` pads/forces the file but does not write the header, so closing
the cached handles is safe. Eviction is best-effort; failures are swallowed so a
trim result is never lost.

## Extension points

### Add a claim provider

Implement `ChunkClaims` (see [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md#adding-a-claim-provider))
and wire it into `ClaimIndex.load(...)`. Keep it read-only, parse from disk, fail
closed, expose `providerName()` and `claimCount()`, add unit tests + fixtures and
update `TRIMMY_CLAIMS` documentation.

### Port to another loader / Minecraft version

Lanes are generated from `shared/` by `scripts/generate-lanes.py` and
`scripts/generate-paper.py` (see [DEVELOPMENT.md](DEVELOPMENT.md)). The shared
packages use only Java 17 standard library, except `platform/RegionCacheHandler`
which references `ServerLevel`; the generator writes `TrimmyCommand`/`WorldTarget`
per MC version for API differences (Component/sendSuccess, permission API,
`dimension().location()` vs `dimension().identifier()`). The Paper lane copies only
the pure core packages (`data/`, `region/`, `trim/`, `TrimmyConfig`) and adds a
Bukkit command executor/runtime in `network.vonix.trimmy.paper` (`TrimmyPlugin`,
`PaperTrimmy`, `PaperClaimsFile`).

A new lane needs:

1. A version entry in `scripts/generate-lanes.py` (MC, Java, Loom/Gradle,
   loader versions, metadata ranges, fabric command callback version).
2. Loader entrypoint + command registration (Brigadier tree is shared; API imports
   differ per loader).
3. `RegionCacheHandler` implementation: AT for Forge/NeoForge, Mixin accessors for
   Fabric, or best-effort reflection for very new NeoForge.
4. Loader metadata (`mods.toml`/`neoforge.mods.toml`/`fabric.mod.json`) with mod id
   `trimmy`, version, MIT license, server-only markers.
5. Re-verify claim store formats and region/NBT expectations for the target MC
   version; add version-specific tests and fixtures.
6. CI matrix cell + artifact upload + live dedicated-server smoke test.

See [ROADMAP.md](ROADMAP.md) and [DEVELOPMENT.md](DEVELOPMENT.md) for the lane
matrix and checklist.
