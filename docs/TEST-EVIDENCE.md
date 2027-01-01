# Test evidence — Trimmy 1.5.0 (14-lane matrix)

> Historical records for earlier releases are kept below in the "Earlier releases"
> sections; the current release is 1.5.0.

## Automated tests (GitHub Actions)

Workflows: `.github/workflows/build.yml` (14-lane matrix on every push/PR) and
`.github/workflows/release.yml` (tag-triggered 14-asset release).

All **fourteen lanes** build and pass **83 unit tests** each (the shared suite under
`shared/test/java/network/vonix/trimmy/`, JUnit 4.13.2):

| MC | Loader | JDK | Lane directory | Result |
| --- | --- | --- | --- | --- |
| 1.16.5 | Fabric | 17 (target 11) | `trimmy-1.16.5-fabric-forge` | PASS |
| 1.16.5 | Forge | 17 (target 11) | `trimmy-1.16.5-fabric-forge` | PASS |
| 1.17.1 | Fabric | 17 | `trimmy-1.17.1-fabric-forge` | PASS |
| 1.17.1 | Forge | 17 | `trimmy-1.17.1-fabric-forge` | PASS |
| 1.18.2 | Fabric | 17 | `trimmy-1.18.2-fabric-forge` | PASS |
| 1.18.2 | Forge | 17 | `trimmy-1.18.2-fabric-forge` | PASS |
| 1.19.2 | Fabric | 17 | `trimmy-1.19.2-fabric-forge` | PASS |
| 1.19.2 | Forge | 17 | `trimmy-1.19.2-fabric-forge` | PASS |
| 1.20.1 | Fabric | 17 | `trimmy-1.20.1-fabric-forge` | PASS |
| 1.20.1 | Forge | 17 | `trimmy-1.20.1-fabric-forge` | PASS |
| 1.21.1 | Fabric | 21 | `trimmy-1.21.1-fabric-neoforge` | PASS |
| 1.21.1 | NeoForge | 21 | `trimmy-1.21.1-fabric-neoforge` | PASS |
| 26.1.2 | NeoForge | 25 | `trimmy-26.1.2-neoforge` | PASS |
| Paper/Spigot | Plugin | 17 | `trimmy-paper` | PASS (`trimmy-paper-1.5.0.jar`) |

Each lane uploads its release jar (`trimmy-<mc>-<loader>-1.5.0.jar`; paper lane
`trimmy-paper-1.5.0.jar`); verified metadata: Forge/NeoForge `license="MIT"`, `version="1.5.0"`,
`displayTest="IGNORE_SERVER_VERSION"`; Fabric `"id":"trimmy"`,
`"version":"1.5.0"`, `"license":"MIT"`, `"environment":"server"`. No nested `.jar`
entries in any lane.

### Unit test inventory (83 tests per lane)

50 pre-existing tests (unchanged from 1.4.0) plus 33 new ones:

- `DimensionPolicyTest` (new): the three vanilla dimensions are trimmable; a
  denied dimension is refused; the denylist matches with or without a namespace
  and ignores dashes/underscores; **an explicit allow entry cannot override
  personal-dimension detection**; an allowed dimension overrides the unknown
  classification; unknown dimensions are skipped unless explicitly allowed; the
  denylist wins over the allowlist; `allowUnknownDimensions` promotes unknown
  dimensions to trimmable.
- `DimensionGateProofTest` (new, zero-deletion proof): a dimension in
  `deniedDimensions` creates **no trim job**, the selection is empty, the skip is
  reported with reason `denied_by_config`, and the region file is **byte-identical
  before and after** with both chunks still present; a personal dimension behaves
  the same way with reason `personal_dimension`; the region fixture is verified to
  contain two real chunks before the gate runs, so the unchanged file is not
  merely an empty file.
- `TrimmyConfigTest` (new): `trimmy.toml` is created with defaults when absent;
  `deniedDimensions` and `allowedDimensions` are read from the TOML file; comments
  and blank lines are ignored; out-of-range values are clamped; the saved config
  round-trips through TOML; an unparseable config falls back to defaults, reports
  the error and refuses every dimension.
