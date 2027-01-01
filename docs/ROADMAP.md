# Roadmap

Trimmy 1.6.0 ships ten CI-tested lanes: all nine VSU-style mod cells plus a
Paper/Spigot plugin lane sharing the same pure core.

## Loader / version matrix

| Platform | Versions | Status |
| --- | --- | --- |
| Forge | 1.16.5, 1.17.1, 1.18.2, 1.19.2, 1.20.1 | **Shipped 1.6.0**; 1.18.2 smoke-tested live |
| Fabric | 1.16.5, 1.17.1, 1.18.2, 1.19.2, 1.20.1, 1.21.1 | **Shipped 1.6.0**; CI + unit tests |
| NeoForge | 1.21.1, 26.1.2 | **Shipped 1.6.0**; CI + unit tests |
| Paper / Spigot plugin | 1.18.2–1.21.x (Bukkit API 1.18.2) | **Shipped 1.6.0**; CI + unit tests, dry-run verify before real trim |
| Quilt | Same as Fabric lanes | **Supported** via Fabric jar + Quilted Fabric API |

## Completed in 1.6.0

- Performance: buffered chunk read-ahead in the region reader, region-level shape
  short-circuit (out-of-shape regions are never opened), unbounded unclaimed scans
  skip NBT decompression (4.6x measured), empty/short region files skipped without
  the 2.5 s retry loop, aggregated and capped scan warnings.
- `/trimmy cancel` safely stops a running job between regions.
- Scheduled automatic trims (`[schedule]`): interval, warning lead, dry-run default,
  player-count guard with 5-minute retry, optional dimension list.
- Pre-trim backup hook (`backupCommand`) with fail-closed abort and `/trimmy backup`.
- JSON trim reports/exports per run, by dimension, with skipped-dimension reasons.
- 113 unit tests per lane; claim protection stays fail-closed in every mode.

## Completed in 1.5.0

- Dimension exclusion: a configured `deniedDimensions` denylist, automatic skipping
  of personal/per-player dimensions (compact machines, pocket dimensions,
  per-player worlds), fail-closed handling of unrecognised dimensions, and
  skipped-dimension reporting in `/trimmy status` and `/trimmy trim`.
- TOML configuration (`trimmy.toml`), with the legacy `trimmy.json` migrated once.
- 83 unit tests per lane; claim protection stays fail-closed in every mode.

## Completed in 1.4.0

- Explicit `unclaimed` trim mode: opt-in token that deletes every chunk no claim
  provider protects, optionally still bounded by `inhabited=N`. Unbounded unclaimed
  trims warn before the confirm prompt; dry-run reports the claimed vs
  unclaimed-eligible split per dimension.
- 50 unit tests per lane; claim protection stays fail-closed in every mode.

## Completed in 1.3.0

- 1.16.5/1.17.1 Fabric + Forge lanes with pre-1.18 `Level.InhabitedTime` NBT
  support and a Java 11 target for 1.16.5 (no-op cache eviction; restart required).
- Paper/Spigot plugin lane sharing the shared core (`trimmy-paper-1.6.0.jar`).
- Cadmus claim reader (1.x + 2.x layouts).
- Force-loaded chunk protection (`data/chunks.dat`).
- GriefPrevention flat-file claim reader and optional `claims.json` generic claims
  (Paper plugin).
- Quilt compatibility (use the Fabric jar).

## Next lane expansion

- **1.20.2 / 1.20.4 / 1.20.6** and newer 1.21.x releases (Fabric/NeoForge/Forge) —
  generator entries, claim-store revalidation, loader-version matrix.
- **Forge 1.21.1** and **NeoForge 1.20.1** to fill remaining loader gaps.
- **Standalone offline CLI** (`trimmy --world <dir> --dry-run ...`) using the same
  core for hosts where installing a mod/plugin is not possible.
- **Live dedicated-server smoke tests** for each additional lane (dry-run == trim,
  claim preservation, out-of-spawn restart persistence); especially 1.16.5/1.17.1
  Forge/Fabric, 1.21.1 NeoForge/Fabric, 1.20.1 Forge/Fabric, and a Paper
  1.18.2/1.20.1 boot test.

## Claim-protection roadmap

- **Additional Paper/Spigot claim plugins:** Towny, Residence, Lands, RedProtect,
  WorldGuard (read-only on-disk readers with fail-closed tests; region overlap mapped
  to chunks).
- **GriefPrevention non-flat storage** (SQLite/H2/MySQL) or documented export path.
- Re-validate existing providers against newer versions:
  - Flan 1.12.x claim JSON path/schema and newer 1.20+/1.21 layouts.
  - Open Parties and Claims newer versions (`player-claims` NBT layout, server
    claims representation, anchors semantics).
  - FTB Chunks newer versions (SNBT path/layout/team files, 1.19.2+ format).
  - ClaimChunk newer versions (`claimchunk.dat` version/structure).
  - Cadmus 2.x versions beyond fixture schema.
- Optional custom claim provider extension/config for private claim stores.

## Feature candidates

Ideas, not commitments; all must preserve the fail-closed/dry-run-first contract:

- Region compaction (shrinking partially trimmed `.mca` files) or documented offline
  compaction workflow (MCA Selector).
- Additional filter criteria (last modified/status/data version) while keeping
  `InhabitedTime` the default.
- Safety filters: skip chunks containing entities/POI, keep-list of chunk coords.
- More shapes or coordinate unit suffixes.
- Bounded parallel region scanning (still one trim job at a time).
- Per-world config profiles for multi-world networks.
- Additional structured output for fleet automation (keep `TRIMMY_*` stable).

## Non-goals

- Client UI/map integration; Trimmy stays server-side.
- Claim management (creating/removing claims); Trimmy only reads claim stores.
- Telemetry, network calls, or remote services.
