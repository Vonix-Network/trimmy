# Command Reference

All Trimmy commands are registered under the `/trimmy` root and require
**permission level 4** (server console or operator). On NeoForge 26.1.2 the same
access level is checked through the new permission-set API (`LevelBasedPermissionSet`
/ `PermissionLevel.byId(4)`); console/command sources always pass. On the
Paper/Spigot plugin the permission node is `trimmy.admin` (default op); console
passes. In-game use a leading slash; in the server console omit the slash.

On the Paper/Spigot plugin, `<dimension>` is a Bukkit world name (`world`,
`world_nether`, `world_the_end`, custom worlds) or one of the dimension aliases
`minecraft:overworld`, `minecraft:the_nether`, `minecraft:the_end`.

```text
/trimmy
/trimmy status
/trimmy trim <dimension|all> <shape> <centerX> <centerZ> <radiusX> <radiusZ> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run]
/trimmy confirm
/trimmy cancel
/trimmy backup
/trimmy reload
```

> The `trim` subcommand takes a single greedy argument string. Arguments are split
> on whitespace; coordinates are plain decimal numbers (no `k`/`m` suffix for
> coordinates).

---

## `/trimmy`

Prints a one-line usage summary with the running version:

```text
[Trimmy] Trimmy 1.6.0 — /trimmy status | trim <dimension|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run] | confirm | cancel | backup | reload
```

---

## `/trimmy status`

Shows configuration and detected claim sources for every loaded dimension. Runs on
the background worker so it does not block the server thread while reading claim
files.

Output:

```text
TRIMMY_STATUS worlds=3 threshold_ticks=6000 trimmable=2 skipped=1
TRIMMY_SKIPPED_DIMENSION world=compactmachines:player_machine reason=personal_dimension detail=Dimension 'compactmachines:player_machine' looks like a personal or per-player dimension (compact machines, pocket dimensions, per-player worlds); it is skipped.
TRIMMY_SKIPPED_DIMENSIONS count=1 skipped=personal_dimension
TRIMMY_CLAIMS world=minecraft:overworld flan=2 opac=2 ftbchunks=1 claimchunk=1 cadmus=0 forceload=0 total=6
World minecraft:overworld: threshold=6000 ticks, claims flan=2 opac=2 ftbchunks=1 claimchunk=1 cadmus=0 forceload=0, region_dir=/path/to/world/region
...
```

- `threshold_ticks` is the configured default (`inhabitedTimeTicks`) used when a
  trim command omits a filter.
- `trimmable` counts the loaded dimensions that pass the dimension policy;
  `skipped` counts the ones listed in the `TRIMMY_SKIPPED_DIMENSION` lines.
- Per-provider numbers are **claim record/position counts loaded** for that
  dimension (Flan claim objects including subclaims, OPAC positions, FTB Chunks
  chunk entries, ClaimChunk positions). They are not unique chunk counts if a
  provider stores duplicates; `skipped_claimed` during a scan counts existing
  chunks protected.
- If a provider's data is malformed for a dimension, status prints
  `TRIMMY_CLAIMS_ERROR world=<dimension> error=<reason>` and continues with the
  remaining dimensions. Real trims are stricter: any claim read error aborts.

---

## `/trimmy trim`

### Grammar

```text
trimmy trim <dimension|all> <shape> <centerX> <centerZ> <radiusX> <radiusZ>
            [outside|inside]
            [unclaimed]
            [<maxTicks>|inhabited=<max>|inhabited=<min>..<max>]
            [dry-run]
```

### Positional arguments

| Argument | Required | Description |
| --- | --- | --- |
| `dimension\|all` | yes | Dimension id (`minecraft:overworld`, `minecraft:the_nether`, `minecraft:the_end`, custom ids) or a unique suffix like `overworld`. `all` iterates every loaded dimension and is only valid with `dry-run`. |
| `shape` | yes | `square` or `circle` (case-insensitive). |
| `centerX` | yes | Selection centre X in block coordinates (decimal number). |
| `centerZ` | yes | Selection centre Z in block coordinates (decimal number). |
| `radiusX` | yes | Radius X in blocks, `>= 0` (decimal number). |
| `radiusZ` | yes | Radius Z in blocks, `>= 0` (decimal number). |

