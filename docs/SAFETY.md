# Safety & Operations

Trimmy deletes world data permanently. This document describes the required
workflow, why each step exists, what Trimmy protects automatically, and the
caveats that come from Minecraft itself.

## Non-negotiables

1. **Take a full world backup before any real trim.** Trimmy has no undo. Back up
   the entire world folder (`region/`, `entities/`, `poi/`, `data/`, `level.dat`,
   and any dimension folders such as `DIM-1/`, `DIM1/`, `dimensions/`) while the
   server is stopped or after a clean save. Or configure `backupCommand` so Trimmy
   runs the backup hook before every real trim and aborts if it fails.
2. **Run a dry-run first and get the numbers approved.** `dry-run` writes nothing.
   Review `TRIMMY_SCAN` / `TRIMMY_SCAN_TOTAL` and `TRIMMY_CLAIMS`.
3. **Use `save-all flush` then `save-off` before scanning/trimming.**
4. **Trim one dimension at a time for real runs.** `all` is intentionally allowed
   only with `dry-run`.
5. **Confirm each real trim explicitly** (`trimmy confirm` within the timeout) and
   **restart the server fully afterwards** (restart re-enables autosave).

## Standard live procedure (server console)

Console commands have **no leading slash**. In-game commands use `/trimmy ...`.

```text
# 1. Preconditions: backup exists; players warned/kicked per server rules.

# 2. Flush chunks and claim files to disk, wait for "Saved the game".
save-all flush

# 3. Disable autosave so the server does not rewrite region headers during scan/write.
save-off

# 4. Verify configuration and claim detection.
trimmy status

# 5. Mandatory scan-only dry-run. Share numbers for approval.
trimmy trim all square 0 0 0 0 outside 6000 dry-run

# 6. After approval, per dimension:
trimmy trim minecraft:overworld square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_nether square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_end square 0 0 0 0 outside 6000
trimmy confirm

# 7. Restart the server fully (stop/start). Autosave is re-enabled on start.
```

### Why `save-all flush`

- Flushes dirty chunks and claim mod files (Flan JSON, OPAC NBT, FTB SNBT,
  ClaimChunk `.dat`) to disk so Trimmy reads current claim protection and chunk
  data.
- Wait for `Saved the game` in the log before continuing.
- Applies to every lane (1.18.2 through 26.1.2).

### Why `save-off`

- Prevents periodic autosaves from rewriting region headers while Trimmy scans and
  modifies files.
- Does **not** prevent the server's shutdown save from flushing chunks already
  loaded in memory from its own caches. Trimmy evicts its own cached region-file
  handles after a real trim, but chunks the server already loaded before the trim
  can still be saved on shutdown/startup regenerated if missing (see spawn-area
  caveat).

### Why `trimmy status`

- Confirms the running threshold.
- Shows each claim provider’s loaded record count for every dimension. If a server
  with active claims reports `total=0`, stop and verify claim file paths/versions
  before trimming.
- Malformed claim files show `TRIMMY_CLAIMS_ERROR`; real trims/dry-runs will abort
  fail-closed until fixed.
- Lists every dimension that was **skipped** by the dimension policy and why
  (`TRIMMY_SKIPPED_DIMENSION` with reason `denied_by_config`,
  `personal_dimension`, `unknown_dimension` or `config_error`). Read these lines
  before approving a trim: a dimension missing from the trimmable set is one
  Trimmy will not touch.

### Why dry-run

- Scans without writing; tests assert region files remain byte-identical.
- Reports exactly which chunks would be deleted (`chunks`), what is kept by
  inhabited time (`kept_inhabited`), what is protected by claims
  (`skipped_claimed`), and what cannot be read (`skipped_regions`).
- Dry-run output must match the subsequent real trim’s `TRIMMY_RESULT` if nothing
  changed between runs. If it does not, stop and investigate (server saves, claim
  changes, or a skipped region).

## What Trimmy protects automatically

