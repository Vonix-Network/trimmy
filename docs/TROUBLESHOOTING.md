# Troubleshooting

## First checks

1. Is the server Forge 1.18.2 (40.2.x) with Java 17?
2. Does the server log contain `[trimmy/]: Trimmy 1.0.0 ready (...)` at startup?
3. Is `Trimmy-1.18.2-1.0.0.jar` in `mods/` (not extracted/renamed)?
4. Are you using permission level 4 (server console or op)?
5. In the console, commands have **no leading slash** (`trimmy status`), in-game
   commands use `/trimmy status`.

---

## `Unknown command` / command not available

- Mod not loaded: check startup log for `Trimmy ... ready`; verify Forge version is
  1.18.2-40.2.x and Java is 17. Remove duplicate/old Trimmy jars from `mods/`.
- Missing permission: commands require level 4 (`requires(source -> source.hasPermission(4))`).
- Wrong slash in console: console commands must be entered without `/`.

## `Unknown dimension '<token>'. Available: ...`

Use a loaded dimension id exactly as printed (`minecraft:overworld`,
`minecraft:the_nether`, `minecraft:the_end`) or a unique suffix (`overworld`) or
`all` (dry-run only). Custom dimension ids must match the loaded dimension key.

## `Unknown shape '<token>' (supported: square, circle)`

Only `square` and `circle` are supported in 1.0.0. Shape names are case-insensitive.

## `Invalid coordinates/radius.`

- Coordinates/radii must be plain finite decimal numbers.
- Radius must be `>= 0`; no negative radii.
- No suffix letters on coordinates/radii (units apply only to tick thresholds).

## `Invalid trim options near '<token>'`

Check optional tokens after the radii:

- Side: `outside` or `inside` (optional; default outside; at most one).
- Filter: `<ticks>` (e.g. `6000`, `5m`), `inhabited=<max>`, or
  `inhabited=<min>..<max>` (at most one).
- `dry-run` / `dryrun` / `dry_run`.
- Duplicate or unknown tokens are rejected.

## `'all' is only allowed with dry-run`

Real trimming must target one dimension per command. Run
`trimmy trim all ... dry-run` for scanning, then real trims per dimension.

## `A trim is already running; try again when it finishes.`

Only one status/dry-run/trim runs at a time. Wait for `TRIMMY_SCAN`/`TRIMMY_RESULT`
or the status output to finish. Long scans over large worlds may take time; progress
lines are emitted every ~10 seconds.

## `No pending trim. Run /trimmy trim ... first.`

Run a real `trimmy trim <dimension> ...` (without `dry-run`) first, then
`trimmy confirm` within `confirmTimeoutSeconds` (default 60).

## `Pending trim expired`

The confirmation window elapsed; run the real trim command again, review the
warning, and confirm promptly. Increase `confirmTimeoutSeconds` in
`config/trimmy.toml` if needed (max 600) and `/trimmy reload`.

## `World '<id>' is no longer loaded.`

The pending trim’s dimension disappeared before confirm (server stopping/custom
dimension unloaded). Re-run after the world is loaded.

## `Could not read claim data: <Provider>: ... Aborting trim; nothing was deleted.`

A claim file exists but could not be parsed, so Trimmy failed closed (no deletion).

1. Read the provider and file in the message.
2. Check the claim mod/version and file integrity (e.g. restore that claim file from
   backup, update Trimmy to a version matching the new claim format, or fix the
   mod).
3. Run `trimmy status` to confirm `TRIMMY_CLAIMS_ERROR` is resolved.
4. Never delete claim files as a workaround unless you accept losing claim
   protection.

## `TRIMMY_CLAIMS_ERROR` in status / `total=0` unexpectedly

- `TRIMMY_CLAIMS_ERROR` indicates a malformed/unreadable provider file; see above.
- `total=0` with `flan=0 opac=0 ftbchunks=0 claimchunk=0` on a server that has
  claims usually means:
  - the claim mod is not used on that dimension, or
  - the claim store path/version is not recognized by Trimmy 1.0.0, or
  - claims were not flushed to disk (`save-all flush` first).
- Verify the claim paths in [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md) match your
  world folder, and check `trimmy status` counts before any real trim.

## `skipped_regions > 0`

A region file was skipped fail-safe (left untouched). Common causes:

- Corrupt/truncated region header or out-of-range location entries.
- Invalid chunk length or payload exceeding allocated sectors.
- Unsupported compression type (LZ4 compression 4 is unsupported).
- Truncated/corrupt chunk NBT or I/O error while reading a candidate chunk.

Actions:

- Run dry-run again after `save-all flush` and `save-off` (a save in progress can
  cause transient read issues; the proper sequence avoids this).
- For persistent skipped regions, inspect the listed log lines
  `[Trimmy] Cannot open region ...` / `[Trimmy] Skipped unreadable region ...`.
- Check for mods/tools writing region files with non-vanilla compression or repair
  the region with an offline tool/backup before trimming it.
- A skipped region is not deleted; dry-run counts exclude it. Investigate before
  accepting trim results.

## Dry-run versus real trim counts differ