### Shape semantics (chunk-aligned)

Like Chunky, shapes snap to chunks:

- Centre chunk: `centerChunk = floorToChunk(centerX/centerZ)` — the chunk containing
  the centre point.
- Chunk radius: `ceil(radiusBlocks / 16)`.
- Aligned centre block: `(centerChunk << 4) + 8`.
- Half extent: `(2 * radiusChunks + 1) * 8` blocks.

Consequences:

- `square 0 0 0 0` selects the single chunk containing `(0,0)` — chunk `(0,0)`.
- `square 0 0 16 16` selects a 3×3 chunk square centred on chunk `(0,0)`.
- `circle 0 0 0 0` also selects the single chunk containing `(0,0)`.
- `circle` tests chunk centre points against the ellipse defined by the aligned
  half extents.
- A chunk is considered inside the shape when its centre point `(chunkX*16+8,
  chunkZ*16+8)` satisfies the shape.

Why chunk-aligned: the selection matches Chunky's trim behaviour so existing
`square 0 0 0 0 outside 6000` procedures keep the spawn chunk `(0,0)` exactly as
expected.

### Optional tokens (order-independent after the radii)

| Token | Effect |
| --- | --- |
| `outside` | Delete candidate chunks **outside** the shape (default if neither side token is given). |
| `inside` | Delete candidate chunks **inside** the shape. |
| `unclaimed` | Unclaimed-only mode: delete every candidate chunk that no claim provider protects, regardless of inhabited time (unless an explicit bound is also given). |
| `dry-run` / `dryrun` / `dry_run` | Scan only; write nothing; no confirmation required. |
| `<ticks>` | Bare number = maximum inhabited time in ticks (inclusive). Supports `s`, `m`, `h`, `d` suffixes (`20` ticks per second, `1200` per minute, `72000` per hour, `1,728,000` per day). Examples: `6000`, `5m`, `2h`, `30d`. |
| `inhabited=<max>` | Same as a bare max value, e.g. `inhabited=6000`. |
| `inhabited=<min>..<max>` | Inclusive range; either side may be omitted (`inhabited=..6000`, `inhabited=100..5000`). Omitted min = `0`, omitted max = `Long.MAX_VALUE`. |

Rules:

- Only one side token and one filter token are allowed; duplicates or unknown
  tokens fail validation with `Invalid trim options near '<token>'...`.
- If no filter token is given, the configured default `inhabitedTimeTicks`
  (default `6000`) is used.
- Chunks with `InhabitedTime` **greater** than the max (or outside the range) are
  kept and counted in `kept_inhabited`.
- Chunk NBT without an `InhabitedTime` tag is treated as `0`.
- Claimed positions are skipped **before** the inhabited filter, regardless of
  inhabited time.
- `all` without `dry-run` is rejected: `'all' is only allowed with dry-run. Run real
  trims one dimension at a time.`

### Unclaimed mode

`unclaimed` selects the chunks by claim status instead of by inhabited time:

| Command | Deletes |
| --- | --- |
| `... outside 6000` | Unclaimed chunks with `InhabitedTime <= 6000` (unchanged default). |
| `... outside unclaimed inhabited=6000` | Unclaimed chunks with `InhabitedTime <= 6000` — same as above, spelled explicitly. |
| `... outside unclaimed` | **Every** unclaimed chunk in the selection, including long-inhabited unclaimed player builds. |

Without the `unclaimed` token nothing changes: the inhabited-time filter decides what
is deleted and claimed chunks are still skipped. With `unclaimed` and no explicit
bound, the configured default `inhabitedTimeTicks` is **not** applied — there is no
inhabited limit at all.

Because the unbounded form deletes inhabited builds that were never claimed, a real
trim in that mode prints an explicit warning before the `/trimmy confirm` prompt:

```text
WARNING: unclaimed mode without an inhabited bound deletes EVERY unclaimed chunk in
the selection, including long-inhabited player builds that were never claimed. Add
'inhabited=<ticks>' to bound the trim by inhabited time.
```

Claim protection is unchanged in every mode: claimed chunks are never deleted, and if
any claim source cannot be read the trim aborts without deleting anything.

### Dry-run behavior