| Protection | Behavior |
| --- | --- |
| Claimed chunks | Skipped before inhabited check across Flan, OPAC, FTB Chunks, ClaimChunk; claimed positions block whole-region deletion |
| Malformed claims | Fail-closed: trim/dry-run aborts before deleting anything |
| Denied dimensions | Refused before any claim data is read, any region file is scanned or any confirmation is created. Nothing is deleted |
| Personal dimensions | Compact machines, pocket dimensions and per-player worlds are skipped automatically, even when they are not in `deniedDimensions` and even when they are listed in `allowedDimensions` |
| Unknown dimensions | Skipped (fail closed) unless the dimension is in `allowedDimensions` or `allowUnknownDimensions` is enabled |
| Broken config | A config file that cannot be parsed falls back to defaults and refuses every dimension until the file is fixed |
| Unreadable region | Skipped fail-safe (`skipped_regions`), file untouched; scanning of a region aborts before any write to that region |
| Qualifying check | Only chunks matching shape/side, unclaimed, and matching `InhabitedTime` filter are deleted. In unclaimed mode without an explicit bound there is no `InhabitedTime` filter at all, so every unclaimed chunk in the selection qualifies |
| Unclaimed mode | Opt-in `unclaimed` token. A real unclaimed trim without an inhabited bound prints a warning that long-inhabited unclaimed builds are included, before the confirm prompt |
| Backup hook | With `backupCommand` set, a real trim runs it first; a failed, missing or timed-out hook aborts the trim before anything is deleted. The hook's output is in the server log |
| Cancel | `/trimmy cancel` stops a running job between regions; the current region finishes atomically and later regions are untouched |
| Scheduled trims | Off by default. First run one full interval after start; `dryRun = true` by default; real scheduled runs require `backupCommand`; `maxOnlinePlayers` guard postpones the run in 5-minute steps; a broken config or invalid schedule value disables the schedule |
| Reports | Every run writes a JSON report (`TRIMMY_REPORT path=...`) with per-dimension counts and skipped-dimension reasons |
| Confirmation | Real trim requires a second explicit command within timeout |
| Single job | Only one trim/status at a time; concurrent commands rejected |
| Stale region headers | Cached region-file handles evicted on server thread after real trim |
| External chunks | `.mcc` files deleted only for deleted chunks/regions |
| POI/entities | Entries cleaned only for deleted chunks; whole-region matching POI/entity files removed only with whole region |

## Scheduled automatic trims

Scheduled runs are the riskiest mode because nobody is watching. Treat them as
production automation and configure them deliberately:

1. **Keep `dryRun = true` until you have reviewed at least one scheduled report.**
   The default is a dry-run for a reason; flipping it deletes chunks with no prompt.
2. **Configure `backupCommand` before any real scheduled trim.** Trimmy refuses to
   start a scheduled real trim without a hook. Verify the hook with `/trimmy backup`
   first and check the backup file exists.
3. **Keep `maxOnlinePlayers = 0`** unless you have a good reason. The guard postpones
   the run while players are online, so trims happen when the server is quiet.
4. **Use a narrow selection.** The default `radiusX`/`radiusZ` of 0 with
   `side = "outside"` trims everything outside one chunk — that is a very aggressive
   default for an automatic run. Set a radius that matches your trimming policy.
5. **Watch the first scheduled warning.** The warning is broadcast in chat and the
   server log `warningMinutes` ahead of the run; a live admin can disable the schedule
   (`/trimmy reload` after editing `enabled = false`) during the window.
6. Scheduled runs still respect the dimension policy: denied dimensions and personal
   dimensions are skipped, and a broken config refuses everything.

## Cancelling a running trim

`/trimmy cancel` clears a pending confirmation and requests a safe stop of a running
job. The job finishes the region it is currently writing (each region is applied
atomically: a whole-region delete or a header zero-out), then stops; regions not yet
started are untouched. Chunks deleted before the cancel stay deleted — cancel is not
an undo. The result and the JSON report are marked `cancelled`.

## Caveats you must understand

### 1. Vanilla spawn-area regeneration

Minecraft 1.18.2 loads/generates a ~45×45 chunk area around world spawn (~2,025
chunks, typically spanning the four regions around chunk 0,0). If a chunk inside
that area is deleted because it has low inhabited time, the server will
**regenerate it on restart** because spawn chunks are always loaded/generated.

- Dry-run counts include spawn-area chunks.
- Out-of-spawn chunks and regions stay deleted across restarts (verified by the live
  test with synthetic out-of-spawn regions).