- `TrimOptionsTest` (11): default threshold 6000, `outside 6000 dry-run`,
  `inhabited=6000`, `inhabited=min..max`, `s/m/h/d` suffixes, invalid tokens,
  **unclaimed mode is opt-in and leaves the default unchanged**, **unclaimed without a
  bound disables the inhabited limit**, **unclaimed combines with an explicit bound**,
  **unclaimed accepts a bare tick bound**, **unclaimed is order-independent**, and
  **unclaimed rejects two bounds**.
- `TrimJobTest` (14): dry-run leaves region bytes unchanged, inhabited filtering
  plus claim skip, POI cleanup on partial trim, whole-region + POI deletion,
  boundary `6000` deleted / `6001` kept, external `.mcc` accounting/deletion,
  corrupt region skipped fail-safe, **unpadded final region sector accepted**
  (regression test for non-4KiB-aligned live region files),
  **unclaimed mode without a bound deletes long-inhabited unclaimed chunks while
  claimed chunks survive**, **unclaimed mode with a bound keeps chunks above the
  bound**, **unclaimed dry-run reports the claimed/unclaimed split and changes
  nothing**, **unclaimed mode still honours the shape side**, **inhabited mode
  still requires a filter**, **unclaimed mode fails closed when a claim source
  cannot be read**, and **unclaimed mode never deletes a claimed chunk even when
  unbounded**.
- `FlanClaimsTest` (3): subclaims, `!AdminClaims.json`, negative coordinates,
  missing dir, malformed JSON fails closed (original `data.Json` parser).
- `OpenPartiesClaimsTest` (4): OPAC `player-claims/*.nbt` layout, gzip files,
  missing dir, malformed file fails closed, combined claim index.
- `FtbChunksClaimsTest` (3): team `.snbt` per-dimension claims (quoted keys,
  whitespace-separated lists), missing dir, malformed SNBT / bad coordinate
  fails closed.
- `ClaimChunkClaimsTest` (2): binary `claimchunk.dat` version 100 with UUID and
  dimension tables, negative block coordinates, multi-dimension filtering,
  missing file empty, bad version / truncated file fails closed.
- `SnbtParserTest` (3): compounds, lists, numbers with suffixes, typed arrays,
  quoted strings, trailing-content rejection.
- `NbtReaderTest` (3): streaming root-long extraction / full tree parse, pre-1.18
  nested `Level.InhabitedTime`, truncated and invalid-root data fails closed.
- `CadmusClaimsTest` (3): Cadmus 1.x `p:/t:/a:` long-array + legacy compound, 2.x
  provider→team layout, negative chunk coords, missing empty, malformed fails closed.
- `ForcedChunksClaimsTest` (2): `data/chunks.dat` `data.Forced` + direct `Forced`
  layouts, negative chunk coords, missing empty, malformed fails closed.
- `GriefPreventionClaimsTest` (2): `ClaimData/*.yml` boundaries, quoted keys,
  negative coords, world filtering, missing dir empty, malformed fails closed.

## Dimension exclusion proof (1.5.0)

The zero-deletion guarantee is asserted by `DimensionGateProofTest` in every lane.
For each of a **denied** dimension (`minecraft:overworld` in `deniedDimensions`)
and a **personal** dimension (`compactmachines:player_machine`):

- the dimension policy returns `DENIED_BY_CONFIG` / `PERSONAL_DIMENSION`;
- the gate creates **0 trim jobs** — no claim data is read, no region file is
  scanned, no confirmation is created;
- the region file is **byte-identical** before and after, and still contains both
  chunks the fixture wrote.

The fixture is verified to hold two real chunks *before* the gate runs
(`regionReaderConfirmsChunksExistBeforeTheGateRuns`), so "unchanged" cannot be
satisfied by an empty or malformed file.

### Published-jar proof (v1.5.0)

