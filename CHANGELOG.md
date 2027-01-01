# Changelog

All notable changes to Trimmy are documented here. Versioning follows semver. The
format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/): newest
release first, every user-visible change under Added / Changed / Fixed / Performance
/ Documentation, and an `Unreleased` section kept at the top for work that has landed
but is not in a tagged release yet.

## [Unreleased]

Nothing yet. Planned work lives in [docs/ROADMAP.md](docs/ROADMAP.md).

## [1.6.0] — 2027-01-01

Performance and operations release. The 1.5.0 scan reread every chunk through a small
syscall per read, retried unopenable region files ten times at 250 ms each, logged one
line per bad region, and had no way to stop a running trim, back up before deleting,
run on a schedule, or export a report.

### Performance

- **Region scan read-ahead.** `RegionFileReader` now reads chunk headers and payloads
  through a reusable 64 KiB window instead of a seek + small read per chunk. The
  location table is still parsed and validated once per region, and reads are
  byte-identical to before (same validation, same errors).
- **Region-level shape short-circuit.** A region is a 512×512 block square; when the
  selection shape cannot touch it (or fully contains it) every chunk shares one
  answer. An `inside` trim now never opens regions outside the shape, and an `outside`
  trim skips the per-chunk shape test for regions that cannot intersect it. New
  `TrimShape.mayIntersectBox` / `containsBox` defaults keep custom shapes safe.
- **Unbounded unclaimed scans no longer decompress chunks.** When no inhabited bound
  applies there is nothing to read from the chunk NBT, so the scan skips
  `readInhabitedTime` entirely. Measured 4.6× faster on a synthetic 1,024-chunk scan
  (14 ms vs 65 ms).
- **Empty/short region files are skipped immediately.** Files shorter than the 8 KiB
  header are detected by size before opening; the 10 × 250 ms retry loop (2.5 s per
  bad file) is now reserved for genuinely transient failures. 200 empty region files
  scan in 46 ms with a single aggregated warning.
- **Aggregated scan warnings.** Per-region `System.out.println` calls are gone; scan
  warnings are collected on the result, deduplicated with occurrence counts
  (`message (x5)`) and capped at 12 distinct messages, then reported once per
  dimension as `TRIMMY_WARNINGS` / `TRIMMY_WARNING`.
- `TrimJob` uses the already-known file size instead of statting each region twice,
  and reuses the POI/entity header length for byte accounting.
- **Audited and already efficient (no code change needed):** claim lookups (each
  provider stores a per-region `BitSet`, so a chunk check is a hash lookup plus a bit
  test), dimension policy checks (one classification per dimension per command, not
  per chunk), the deletion path (one `RandomAccessFile` per region, no per-chunk
  reopen), and the logging facade (JDK `Logger`/slf4j, no formatting when a level is
  disabled).

### Added

- **Scheduled automatic trims** (`[schedule]` in `trimmy.toml`): interval, warning
  lead time, mode (`inhabited`/`unclaimed`), threshold, shape/center/radius/side,
  `dryRun` (default `true`), `maxOnlinePlayers` guard and an optional dimension list.
  The first run is one full interval after the schedule is armed, so a restart never
  triggers an immediate trim. The player guard postpones the run in 5-minute steps
  until the server is quiet. A `WARN` announcement goes to chat/console ahead of the
  run; a busy worker holds the run instead of overlapping. Scheduled real trims are
  refused unless a `backupCommand` is configured.
- **Pre-trim backup hook** (`backupCommand`, `backupTimeoutSeconds`): runs on the
  server host before any real trim, with captured output in the server log. A failing,
  missing or timed-out hook **aborts the trim before anything is deleted**
  (fail-closed). New `/trimmy backup` runs the hook on demand.
- **`/trimmy cancel` stops a running job safely.** It clears the pending trim and
  requests a stop of the running job; the current region finishes (each region is
  applied atomically) and remaining regions are skipped. Partial counts and the
  cancelled flag are reported.