- On large worlds the spawn area is a tiny fraction of total world size.
- To avoid spawn regeneration affecting a trim, keep spawn-area chunks (they are
  usually inhabited above the threshold in established worlds) or accept that
  deleted spawn-area chunks may be recreated and re-counted later.

### 2. `reclaimable_bytes` vs `estimated_bytes`

- **Partial region deletion** zeroes the 4 KiB header location entry for deleted
  chunks (and matching POI/entities entries) but Minecraft region files are not
  compacted by Trimmy. The `.mca` file keeps its allocated sectors until Minecraft
  rewrites/compacts the region or the world is compacted offline.
- `estimated_bytes` counts the sectors of deleted entries (`sector_count * 4096`)
  plus POI/entity allocations and `.mcc` sizes.
- `reclaimable_bytes` counts only bytes actually freed immediately: whole region
  files (+ POI/entity files) and external `.mcc` files. Partial header zeroing
  alone does not shrink the `.mca` file.

### 3. Loaded chunks and shutdown saves

- `save-off` stops mid-trim autosaves but the shutdown save still flushes loaded
  chunks.
- Trimmy evicts cached `RegionFile` handles after a real trim so later saves reopen
  trimmed files rather than rewriting stale in-memory headers.
- Chunks already loaded in memory are managed by Minecraft; the spawn-area
  regeneration caveat above applies after restart.

### 4. Claim data freshness

- Always `save-all flush` before status/dry-run/trim.
- Claim mods that write asynchronously at world save may otherwise have stale data
  on disk. If a player claims a chunk after the flush but before the trim,
  Trimmy’s protection reflects the disk state at scan time; avoid claim changes
  during the trim window (maintenance/kick players as per server procedure).

### 5. Region file compression / corruption

- Trimmy supports zlib (2), gzip (1) and uncompressed (3) region chunk compression
  and external `.mcc` chunks.
- LZ4 (compression 4) is reported as unsupported and causes the region to be
  skipped fail-safe (`skipped_regions`), not deleted.
- Corrupt headers, out-of-range location entries, invalid chunk lengths, truncated
  NBT or malformed claim files fail closed/skip. Investigate non-zero
  `skipped_regions` before accepting a trim result.

### 6. Disk space during operation

- Whole-region deletion frees space immediately; partial deletes may not shrink
  files until compaction.
- `save-all flush` and world backups need temporary disk headroom. Ensure enough
  free space before a trim/backup.

### 7. World format expectations

- Trimmy targets Minecraft 1.18.2 Anvil region files (`r.X.Z.mca`, chunk root
  `InhabitedTime` long; `c.X.Z.mcc` external chunks; POI/entity region files in
  `poi/` and `entities/`).
- Do not run Trimmy 1.18.2 against a world from a different Minecraft version or
  with an incompatible region/compression format.

## Rollback

If a trim must be reverted:

1. Stop the server.
2. Restore the backed-up world folder (or the affected `region/`, `poi/`,
   `entities/`, and `data/` files) from the pre-trim backup.
3. Start the server.
4. Verify chunks and claims are present (e.g. teleport/scan with the claim mod's
   tools).

Keep backups until the trimmed world has been verified and played on.

## Operator checklist

- [ ] Full backup completed and verified readable.
- [ ] Players notified/kicked according to server policy; maintenance window planned.
- [ ] `save-all flush` completed (`Saved the game` in log).
- [ ] `save-off` acknowledged (`Automatic saving is now disabled`).
- [ ] `trimmy status` shows expected dimension count, threshold, and claim counts > 0
      where claims exist.
- [ ] `trimmy status` skipped-dimension list reviewed; every skipped dimension is
      intended to be skipped.
- [ ] `trimmy trim all ... dry-run` reviewed and approved; `skipped_regions=0` or
      explained.
- [ ] One dimension trimmed at a time with `trimmy confirm`.
- [ ] `TRIMMY_RESULT` matches dry-run expectations (chunk count, whole regions,
      skipped claims).
- [ ] Server fully stopped and started (autosave re-enabled).
- [ ] Post-trim verification (players can join, claims intact, expected chunks gone).
- [ ] Backup retained until no rollback is needed.
