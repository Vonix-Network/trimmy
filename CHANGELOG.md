# Changelog

All notable changes to Trimmy are documented here. Versioning follows semver.

## [Unreleased]

### Documentation
- Expanded repository documentation (`docs/`), contribution/security/support
  policies, issue and pull-request templates, editor/git attributes.
- Added CurseForge/Modrinth publishing checklist.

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
