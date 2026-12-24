# Claim Protection

Trimmy never deletes a chunk that is claimed in any supported claim mod. Claim
protection is evaluated **before** the inhabited-time filter and before any
whole-region decision. Claim data is read directly from the world save folder —
Trimmy has no compile-time dependency on any claim mod and does not require the
claim mod to be installed or loaded.

## Guarantee and failure model

- **Fail-closed:** if a claim file exists but cannot be parsed, the dry-run/trim
  aborts before any chunk is modified:
  `Could not read claim data: <Provider>: <detail>. Aborting trim; nothing was
  deleted.`
- Missing claim files/directories mean “no claims from that provider” (the mod is
  simply not in use for that dimension).
- Claimed positions are never deleted regardless of `InhabitedTime`.
- A claimed position **blocks whole-region deletion**, even if the position has no
  chunk entry and even if every other position in the region qualifies.
- Claim loading happens per dimension before the trim engine starts. The claim
  provider counts are printed in
  `TRIMMY_CLAIMS world=<dimension> ...` before the scan/result line.

> Run `save-all flush` before `trimmy status`/dry-run/trim so the claim mod has
> written its latest claim files to disk. Claim mods may buffer writes until a
> world save.

## Supported providers (all lanes)

Order in `TRIMMY_CLAIMS`: `flan`, `opac`, `ftbchunks`, `claimchunk`, `cadmus`,
`forceload` (mod lanes); the Paper plugin additionally appends `griefprevention`,
`claimsfile`.