- **Trim reports / exports.** Every dry-run and real trim writes a timestamped JSON
  report under `trimmy-reports/` (mods: config directory; Paper: plugin data folder)
  with per-dimension `chunks_deleted`, `kept_inhabited`, `skipped_claimed`,
  `unclaimed_eligible`, `skipped_regions`, `estimated_bytes`, `reclaimable_bytes`,
  warnings, the skipped dimensions with their policy reasons, the backup outcome and
  run totals. `TRIMMY_REPORT path=...` is printed after each run.
  `exportReports = false` disables the files.
- 113 unit tests per lane (was 83): scheduler state machine, backup fail-closed
  behaviour, report JSON, config schedule/clamping, cancellation, empty-region
  aggregation and the region/unclaimed scan shortcuts.

### Changed

- Version bumped to 1.6.0 across all lanes.
- `/trimmy reload` now reports backup, report and schedule settings too.
- Scheduled-trim scheduling is driven by a shared one-second ticker
  (`platform/TrimmyTicker`) started at server start on every loader; Paper uses a
  Bukkit timer task. No loader-specific tick APIs are required.

### Unchanged

- Claim protection stays fail-closed: if any claim source cannot be read the trim
  aborts and nothing is deleted.
- Dimension exclusion, personal-dimension skipping, the `unclaimed` mode, the
  dry-run/confirm workflow and one-dimension-at-a-time real trims are unchanged.
- Dry-run and real trims share the same scan path, so a dry-run still predicts the
  real result exactly.

### Documentation

- New [user guide](docs/GUIDE.md) (concepts, what a trim does on disk, first-trim
  tutorial), [performance page](docs/PERFORMANCE.md) (cost model, benchmarks,
  tuning) and [FAQ](docs/FAQ.md), plus updated index/README document tables and
  command/config/safety/troubleshooting references for the 1.6.0 features.

### Ports (same 1.6.0, post-release)

- New lanes, each building and running the full 113-test suite: **Fabric 1.21.11**,
  **NeoForge 1.21.11**, **Fabric 26.1.2**, **Fabric + NeoForge 26.2**,
  **Fabric + NeoForge 26.3**, and **Fabric + NeoForge 26.4.1 (beta)**. The original
  fourteen lanes are unchanged; no config, command or behaviour changes ride along.
- 1.21.11 and 26.x command generation follows the renamed vanilla API
  (`ResourceKey#identifier()`, `CommandSourceStack#permissions()` with
  `PermissionLevel.byId(4)`); the 26.x Fabric lanes build against the unobfuscated
  Minecraft jars (`com.mojang:minecraft`, no mappings, Loom
  `net.fabricmc.fabric-loom`, Java 25).
- NeoForge 26.2+ initially failed in NeoForm's vanilla recompile
  (`HolderSet$1` weaker-access error). Bumping the 26.x NeoForge lanes to
  ModDevGradle **2.0.152** fixes it; 1.21.11 and 26.1.2 keep 2.0.140.
- Region-cache eviction on the new lanes is best-effort reflection (no mixins/ATs);
  a restart after a real trim is always safe and is recommended where the internal
  layout differs.

## [1.5.0] — 2026-12-31

Dimension exclusion and a TOML configuration. Trimmy 1.4.0 had no way to skip a
dimension: the config only held `inhabitedTimeTicks` and `confirmTimeoutSeconds`,
so a trim that targeted a personal or per-player dimension (compact machines,
pocket dimensions, per-player worlds) deleted player data.

### Added
- **Dimension denylist** — `deniedDimensions` in the config lists dimension ids that
  are never trimmed. A trim that targets one is refused with a clear message before
  anything runs, and nothing is deleted.
- **Automatic personal-dimension skip** — dimensions that look like compact
  machines, pocket dimensions, per-player worlds, or that carry a player UUID are
  skipped by default, even when they are not in the denylist. They are skipped even
  when listed in `allowedDimensions`.
- **Fail-closed classification** — Trimmy only trims a dimension it is confident is
  an ordinary world dimension. Anything it cannot classify is skipped with the
  reason `unknown_dimension`. The three vanilla dimensions and any dimension in
  `allowedDimensions` are always trimmable.
- **`allowedDimensions`** — explicitly permits dimensions Trimmy cannot recognise.
- **`allowUnknownDimensions`** — opt-in switch to trim unrecognised dimensions.
  Defaults to `false`; not recommended.