`dry-run` scans every selected dimension immediately on the worker thread, prints
progress and one `TRIMMY_SCAN` line per dimension, then a `TRIMMY_SCAN_TOTAL` line
when more than one dimension was selected. It never writes to region files, POI,
entity or claim files. The test suite verifies byte-identical region files after a
dry-run.

### Real trim behavior

Without `dry-run`, Trimmy:

1. Prints a warning with world/shape/centre/radius, the active inhabited-time
   filter, and the claim protection notice.
2. Requires `/trimmy confirm` within `confirmTimeoutSeconds` (default 60; see
   [CONFIGURATION.md](CONFIGURATION.md)).
3. Runs the scan and writes only after a region has been fully scanned without
   errors (claim load happens before the trim starts; a claim error aborts with
   `Could not read claim data: ... Aborting trim; nothing was deleted.`).
4. Prints `Deleted <n> chunks from <dimension> in <seconds> seconds.` and a
   `TRIMMY_RESULT` line.
5. Evicts cached region-file handles on the server thread so later saves reopen the
   trimmed files.
6. Prints a reminder to restart the server when ready.

Only one trim/status job runs at a time (`A trim is already running; try again when
it finishes.`). A new real `/trimmy trim` replaces any pending confirmation.

### Examples

Recommended live sequence (Claws of Berk example):

```text
save-all flush
save-off
trimmy status
trimmy trim all square 0 0 0 0 outside 6000 dry-run

trimmy trim minecraft:overworld square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_nether square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_end square 0 0 0 0 outside 6000
trimmy confirm
```

Other examples:

```text
# Delete chunks inside a 500-block radius that have <= 5 minutes inhabited time
trimmy trim minecraft:overworld circle 0 0 500 500 inside 5m dry-run

# Only chunks with inhabited time between 100 and 5000 ticks
trimmy trim minecraft:overworld square 0 0 0 0 outside inhabited=100..5000 dry-run

# All dimensions, dry-run, default threshold from config
trimmy trim all square 0 0 0 0 outside dry-run
```

---

## `/trimmy confirm`

Executes the pending real trim if it has not expired. Errors:

- `No pending trim. Run /trimmy trim ... first.`
- `Pending trim expired; run /trimmy trim ... again.`
- `A trim is already running; try again when it finishes.`
- `World '<id>' is no longer loaded.`

## `/trimmy cancel`

Clears any pending trim **and safely stops a running job**:

```text
[Trimmy] Pending trim cancelled. The running trim will stop after the region currently being processed; everything already deleted stays deleted.
```

or, when nothing is running, `Pending trim cancelled.` The running job checks the
cancel request between region files; a region is always applied atomically, so a
cancelled trim leaves every processed region consistent and every unprocessed region
untouched. The partial counts are reported and the JSON report is flagged
`"cancelled": true`.

## `/trimmy backup`

Runs the configured `backupCommand` immediately (same fail-closed hook used before a
real trim) and reports the outcome:

```text
[Trimmy] Running backup hook (timeout 600s); Trimmy jobs queue behind it...
[Trimmy] Backup hook: backup command completed
```

Without a configured hook: `No backup hook configured. Set backupCommand in
trimmy.toml and run /trimmy reload.`

## `/trimmy reload`

Reloads `config/trimmy.toml` from disk (mod lanes) or `plugins/Trimmy/trimmy.toml` (Paper plugin) and prints the effective configuration:

```text
[Trimmy] Configuration reloaded: inhabitedTimeTicks=6000 confirmTimeoutSeconds=60 deniedDimensions=0 allowedDimensions=0 allowUnknownDimensions=false backupCommand=none exportReports=true schedule=disabled
```

Invalid/missing values fall back to defaults with a warning in the server log; see
[CONFIGURATION.md](CONFIGURATION.md).

If the config file cannot be parsed, Trimmy falls back to safe defaults and
refuses every dimension until the file is fixed (fail closed). The reload line
then reports the defaults and the server log carries the parse error.

---

## Output reference

All human lines are prefixed with `[Trimmy] ` in the server log/chat. Machine
markers are part of the same line and can be parsed by matching `TRIMMY_...`.

### `TRIMMY_STATUS`

```text
TRIMMY_STATUS worlds=<n> threshold_ticks=<ticks> trimmable=<n> skipped=<n>
```

