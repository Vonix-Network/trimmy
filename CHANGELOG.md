# Changelog

All notable changes to Trimmy are documented here. Versioning follows semver.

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