- **Skipped-dimension reporting** — `/trimmy status` and `/trimmy trim` list every
  skipped dimension and why:
  `TRIMMY_STATUS ... trimmable=<n> skipped=<n>`,
  `TRIMMY_SKIPPED_DIMENSION world=<id> reason=<label> detail=<text>` and
  `TRIMMY_SKIPPED_DIMENSIONS count=<n> skipped=<summary>`.
  Reason labels are `denied_by_config`, `personal_dimension`, `unknown_dimension`
  and `config_error`.
- **Confirmation re-check** — `/trimmy confirm` re-runs the dimension policy, so
  denying a dimension after the request was created stops the trim.
- **Fail-closed config** — a config file that cannot be parsed falls back to
  defaults and refuses every dimension until the file is fixed.
- **TOML configuration** — the config file is now `trimmy.toml` (TOML) instead of
  `trimmy.json`. A dependency-free TOML parser (`data.Toml`) ships in the shared
  core, so no third-party library is required at runtime.
- **Legacy JSON migration** — an existing `trimmy.json` is read once and its
  `inhabitedTimeTicks` and `confirmTimeoutSeconds` are migrated into the TOML file.
  The JSON file is never written again.
- 83 unit tests per lane (was 50), covering the TOML parser, the denylist, the
  personal-dimension classifier, the fail-closed config path, and the proof that a
  denied dimension and a personal dimension are both refused/skipped with zero
  deletions and an unchanged region file.

### Changed
- Version bumped to 1.5.0 across all lanes; the fourteen-lane CI matrix and the
  fourteen-asset release workflow are unchanged.
- `/trimmy reload` now also reports `deniedDimensions`, `allowedDimensions` and
  `allowUnknownDimensions`, and warns when the config could not be parsed.

### Unchanged
- Claim detection stays fail-closed: if any claim source cannot be read the trim
  aborts and nothing is deleted.
- Claimed chunks are never deleted, in either mode.
- The inhabited threshold, the `unclaimed` mode, the dry-run/confirm workflow and
  the one-dimension-at-a-time rule for real trims are unchanged.
- `all` is still dry-run only.

## [1.4.0] — 2026-12-31

Explicit unclaimed-only trim mode. Previously Trimmy could only delete chunks by
inhabited time, skipping claimed chunks; a very large inhabited threshold was the
usual workaround for "delete everything unclaimed", but that also deleted long
inhabited unclaimed player builds.

### Added
- **`unclaimed` trim mode** (`/trimmy trim <dim> <shape> <cx> <cz> <rx> <rz> unclaimed
  [...]`): deletes every chunk in the selection that no claim provider protects.
  It is opt-in and additive — without the `unclaimed` token the inhabited-time
  behaviour is byte-for-byte unchanged.
- **Combinable with the inhabited threshold**: `unclaimed inhabited=6000` (or a bare
  `6000` token) deletes only unclaimed chunks whose `InhabitedTime` is at or below the
  bound. Without an explicit bound, no inhabited limit applies and every unclaimed
  chunk in the selection is eligible.
- **Dry-run count split**: the scan/result lines now report `unclaimed_eligible`
  alongside `skipped_claimed` and `kept_inhabited`, per dimension, so the claimed
  versus unclaimed-eligible split is visible before anything is deleted.
- **New report fields**: `mode=inhabited|unclaimed` and `inhabited_bound=<ticks>|none`
  on `TRIMMY_SCAN`, `TRIMMY_SCAN_TOTAL` and `TRIMMY_RESULT`.
- **Explicit confirm warning**: a real (non-dry-run) unclaimed trim without an
  inhabited bound prints a warning that unclaimed inhabited builds are included before
  the `/trimmy confirm` prompt; the confirmation flow itself is unchanged.
- 50 unit tests per lane (was 37), covering unclaimed parsing, bounded and unbounded
  unclaimed selection, the dry-run count split, the claim-protection guarantee
  and the fail-closed behaviour when a claim source cannot be read.

### Changed
- Version bumped to 1.4.0 across all lanes; the fourteen-lane CI matrix and the
  fourteen-asset release workflow are unchanged.