`trimmable` is the number of loaded dimensions that pass the dimension policy;
`skipped` is the number that were skipped and are listed by
`TRIMMY_SKIPPED_DIMENSION`.

### `TRIMMY_SKIPPED_DIMENSION`

One line per skipped dimension:

```text
TRIMMY_SKIPPED_DIMENSION world=<dimension> reason=<label> detail=<text>
```

`reason` is one of:

| Label | Meaning |
| --- | --- |
| `denied_by_config` | The dimension is in `deniedDimensions`. The trim is refused; nothing is deleted. |
| `personal_dimension` | The dimension looks like a personal or per-player dimension (compact machines, pocket dimensions, per-player worlds). Skipped even when listed in `allowedDimensions`. |
| `unknown_dimension` | Trimmy cannot classify the dimension. Skipped (fail closed) unless it is in `allowedDimensions` or `allowUnknownDimensions` is enabled. |
| `config_error` | The Trimmy config could not be parsed, so nothing is safe to trim. Fix the config and run `/trimmy reload`. |

`detail` is a plain-language sentence, e.g. `Dimension 'minecraft:the_end' is
listed in deniedDimensions and is never trimmed.`

### `TRIMMY_SKIPPED_DIMENSIONS`

The summary line emitted after the per-dimension skips:

```text
TRIMMY_SKIPPED_DIMENSIONS count=<n> skipped=<summary>
```

`summary` is a comma-separated list of the reason labels that occurred.

### `TRIMMY_WARNINGS` / `TRIMMY_WARNING`

Scan warnings are aggregated per dimension: identical messages collapse into one
entry with an occurrence count, and at most 12 distinct messages are kept (the rest
go into a single `further warnings suppressed (xN)` bucket).

```text
TRIMMY_WARNINGS world=<dimension> count=<occurrences> skipped_regions=<n>
TRIMMY_WARNING world=<dimension> message=<text>
```

The most common entry is `region file is empty or shorter than a region header;
skipped (x137)`. Empty/short files are detected by size before opening and never go
through the 2.5 s open-retry loop.

### `TRIMMY_REPORT`

```text
TRIMMY_REPORT path=<absolute path to the JSON report>
```

or `TRIMMY_REPORT error=<reason>` when the report could not be written (the trim
result itself is unaffected).

### Scheduled-run messages

Announced in chat and the server log:

```text
[Trimmy] Scheduled trim starts in about 5 minute(s) (dry-run). It only runs while at most 0 player(s) are online.
[Trimmy] Scheduled trim starting: 3 dimension(s) (dry-run, mode=inhabited). 2 skipped (denied_by_config, personal_dimension)
```

A postponed run logs `Scheduled trim postponed (<n> players online (allowed: <m>));
retrying at the next check` to the server log only.

### `TRIMMY_CLAIMS`

```text
TRIMMY_CLAIMS world=<dimension> flan=<n> opac=<n> ftbchunks=<n> claimchunk=<n> cadmus=<n> forceload=<n> [griefprevention=<n> claimsfile=<n>] total=<n>
```

`total` is the sum of the four provider counts. A provider that is not installed or
has no data for the dimension reports `0`.

### `TRIMMY_SCAN` (dry-run, per dimension)

```text
TRIMMY_SCAN world=<dimension> chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> regions_scanned=<n> whole_regions=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>
```