| Provider id | Mod / source | Version context | Storage path |
| --- | --- | --- | --- |
| `flan` | [Flan](https://github.com/Flemmli97/Flan) | 1.11.x (tested 1.11.9) | `<dimension folder>/data/claims/*.json` |
| `opac` | [Open Parties and Claims](https://github.com/thexaero/open-parties-and-claims) | 1.18.2 NBT layout (same schema through 0.34.x) | `<world>/data/openpartiesandclaims/player-claims/*.nbt` |
| `ftbchunks` | [FTB Chunks](https://github.com/FTBTeam/FTB-Chunks) | 1.18.x team SNBT | `<world>/ftbchunks/*.snbt` (also checks `<world>/data/ftbchunks` if present) |
| `claimchunk` | [ClaimChunk](https://github.com/Lupicus/ClaimChunk) | `claimchunk.dat` version 100 | `<world>/data/claimchunk.dat` |
| `cadmus` | [Cadmus](https://github.com/terrarium-earth/Cadmus) | 1.19.4+ (1.x `p:`/`t:`/`a:` and 2.x provider layouts) | `<dimension folder>/data/cadmus_claims.dat` |
| `forceload` | Vanilla `/forceload`, Forge/NeoForge chunk manager | 1.18+ | `<dimension folder>/data/chunks.dat` |
| `griefprevention` | [GriefPrevention](https://github.com/GriefPrevention/GriefPrevention) flat-file data store (Paper plugin) | legacy/v16 YAML | `plugins/GriefPreventionData/ClaimData/*.yml` |
| `claimsfile` | Trimmy generic JSON (Paper plugin) | optional | `plugins/Trimmy/claims.json` |

Dimension folders: overworld `world/`, nether `world/DIM-1/`, end `world/DIM1/`,
custom dimensions `world/dimensions/<namespace>/<path>/`.

Provider counts in `TRIMMY_CLAIMS` are **loaded record/position counts** for the
requested dimension, not necessarily unique chunks:

- Flan: claim objects counted including nested subclaims.
- OPAC: `positions` entries counted in the requested dimension.
- FTB Chunks: chunk list entries counted in the requested dimension.
- ClaimChunk: position entries counted in the requested dimension.
- Cadmus: chunk positions in `cadmus_claims.dat` for the requested dimension.
- Force-loaded chunks: entries in `data/chunks.dat` `Forced` array.
- GriefPrevention: matching-world claim YAML files.
- `claimsfile`: matching-world entries in `plugins/Trimmy/claims.json`.

`skipped_claimed` during a scan counts **existing candidate chunks** whose position
is claimed by at least one provider; duplicate claims across providers still count
once as one skipped chunk.

---

## Flan 1.11.x

### Path and scope

Flan stores claims per dimension at

```text
<dimension folder>/data/claims/
```

Examples:

```text
world/data/claims/*.json            (minecraft:overworld)
world/DIM-1/data/claims/*.json      (minecraft:the_nether)
world/DIM1/data/claims/*.json       (minecraft:the_end)
```

All `*.json` files under that directory are parsed recursively, including player
claim files and `!AdminClaims.json`.

### Format

Each file is a JSON array of claim objects:

```json
[
  {
    "ID": "11111111-1111-1111-1111-111111111111",
    "Name": "home",
    "PosxXzZY": [0, 15, 0, 15, 60],
    "SubClaims": [
      { "ID": "aaaa...", "PosxXzZY": [32, 47, 32, 47, 60] }
    ]
  }
]
```

- `PosxXzZY` is `[minX, maxX, minZ, maxZ, minY]` in block coordinates (inclusive).
- Chunk range is `floor(minX/16)..floor(maxX/16)` × `floor(minZ/16)..floor(maxZ/16)`.
  Negative coordinates use arithmetic shift (`>> 4`), matching Flan’s own chunk
  mapping.
- `SubClaims` are parsed recursively and their chunks are protected too.
- `AdminClaim: true` entries and `!AdminClaims.json` are handled identically to
  player claims.

### Fail-closed conditions

Malformed JSON, a non-array root, a claim without a valid `PosxXzZY` array of at
least 4 numbers, or unreasonably large claim boxes (> 10,000,000 chunks) throw an
`IOException` wrapped as `Flan: invalid Flan claim data in <file>: ...`, aborting
the trim before deletion.

---

## Open Parties and Claims (OPAC / Xaero)

### Path and scope

```text
<world>/data/openpartiesandclaims/player-claims/*.nbt
```

The directory is world-wide; each file can contain claims for multiple dimensions,
and Trimmy selects only the requested dimension id (e.g. `minecraft:overworld`).

### Format

Root compound:

```text
dimensions: {
  "minecraft:overworld": {
    claims: [
      {
        state: { ... }              // owner/config state, ignored by Trimmy
        positions: [ {x: 0, z: 0}, {x: 2, z: 2}, ... ]  // chunk coordinates
      }
    ]
    anchors: [ ... ]                // claiming anchors, not claims — ignored
  }
}
```

- `positions` items are `{x,z}` **chunk** coordinates (integers).
- Gzip-compressed NBT files are auto-detected by their magic bytes and supported.
- Files with no entry for the requested dimension or no `positions` list contribute
  zero claims.
- `anchors` are not treated as claimed chunks; only `claims`/`positions` protect
  chunks.

### Fail-closed conditions

Invalid NBT, a non-compound root, non-list `claims`/`positions`, non-compound
entries, or a position missing `x`/`z` wraps as
`Open Parties and Claims: invalid Open Parties and Claims data in <file>: ...` and
aborts the trim before deletion.

> Why `anchors` are ignored: OPAC anchor-based claiming still records claimed chunk
> positions in `claims` once claimed; anchors themselves are claim anchors, not
> claimed chunks.

---

## FTB Chunks 1.18.x

### Path and scope

FTB Chunks stores one SNBT file per team:

```text
<world>/ftbchunks/<team-uuid>.snbt
```

Trimmy scans `*.snbt` in `<world>/ftbchunks` and, if it exists, the legacy
`<world>/data/ftbchunks` directory.

### Format

```snbt
{
    chunks: {
        "minecraft:overworld": [
            {x: 0, z: 0, time: 123456789L}
            {x: -3, z: 7, time: 1L, force_loaded: 2L}
        ]
        "minecraft:the_nether": [
            {x: 5, z: -5, time: 9L}
        ]
    }
    max_claim_chunks: 500
    last_login_time: 42L
}
```

- Trimmy reads the root `chunks` compound, selects the requested dimension id, and
  protects every entry with integer `x` and `z` chunk coordinates.
- `time`, `force_loaded`, `expiry_time`, `member_data`, limits and other fields are
  ignored.
- The SNBT parser supports quoted/unquoted keys, quoted strings with escapes,
  numbers with `L/f/d/s/b` suffixes, typed arrays (`[I; ...]`, `[L; ...]`,
  `[B; ...]`), optional commas between entries, and `//` line comments.

### Fail-closed conditions

Missing/unterminated SNBT, unexpected trailing content, invalid `x`/`z` values,
non-list dimension values, or non-compound chunk entries wrap as
`FTB Chunks: invalid FTB Chunks data in <file>: ...` and abort the trim before
deletion.

---

## ClaimChunk (Lupicus)

### Path and scope

```text
<world>/data/claimchunk.dat
```

Single binary file for all dimensions.

### Binary format (`VERSION = 100`)

Big-endian `DataOutput` stream:

1. `int version` — must equal `100`.
2. `int playerCount`, then per player two `long`s (UUID most/least significant bits).
3. `int dimensionCount`, then per dimension:
   - `int charLen`, followed by `charLen` UTF-16BE chars (`readChar`) forming the
     dimension id, e.g. `minecraft:overworld`.
4. `int positionCount`, then per position five `int`s:
   `playerIndex, dimensionIndex, blockX, blockY, blockZ`.
5. Trimmy filters entries whose dimension index maps to the requested dimension id
   and protects chunk
   `(floorDiv(blockX, 16), floorDiv(blockZ, 16))`. `blockY` is ignored.

### Fail-closed conditions

Missing file means no claims. Unsupported version, truncated file, invalid table
size, out-of-range player/dimension index, or invalid dimension name length wrap as
`ClaimChunk: unsupported ClaimChunk data version ...` / `truncated ClaimChunk data`
/ `invalid ClaimChunk data ...` and abort the trim before deletion.

---

## Cadmus (1.19.4+)

### Path and format

```text
<dimension folder>/data/cadmus_claims.dat   (gzip NBT SavedData)
```

Supported layouts, all protected regardless of claim type:

- **Cadmus 1.x** (`1.19.4`/`1.20.1`): root keys prefixed `p:`, `t:`, `a:` mapping to
  `LONG_ARRAY` values of `BlockPos.asLong(chunkX, type, chunkZ)`, or legacy compounds
  keyed by `ChunkPos.toLong` decimal strings.
- **Cadmus 2.x** (`1.21+`): root keys are provider ids whose compounds map team UUIDs
  to `LONG_ARRAY`s of `BlockPos.asLong(chunkX, loaded, chunkZ)`.

`BlockPos.asLong` is unpacked as x (26-bit signed), z (26-bit signed), y/type/flags
ignored. Malformed/unsupported entries throw and abort the trim.

---

## Force-loaded chunks (`forceload`)

```text
<dimension folder>/data/chunks.dat   (gzip NBT; root `data` compound with `Forced` long array)
```

Each long is `ChunkPos.asLong(x, z)` (`x` high 32 bits, `z` low 32 bits). Both the
vanilla/Forge wrapped `data.Forced` layout and a direct root `Forced` array are
accepted. Force-loaded chunks are never deleted, even if they have no claim mod
protection.

---

## GriefPrevention (Paper/Spigot plugin)

```text
plugins/GriefPreventionData/ClaimData/*.yml
```

Each YAML file contains `Lesser Boundary Corner` and `Greater Boundary Corner`
values formatted `world;x;y;z` (optionally quoted). Trimmy protects every chunk
overlapping the rectangular block box for the requested Bukkit world. Missing
directory means no GriefPrevention claims; malformed files abort fail-closed.
SQLite/H2/MySQL GriefPrevention storage is not read directly.

---

## Generic `claims.json` (Paper/Spigot plugin)

Optional file `plugins/Trimmy/claims.json`:

```json
[
  {"world": "world", "minX": 0, "maxX": 15, "minZ": 0, "maxZ": 15},
  {"world": "world", "minChunkX": 100, "maxChunkX": 110, "minChunkZ": -20, "maxChunkZ": -10}
]
```

Block bounds are inclusive; chunks use `floorDiv(block, 16)` semantics. Malformed
JSON or non-numeric bounds abort fail-closed.

---

## Combining providers

`ClaimIndex.load(worldDirectory, dimensionDirectory, dimensionId)` loads the mod
providers in order:

1. Flan
2. Open Parties and Claims
3. FTB Chunks
4. ClaimChunk
5. Cadmus
6. Force-loaded chunks (`forceload`)

The Paper plugin starts from this index plus GriefPrevention and `claimsfile`.

Any provider throwing an `IOException` aborts the load; the command message names
the provider (wrapped as `<Provider>: <detail>`). All loaded providers are queried
for every candidate chunk; a chunk is claimed if **any** provider reports it
claimed. `TRIMMY_CLAIMS` reports each provider’s count plus `total`.

Providers are read-only. Trimmy never writes, migrates, or deletes claim files.

## Adding a claim provider

Add a class implementing `network.vonix.trimmy.trim.ChunkClaims`:

```java
public interface ChunkClaims {
    boolean isClaimed(int chunkX, int chunkZ);
    default String providerName() { return "custom"; }
    default int claimCount() { return 0; }
}
```

Then wire it into `ClaimIndex.load(...)` with a try/catch that wraps failures in
`IOException` naming the provider. Add unit tests with malformed/truncated fixtures
(fail-closed), missing-directory tests (empty), positive/negative coordinate tests,
and a live format fixture if possible. Do not add compile-time dependencies on the
claim mod.

## Not currently protected

- Other Bukkit/Paper claim plugins (Towny, Residence, Lands, RedProtect, WorldGuard)
  and non-flat-file GriefPrevention storage (SQLite/H2/MySQL): planned; use
  `plugins/Trimmy/claims.json` in the meantime. See [ROADMAP.md](ROADMAP.md).
- Custom/private claim systems: not recognized. Add a `ChunkClaims` provider or
  `claims.json` entries before a real trim, or keep a safety margin around claimed
  areas.