### Unchanged
- Claim detection stays fail-closed: if any claim source cannot be read the trim
  aborts and nothing is deleted.
- Claimed chunks are never deleted, in either mode.
- Inhabited-only mode keeps its previous selection and reporting semantics.

## [1.3.0] — 2026-12-24

Pre-1.18 coverage: Minecraft 1.16.5 and 1.17.1 lanes (Fabric + Forge).

### Added
- **1.16.5 lane** (`trimmy-1.16.5-fabric-forge`): Fabric loader 0.15.11 /
  Fabric API 0.42.0+1.16, Forge 1.16.5-36.2.42, compiled for Java 11.
- **1.17.1 lane** (`trimmy-1.17.1-fabric-forge`): Fabric loader 0.19.2 /
  Fabric API 0.46.1+1.17, Forge 1.17.1-37.1.1, Java 17.
- **Pre-1.18 chunk NBT support**: `InhabitedTime` is read from the root `Level`
  compound when no top-level field exists; added `NbtReaderTest` coverage (37 tests
  per lane).
- Optional logging facade (`TrimmyLog`) uses slf4j when present and falls back to
  `java.util.logging` for 1.16.5 server environments without slf4j.
- 14-lane CI matrix and 14-asset release workflow (includes the four new jars and
  `trimmy-paper-1.3.0.jar`).
- Pre-1.18 lanes use a no-op region-cache handler: restart the server immediately
  after a real trim (documented safety procedure).

## [1.2.0] — 2026-12-24

Broader server coverage: Paper/Spigot plugin lane, Cadmus and GriefPrevention claim
protection, force-loaded chunk protection, and `claims.json` support.

### Added
- **Paper/Spigot plugin lane** `trimmy-paper/` (`trimmy-paper-1.2.0.jar`) sharing
  the pure core: `/trimmy` commands, `plugins/Trimmy/trimmy.json`, same
  `TRIMMY_*` markers, GriefPrevention flat-file claim reader (`griefprevention`),
  optional generic `plugins/Trimmy/claims.json` reader (`claimsfile`).
- **Cadmus claim provider** (`cadmus`): Cadmus 1.x `p:`/`t:`/`a:` long-array and
  legacy compound layouts, and Cadmus 2.x provider→team→long-array layout.
- **Force-loaded chunk provider** (`forceload`): protects vanilla `/forceload` and
  Forge/NeoForge forced chunks from `<dimension>/data/chunks.dat`.
- **GriefPrevention provider** (`griefprevention`) for the Paper plugin.
- Ten-lane CI matrix and ten-asset release workflow (`SHA256SUMS`), including
  `trimmy-paper-1.2.0.jar`.
- Quilt compatibility note: use the Fabric jar with Quilted Fabric API.
- 36 unit tests per lane (Cadmus, force-loaded chunks, GriefPrevention coverage).

### Documentation
- Expanded repository documentation (`docs/`), contribution/security/support
  policies, issue and pull-request templates, editor/git attributes.
- Added CurseForge/Modrinth publishing checklist and CurseForge submission kit.

## [1.1.0] — 2026-12-24

VSU-style multi-lane release: all nine Minecraft/loader cells build and test in CI.

### Added
- Version lanes under one repository (shared core + per-version projects):
  - 1.18.2: Fabric + Forge
  - 1.19.2: Fabric + Forge
  - 1.20.1: Fabric + Forge
  - 1.21.1: Fabric + NeoForge
  - 26.1.2: NeoForge (standalone ModDevGradle/Java 25 lane)
- Loader entrypoints/commands/region-cache handlers per lane:
  - Forge access transformers for 1.18.2–1.20.1 SRG region-cache fields.
  - NeoForge 1.21.1 access transformers for official-named fields.
  - Fabric Mixin accessor mixins for all Fabric lanes.
  - NeoForge 26.1.2 best-effort reflection eviction.
- `scripts/generate-lanes.py` lane generator and shared canonical source under
  `shared/`.
- Nine-lane GitHub Actions build/test matrix and tag-triggered nine-asset release
  workflow with `SHA256SUMS`.