| Field | Meaning |
| --- | --- |
| `world` | Dimension id. |
| `chunks` | Existing chunks that **would be deleted** (candidate, unclaimed, matching filter; includes existing chunks in whole-region deletions). Empty chunk slots are not counted as chunks. |
| `estimated_bytes` | Estimated reclaimable allocation from deleted entries: for whole regions, region + POI + entity file sizes + external `.mcc`; for partial regions, deleted chunks' allocated sectors (`sector_count * 4096`) + external `.mcc` sizes + matching POI/entity sectors. |
| `reclaimable_bytes` | Bytes immediately freed on the filesystem: whole-region files + external `.mcc` files. Partial region deletions zero header entries but do not compact/truncate the `.mca` file. |
| `regions_scanned` | Region files successfully opened and examined. |
| `whole_regions` | Regions where all 1,024 positions qualified and the whole region (+POI/entities) would be removed. |
| `kept_inhabited` | Existing unclaimed candidate chunks kept because `InhabitedTime` did not match the filter. Always `0` for an unbounded unclaimed scan. |
| `skipped_claimed` | Existing candidate chunks skipped because a claim provider says the position is claimed. |
| `unclaimed_eligible` | Existing candidate chunks that no claim provider protects and that pass the inhabited bound — the chunks that are actually eligible for deletion. Equal to `chunks`; reported separately so the claimed-versus-unclaimed split is explicit. |
| `skipped_regions` | Regions skipped fail-safe because their header, chunk data or compression was invalid/unsupported. A mid-scan failure increments `skipped_regions`; no writes are made for that region. |
| `threshold_ticks` | Effective max inhabited ticks of the filter (`-1` for an unbounded unclaimed scan). |
| `mode` | `inhabited` for the default mode, `unclaimed` for unclaimed-only mode. |
| `inhabited_bound` | The inhabited bound actually applied: a tick count, or `none` when unclaimed mode runs without one. |
| `elapsed_s` | Scan duration in seconds. |

The three counts split the scanned candidate chunks into mutually exclusive buckets:
`skipped_claimed` (protected by a claim), `kept_inhabited` (unclaimed but above the
bound) and `unclaimed_eligible` (unclaimed and within the bound).

### `TRIMMY_SCAN_TOTAL`

Printed at the end of a dry-run that targets more than one dimension (e.g. `all`):

```text
TRIMMY_SCAN_TOTAL dimensions=<n> chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>
```

Totals sum each dimension's scan; `dimensions` is the number of dimensions
processed.

### `TRIMMY_RESULT` (real trim, per dimension)

```text
TRIMMY_RESULT world=<dimension> deleted_chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> regions_scanned=<n> whole_regions=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>
```

Same field meanings as `TRIMMY_SCAN` with `deleted_chunks` being what was actually
deleted. For a matching filter/dry-run over unchanged files, `deleted_chunks` equals
the dry-run `chunks` (verified by the live smoke test in
[TEST-EVIDENCE.md](TEST-EVIDENCE.md)).

### Progress lines

Emitted at most every 10 seconds (and on completion):

```text
Dry-run progress <dimension>: <done>/<total> regions (<percent>%)
Trim progress <dimension>: <done>/<total> regions (<percent>%)
```

### Warning/confirmation lines

Before a real trim:

```text
[Trimmy] Warning: Chunks in <dimension or all dimensions> <shape> centered at <cx>, <cz> with radius <rx> <rz> will be permanently deleted if they match the filter. Type '/trimmy confirm' within <timeout> seconds.
[Trimmy] Filtering chunks by a maximum inhabited time of <max> ticks. Chunks with more inhabited time are kept.
[Trimmy] Claim protection is active: Flan, Open Parties and Claims, FTB Chunks, ClaimChunk — claimed chunks are never deleted.
```

For a range filter the second line reads `Filtering chunks by inhabited time between
<min> and <max> ticks. Chunks outside this range are kept.`

### Error lines

| Message | Cause |
| --- | --- |
| `Usage: /trimmy trim ...` | Fewer than 6 tokens after `trim`. |
| `Unknown dimension '<token>'. Available: ...` | Dimension not loaded/id mismatch. |
| `Unknown shape '<token>' (supported: square, circle).` | Unsupported shape name. |
| `Invalid coordinates/radius.` | Non-numeric, non-finite, or negative radius. |
| `Invalid trim options near '<token>'. ...` | Bad side/filter/dry-run token. |
| `'all' is only allowed with dry-run. Run real trims one dimension at a time.` | Real trim with `all`. |
| `A trim is already running; try again when it finishes.` | Concurrent job. |
| `No pending trim. Run /trimmy trim ... first.` | Confirm without pending trim. |
| `Pending trim expired; run /trimmy trim ... again.` | Confirmation timeout elapsed. |
| `World '<id>' is no longer loaded.` | Pending world unloaded before confirm. |
| `Could not read claim data: <provider>: <detail>. Aborting trim; nothing was deleted.` | Claim provider read failure; fail-closed (no deletion). |
| `TRIMMY_CLAIMS_ERROR world=<dim> error=<detail>` | Status could not read one provider; other dims continue. |
