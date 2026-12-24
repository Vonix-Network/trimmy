# Architecture

Trimmy is a single-module Forge 1.18.2 mod with a loader-neutral trim core. This
document describes the source layout, execution flow, threading model, region/NBT
engine, byte accounting, and extension points.

## Source layout

```text
src/main/java/network/vonix/trimmy/
├── TrimmyMod.java                 Forge @Mod entrypoint, config load, command registration
├── TrimmyConfig.java              JSON config (config/trimmy.json) with validation/reload
├── command/
│   └── TrimmyCommand.java         Brigadier /trimmy tree, parsing, confirmation, worker orchestration
├── platform/
│   └── WorldTarget.java           Dimension paths + server-thread region cache eviction (Forge/MC glue)
├── data/
│   ├── NbtValue.java              Immutable NBT tree view
│   └── NbtReader.java             Original NBT reader (streaming root-long + full tree)
├── region/
│   ├── RegionFileReader.java      Original region file reader/validator + InhabitedTime extraction
│   └── RegionHeader.java          Location header reader for POI/entity files
└── trim/
    ├── TrimJob.java               Region-level trim & dry-run engine
    ├── TrimShape.java             Selection shape interface
    ├── TrimShapes.java            Chunk-aligned square/circle shapes
    ├── InhabitedTimeFilter.java   Inclusive min..max inhabited tick filter
    ├── TrimOptions.java           Token parser for side/filter/dry-run
    ├── TrimResult.java            Counters/byte totals/elapsed
    ├── ChunkClaims.java           Claim provider interface
    ├── ClaimIndex.java            Composite claim loader/index (Flan+OPAC+FTB+ClaimChunk)
    ├── FlanClaims.java            Flan JSON claim reader
    ├── OpenPartiesClaims.java     OPAC NBT claim reader
    ├── FtbChunksClaims.java       FTB Chunks SNBT claim reader
    ├── ClaimChunkClaims.java      ClaimChunk binary .dat claim reader
    └── SnbtParser.java            Tolerant SNBT parser for FTB Chunks
```

Resources:

```text
src/main/resources/
├── META-INF/mods.toml             Forge metadata: modId trimmy, MIT, displayTest IGNORE_SERVER_VERSION
├── META-INF/accesstransformer.cfg Access transformers for region cache fields
└── pack.mcmeta                    Pack metadata (pack_format 8)
```

Tests:

```text
src/test/java/network/vonix/trimmy/trim/
├── TestWorlds.java                Synthetic region writer (normal + external .mcc chunks)
├── TrimJobTest.java               Engine/dry-run/POI/external/boundary/fail-safe tests
├── TrimOptionsTest.java           Command option parsing tests
├── FlanClaimsTest.java            Flan fixtures
├── OpenPartiesClaimsTest.java     OPAC NBT fixtures (incl. gzip)
├── FtbChunksClaimsTest.java       FTB SNBT fixtures
├── ClaimChunkClaimsTest.java      ClaimChunk binary fixtures
├── SnbtParserTest.java            SNBT parser tests
└── NbtReaderTest.java             NBT reader streaming/tree/failure tests
```

## Component view

```mermaid
flowchart TD
    Console["Server console / op<br/>/trimmy ..."] --> Cmd["TrimmyCommand<br/>parse + confirmation"]
    Cmd --> Config["TrimmyConfig<br/>config/trimmy.json"]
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
trim engine and loads all four providers. Each provider returns a `BitSet`-per-
region map (`regionKey = (regionX << 32) | regionZ`) for O(1) chunk lookup;
`ClaimIndex` ORs the providers. Provider failures abort the whole trim/dry-run with
a message naming the provider. See [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md).

## Region cache eviction (Forge)

Minecraft caches `RegionFile` instances with in-memory headers. After a real trim,
a later server save in a partially trimmed region could rewrite the old header and
restore zeroed entries. `WorldTarget.evictChunkStorageCaches` runs on the server
thread and closes/clears caches for:

- `ServerLevel.getChunkSource().chunkMap.worker.storage.regionCache`
  (`ChunkStorage.worker`, `IOWorker.storage`, `RegionFileStorage.regionCache`)
- `world.getPoiManager()` (`SectionStorage.worker.storage.regionCache`)
- `world.entityManager.permanentStorage` (`EntityStorage.worker.storage.regionCache`)

Access is opened through `META-INF/accesstransformer.cfg`:

```text
public net.minecraft.world.level.chunk.storage.ChunkStorage f_63495_ # worker
public net.minecraft.world.level.chunk.storage.IOWorker f_63518_ # storage
public net.minecraft.world.level.chunk.storage.RegionFileStorage f_63699_ # regionCache
public net.minecraft.world.level.chunk.storage.SectionStorage f_63773_ # worker
public net.minecraft.server.level.ServerLevel f_143244_ # entityManager
public net.minecraft.world.level.entity.PersistentEntitySectionManager f_157493_ # permanentStorage
public net.minecraft.world.level.chunk.storage.EntityStorage f_156539_ # worker
```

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

The packages `trim/`, `data/`, `region/` and `TrimmyConfig` are loader-neutral Java
17. A new lane needs:

1. Loader entrypoint + command registration (Brigadier tree is identical; API
   imports differ).
2. `WorldTarget` equivalent: dimension storage paths (`DimensionType.getStorageFolder`
   or loader API), config directory, server-thread region-cache eviction
   (reflect/AT/Mixin depending on loader/version).
3. Loader metadata (`mods.toml`/`neoforge.mods.toml`/`fabric.mod.json`) with mod id
   `trimmy`, version, MIT license, server-only markers (`displayTest` /
   `environment: server`).
4. Re-verify claim store paths/schemas for the target MC version and add version-
   specific tests; add new claim providers such as Cadmus for 1.19.4+.
5. CI build + test job for the lane, artifact upload, and live server smoke test.

See [ROADMAP.md](ROADMAP.md) and [DEVELOPMENT.md](DEVELOPMENT.md) for the planned
matrix and checklist.