- Original dependency-free JSON parser (`data.Json`) replacing Gson usage for config
  and Flan claim files; Trimmy now shades no third-party libraries on any lane.

### Changed
- `TrimmyConfig` and `FlanClaims` use `network.vonix.trimmy.data.Json` (no Gson).
- Version bumped to `1.1.0` across all lanes; jar names
  `trimmy-<mc>-<loader>-1.1.0.jar`.
- `WorldTarget` computes dimension folders without version-specific
  `DimensionType` helpers and delegates cache eviction to the lane's
  `RegionCacheHandler`.

## [1.0.0] — 2026-12-23

First public CurseForge release (Forge 1.18.2, server-side only, MIT).

- Clean-room codebase: all NBT/region parsing and claim readers are original Trimmy
  implementations; no code copied from Chunky, MCA Selector, Flan, Open Parties and
  Claims, FTB Chunks/ClaimChunk, or any other mod.
- Inhabited-time trim filter (default `<= 6000` ticks, configurable), scan-only dry-run
  with `TRIMMY_SCAN`/`TRIMMY_SCAN_TOTAL` output, confirmation flow with
  `TRIMMY_RESULT`, chunk-aligned square/circle shapes.
- Claim protection for Flan 1.11.x, Open Parties and Claims, FTB Chunks 1.18.x and
  ClaimChunk; fail-closed on malformed claim data.
- Region-level trimming with POI/entity cleanup, `.mcc` deletion, whole-region removal
  and server region-cache eviction.
- Verified by 28 unit tests on GitHub Actions and a live Forge 1.18.2 server smoke test
  (dry-run == real trim counts; out-of-spawn deletions persist across restarts).

## [0.1.1] — 2026-12-23

Clean-room release for public distribution (CurseForge-ready).

### Changed
- Replaced the NBT/region-file reader with an original Trimmy implementation
  (`network.vonix.trimmy.data.NbtReader`, `network.vonix.trimmy.region.RegionFileReader`)
  so the mod contains no copied third-party source code.
- Relicensed Trimmy under MIT.

### Added
- `NbtReaderTest` covering streaming `InhabitedTime` extraction, full NBT parsing,
  truncation and invalid-root handling.

## [0.1.0] — 2026-12-23

Initial Vonix House release (Forge 1.18.2, server-side only).

### Added
- Standalone mod `Trimmy` (`trimmy`) with `/trimmy` command tree (`status`, `trim`,
  `confirm`, `cancel`, `reload`).
- Inhabited-time trim filter: deletes chunks with `InhabitedTime <= 6000` ticks by
  default; configurable via `config/trimmy.json` (`inhabitedTimeTicks`) and command
  tokens (`6000`, `inhabited=6000`, `inhabited=min..max`, `s/m/h/d` suffixes).
- Claim protection with direct on-disk readers for:
  - Flan 1.11.x (`<dimension>/data/claims/*.json`, subclaims, `!AdminClaims.json`)
  - Open Parties and Claims (`<world>/data/openpartiesandclaims/player-claims/*.nbt`)
  - FTB Chunks 1.18.x (`<world>/ftbchunks/*.snbt`)
  - ClaimChunk (`<world>/data/claimchunk.dat`)
  All providers fail closed on malformed data; claimed chunks are never deleted.
- Scan-only `dry-run` mode with per-dimension and total `TRIMMY_SCAN` /
  `TRIMMY_SCAN_TOTAL` machine-readable output plus human summary; verified to leave
  region files byte-identical.
- Chunky-inspired chunk-aligned shapes (`square`, `circle`) and confirmation prompt
  with `/trimmy confirm` / `/trimmy cancel`.
- Region-level trim: zero header entries, clean POI/entities entries, delete external
  `.mcc` files, remove whole region + POI + entities files when all chunks qualify;
  unreadable regions skipped fail-safe.
- Server region-cache eviction via access transformer after real trim.
- Unit tests for trim options, region trim engine, Flan, OPAC, FTB Chunks, ClaimChunk
  and SNBT parsing.
- Server-only metadata `displayTest = "IGNORE_SERVER_VERSION"`; clients do not need
  the mod.