If files did not change between dry-run and trim, counts should match (`chunks` ==
`deleted_chunks`, same kept/claimed/whole counts). Differences can come from:

- Server autosaves/chunk saves between dry-run and trim (use `save-off`).
- Claims changing between scan and trim (players claiming during maintenance).
- Files being added/removed (world generation/regeneration).
- Running dry-run and trim with different shapes/options/threshold.

Re-run status + dry-run immediately before the real trim and compare.

## Chunks reappear after trim/restart / world size barely changed

- **Spawn area:** vanilla 1.18.2 loads and regenerates a ~45×45 chunk area around
  spawn on startup. Deleted spawn-area chunks come back by design.
- **Partial region deletes:** zeroing header entries does not shrink the `.mca`
  file; `reclaimable_bytes` is smaller than `estimated_bytes`. Whole-region
  deletions free files immediately. Use an offline compactor if you need partial
  region files physically compacted.
- **`save-off` does not stop the shutdown save** from flushing loaded chunks; see
  [SAFETY.md](SAFETY.md).

## Config ignored / defaults used

- Check file path is `<server>/config/trimmy.toml`.
- Check TOML syntax; malformed TOML logs a warning and reverts to defaults,
  rewriting the file. While the config is broken every dimension is refused
  (fail closed) — fix the file and run `/trimmy reload`.
- Values are clamped (`inhabitedTimeTicks >= 0`, `confirmTimeoutSeconds 10..600`).
- Run `/trimmy reload` and read the printed effective values.
- A command with an explicit threshold token overrides `inhabitedTimeTicks`.

## Dimension was skipped

`/trimmy status` and `/trimmy trim` list skipped dimensions:

```text
TRIMMY_SKIPPED_DIMENSION world=<dimension> reason=<label> detail=<text>
```

- `denied_by_config` — the dimension is in `deniedDimensions`. Remove it from the
  list in `trimmy.toml` and `/trimmy reload` if that was not intended.
- `personal_dimension` — the dimension looks like a personal or per-player world
  (compact machines, pocket dimensions, per-player worlds). This is skipped even
  when it is listed in `allowedDimensions`; that is deliberate, because trimming
  a personal dimension deletes player data.
- `unknown_dimension` — Trimmy cannot classify the dimension. Add it to
  `allowedDimensions`, or set `allowUnknownDimensions = true` (not recommended).
- `config_error` — the config file could not be parsed, so nothing is safe to
  trim. Fix the file and run `/trimmy reload`.

## A trim was refused

If the target dimension is denied, the trim stops before any claim data is read,
any region file is scanned and any confirmation is created. Nothing is deleted.
Use a different dimension, or remove the dimension from `deniedDimensions`.

## Scheduled trim does not run

- Check `[schedule] enabled = true` and `/trimmy reload` reports `schedule=every ...`.
- The first run is one full interval after the server started (or after the schedule
  was enabled). With the default `intervalMinutes = 1440` that is 24 hours.
- `maxOnlinePlayers` blocks the run while more players are online; the server log
  shows `Scheduled trim postponed (N players online (allowed: M))` and retries every
  five minutes.
- An invalid `mode`, `shape` or `side` disables the schedule on purpose (fail closed);
  the server log says which value was rejected.
- A planned real run is refused without `backupCommand`: configure the hook or keep
  `dryRun = true`.
- A running trim/status/backup holds the run; it starts once the worker is free.

## Backup hook fails / trim aborts

`The backup hook did not succeed (...). Aborting the trim; nothing was deleted.`
means the hook exited non-zero, timed out or could not start. Run `/trimmy backup`
to reproduce it on demand, check the server log for the captured output, and confirm
the command works from the server's working directory. Nothing was deleted.

## `/trimmy cancel` did not stop immediately

Cancel is safe by design: the current region finishes its atomic write, then the job
stops and remaining regions are skipped. Chunks already deleted stay deleted; cancel
is not an undo.

## No report file / TRIMMY_REPORT error

- Check `exportReports = true` and `/trimmy reload` reports `exportReports=true`.
- Mod lanes write to `<config>/trimmy-reports/`; Paper writes to
  `plugins/Trimmy/reports/`. Check the server process can create that directory.
- `TRIMMY_REPORT error=...` states the cause; the trim result is not affected.

## Server lag/stall during trim

- Trims run on a separate worker thread, but they perform heavy disk reads/writes
  and decompression; expect I/O load on large worlds.
- Region progress is logged every ~10s.
- For heavily loaded production servers, prefer maintenance windows, `save-off`,
  and incremental per-dimension trims. Avoid other heavy I/O (backups) concurrent
  with a trim.

## Gathering diagnostics for a report

Include:

- Trimmy version, MC/Forge/Java versions, OS.
- Server log lines around the command:
  `[Trimmy] ...`, `TRIMMY_*`, `[Trimmy] Cannot open region ...`,
  `[Trimmy] Skipped unreadable region ...`.
- Exact commands used (dry-run/trim/confirm), config file contents.
- `trimmy status` output (claim counts).
- Whether the problem reproduces on a test world copy.

Open an issue with the
[bug report template](https://github.com/Vonix-Network/trimmy/issues/new/choose).