Run against the **published** `trimmy-1.18.2-forge-1.5.0.jar` from the v1.5.0
GitHub release (classes extracted from the jar, not the working tree):

```text
OK denied: the_end -> denied_by_config
OK denied: the_end (no namespace) -> denied_by_config
OK denied: the-end (dash) -> denied_by_config
OK denied: overworld still ok -> allowed
OK personal: compactmachines -> personal_dimension
OK personal: pocket -> personal_dimension
OK personal: per-player -> personal_dimension
OK personal beats allowed -> personal_dimension
OK unknown: custom -> unknown_dimension
OK unknown allowed -> allowed
OK unknown with allowUnknownDimensions -> allowed
OK broken config: overworld -> config_error
OK broken config: the_end -> config_error
accept overworld=true
accept the_end=false
accept compactmachines=false
selection allowed=1 skipped=2 empty=false
summary=2 skipped (denied_by_config, personal_dimension)
  skipped minecraft:the_end reason=denied_by_config decision=DENIED_BY_CONFIG
  skipped compactmachines:player_machine reason=personal_dimension decision=PERSONAL_DIMENSION
ALL DIMENSION PROOFS PASSED
```

The published jar's `TrimmyCommand` class contains the `TRIMMY_SKIPPED_DIMENSION`,
`TRIMMY_SKIPPED_DIMENSIONS`, `trimmable=`, `skipped=` and `reason=` output
markers, and its `TrimmyConfig` class references `trimmy.toml`, `trimmy.json`
(migration source), `deniedDimensions`, `allowedDimensions` and
`allowUnknownDimensions`.

## Earlier releases

### Unclaimed mode dry-run proof (1.4.0)

Run against the **published** `trimmy-1.18.2-forge-1.4.0.jar` from the v1.4.0 GitHub
release (classes extracted from the jar, not the working tree), on a synthetic world
with one Flan claim:

| Chunk | InhabitedTime | Claimed |
|---|---|---|
| (0,0) | 10 | no — inside the shape, not a candidate |
| (1,0) | 100 | no |
| (2,0) | 7000 | no — a long-inhabited unclaimed build |
| (3,0) | 500 | no |
| (4,0) | 50 | **yes** (Flan `PosxXzZY [64,79,0,15]`) |

Shape `square 0 0 0 0` selects chunk (0,0); `outside` makes every other chunk a
candidate.

```text
TRIMMY_SCAN world=minecraft:overworld chunks=3 kept_inhabited=0 skipped_claimed=1 unclaimed_eligible=3 mode=unclaimed inhabited_bound=none
TRIMMY_SCAN world=minecraft:overworld chunks=2 kept_inhabited=1 skipped_claimed=1 unclaimed_eligible=2 mode=unclaimed inhabited_bound=6000
TRIMMY_SCAN world=minecraft:overworld chunks=2 kept_inhabited=1 skipped_claimed=1 unclaimed_eligible=2 mode=inhabited inhabited_bound=6000
region bytes after dry-runs: 28672 (unchanged)
```

Reading the three lines:

- **Unbounded unclaimed** deletes 3 chunks — including chunk (2,0), the
  long-inhabited unclaimed build that a large inhabited threshold would also have
  removed, but now for the explicit reason that nothing claims it. Chunk (4,0) is
  skipped as claimed. `kept_inhabited=0` because no inhabited bound applies.
- **Unclaimed with `inhabited=6000`** deletes 2 chunks and keeps chunk (2,0) as
  `kept_inhabited=1`. The bound is honoured.
- **Default inhabited mode** is byte-for-byte identical to the bounded unclaimed
  result, confirming the default behaviour is unchanged.

The dry runs left the region file at 28,672 bytes, unchanged — dry-run writes
nothing. The claimed chunk survived in every mode.

## Live Forge 1.18.2 server smoke test (1.3.0)

Server: Forge 1.18.2-40.2.17, Java 17, lane jar
`trimmy-1.18.2-forge-1.3.0.jar`, fresh vanilla 1.18.2 test world (`world/`) with
2,025 spawn chunks across 4 regions and two synthetic out-of-spawn regions
(`r.50.50`, `r.51.50`):

- spawn chunk (1,1): Flan JSON claim
- spawn chunk (2,1): OPAC `.nbt` claim
- spawn chunk (3,1): `InhabitedTime = 7000` (kept)
- spawn chunk (4,1): `InhabitedTime = 6000` (boundary, deleted)
- `r.50.50` slots 0..7 = chunks (1600..1607, 1600): slot0 low/unclaimed delete;
  slot1 Flan keep; slot2 OPAC keep; slot3 FTB Chunks `.snbt` keep; slot4 ClaimChunk
  `.dat` keep; slot5 inhabited 7000 keep; slot6 inhabited 6000 boundary delete;
  slot7 inhabited 100 delete
- `r.51.50`: two low-inhabited unclaimed chunks (whole region delete)

Commands:

```
save-all flush
save-off
trimmy status
trimmy trim all square 0 0 0 0 outside 6000 dry-run
trimmy trim minecraft:overworld square 0 0 0 0 outside 6000
trimmy confirm
```

Observed (1.3.0 final run):

- `TRIMMY_STATUS worlds=3 threshold_ticks=6000`
- `TRIMMY_CLAIMS world=minecraft:overworld flan=2 opac=2 ftbchunks=1
  claimchunk=1 cadmus=0 forceload=0 total=6`
- Dry-run hashes unchanged (`DRY_RUN_UNCHANGED=True`):
  - `TRIMMY_SCAN world=minecraft:overworld chunks=2026
    estimated_bytes=11166493 reclaimable_bytes=8401693 regions_scanned=6
    whole_regions=4 kept_inhabited=2 skipped_claimed=6 skipped_regions=0
    threshold_ticks=6000 elapsed_s=0.719`
  - `TRIMMY_SCAN_TOTAL dimensions=3 chunks=2026 estimated_bytes=11166493
    reclaimable_bytes=8401693 kept_inhabited=2 skipped_claimed=6
    skipped_regions=0 threshold_ticks=6000 elapsed_s=0.777`
- Trim: `Deleted 2026 chunks from minecraft:overworld in 0.519 seconds.`;
  `TRIMMY_RESULT world=minecraft:overworld deleted_chunks=2026
  estimated_bytes=11166493 reclaimable_bytes=8401693 regions_scanned=6
  whole_regions=4 kept_inhabited=2 skipped_claimed=6 skipped_regions=0
  threshold_ticks=6000 elapsed_s=0.519` (matches dry-run exactly).
- Immediately after trim: `r.0.0.mca=4` (kept shape (0,0), Flan (1,1), OPAC (2,1),
  high (3,1)), `r.50.50.mca=5` (kept Flan 1601, OPAC 1602, FTB 1603, ClaimChunk
  1604, high 1605; deleted 1600/1606/1607), `r.51.50.mca` gone.
- After server stop: out-of-spawn `r.50.50.mca` still 5 chunks,
  `r.51.50.mca` absent; spawn regions saved loaded chunks (400/409/414/438).
- After second full restart: out-of-spawn `r.50.50.mca` stayed at 5 chunks (same
  kept/deleted set); `r.51.50.mca` stayed absent. Spawn-area chunks were
  restored/regenerated by vanilla 1.18.2 spawn loading (expected).

Note: vanilla 1.18.2 spawn-loads a ~45x45 chunk area and regenerates missing
chunks there on restart; out-of-spawn trimmed regions stay deleted. The 1.3.0 live
test also caught and fixed a validation bug with unpadded final region sectors
(region files whose last sector is not 4 KiB padded while the server is running);
subsequent runs report 0 skipped regions.

## Other lanes

The other thirteen lanes are CI-built and unit-tested with the shared suite but have
not yet been live-server smoke-tested; 1.16.5/1.17.1 lanes use a no-op region-cache
handler and require an immediate restart after real trims. This is stated in README/docs; per-lane live
verification is tracked in `docs/ROADMAP.md`.
