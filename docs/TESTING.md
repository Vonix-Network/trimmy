# Testing

Trimmy is tested at three levels: the shared 113-test unit suite on every lane,
GitHub Actions building/testing all fourteen Minecraft/loader lanes, and a live dedicated
Forge 1.18.2 server smoke test on a synthetic world containing all four claim
provider formats. Recorded evidence for the current release is in
[TEST-EVIDENCE.md](TEST-EVIDENCE.md).

## Automated tests (CI)

Workflow: `.github/workflows/build.yml` (build/test) and
`.github/workflows/release.yml` (tag-triggered fourteen-asset release).

Fourteen matrix cells:

| MC | Loader | JDK | Gradle task (in lane dir) |
| --- | --- | --- | --- |
| 1.16.5 | Fabric | 17 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.16.5 | Forge | 17 | `./gradlew --no-daemon :common:test :forge:build` |
| 1.17.1 | Fabric | 17 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.17.1 | Forge | 17 | `./gradlew --no-daemon :common:test :forge:build` |
| 1.18.2 | Fabric | 17 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.18.2 | Forge | 17 | `./gradlew --no-daemon :common:test :forge:build` |
| 1.19.2 | Fabric | 17 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.19.2 | Forge | 17 | `./gradlew --no-daemon :common:test :forge:build` |
| 1.20.1 | Fabric | 17 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.20.1 | Forge | 17 | `./gradlew --no-daemon :common:test :forge:build` |
| 1.21.1 | Fabric | 21 | `./gradlew --no-daemon :common:test :fabric:build` |
| 1.21.1 | NeoForge | 21 | `./gradlew --no-daemon :common:test :neoforge:build` |
| 26.1.2 | NeoForge | 25 | `./gradlew --no-daemon test build` |
| Paper/Spigot | Plugin | 17 | `./gradlew --no-daemon test build` (`trimmy-paper/`) |

Also add the `trimmy-paper` lane (Gradle `test build`).

- **113 unit tests** pass per lane (JUnit 4.13.2; shared source under
  `shared/test/java/network/vonix/trimmy/trim/`).
- Each lane uploads its release jar (`trimmy-<mc>-<loader>-<version>.jar`) and test
  report; the build workflow fails if a lane fails or produces no jar.

### Unit test inventory

| Suite | Tests | Coverage |
| --- | --- | --- |
| `TrimOptionsTest` | 5 | Default threshold/outside/non-dry-run; `outside 6000 dry-run`; `inhabited=6000`; `inhabited=min..max`; `s/m/h/d` units; invalid/duplicate tokens rejected |
| `TrimJobTest` | 7 | Dry-run leaves region bytes unchanged; filtered + claimed deletions keep protected chunks; POI entry cleanup on partial trim; whole region + POI file deletion; boundary `6000` deleted / `6001` kept; external `.mcc` accounted and deleted; corrupt region skipped fail-safe; unpadded final region sector accepted |
| `FlanClaimsTest` | 3 | Subclaims + `!AdminClaims.json` + negative coordinates; missing directory empty; malformed JSON fails closed (uses original `data.Json` parser) |
| `OpenPartiesClaimsTest` | 4 | OPAC NBT multi-dimension fixtures with negative coords; gzip files; missing dir/empty + malformed file fails closed; combined `ClaimIndex` |
| `FtbChunksClaimsTest` | 3 | Team SNBT per-dimension claims (quoted/unquoted keys, whitespace-separated lists); missing dir + malformed SNBT fails closed; invalid coordinate fails closed |
| `ClaimChunkClaimsTest` | 2 | `claimchunk.dat` v100 parsing with UUID/dimension tables, negative block positions, multi-dimension filter; missing file empty, bad version/truncated fails closed |
| `SnbtParserTest` | 3 | Compounds/lists/numbers/typed arrays/quoted strings; trailing content rejected; typed long arrays |
| `NbtReaderTest` | 3 | Streaming root-long extraction + full NBT tree parse; pre-1.18 `Level.InhabitedTime`; truncated/invalid-root fails closed |
| `CadmusClaimsTest` | 3 | Cadmus 1.x `p:/t:/a:` long-array + legacy compound, 2.x provider→team layout, negative chunk coords, missing file empty, malformed fails closed |
| `ForcedChunksClaimsTest` | 2 | `data/chunks.dat` wrapped `data.Forced` + direct `Forced` layouts, negative chunk coords, missing file empty, malformed fails closed |
| `GriefPreventionClaimsTest` | 2 | `ClaimData/*.yml` boundaries (`world;x;y;z`), quoted keys, negative coords, world filtering, missing dir empty, malformed fails closed |

`TestWorlds` builds minimal Anvil region files (zlib NBT, POI/entity region files,
external `.mcc` chunks) in JUnit `TemporaryFolder`s so tests are hermetic.

## Live Forge 1.18.2 server smoke test

Performed on the 1.18.2 Forge lane jar on a local Forge `1.18.2-40.2.17` dedicated
server with Java 17 and only that Trimmy jar in `mods/`. See
[TEST-EVIDENCE.md](TEST-EVIDENCE.md) for the recorded 1.3.0 run:

### Fixture world

- Fresh vanilla 1.18.2 world: 2,025 spawn chunks across four regions (`r.0.0`,
  `r.0.-1`, `r.-1.0`, `r.-1.-1`).
- Two synthetic out-of-spawn regions:
  - `r.50.50.mca`: eight chunks `(1600..1607, 1600)`:
    - `(1600,1600)` inhabited 0, unclaimed → deleted
    - `(1601,1600)` Flan JSON claim → kept
    - `(1602,1600)` OPAC NBT claim → kept
    - `(1603,1600)` FTB Chunks SNBT claim → kept
    - `(1604,1600)` ClaimChunk `.dat` claim → kept
    - `(1605,1600)` inhabited `7000` → kept
    - `(1606,1600)` inhabited `6000` boundary → deleted
    - `(1607,1600)` inhabited `100` → deleted
  - `r.51.50.mca`: two low-inhabited chunks, no claims → whole region deleted.
- Spawn claims/high-values: Flan claim `(1,1)`, OPAC claim `(2,1)`, chunk `(3,1)`
  inhabited `7000`, chunk `(4,1)` inhabited `6000` boundary.

### Procedure

```text
save-all flush
save-off
trimmy status
trimmy trim all square 0 0 0 0 outside 6000 dry-run
trimmy trim minecraft:overworld square 0 0 0 0 outside 6000
trimmy confirm
```

Expected key results (recorded in TEST-EVIDENCE): `TRIMMY_CLAIMS` total 6 (flan=2,
opac=2, ftbchunks=1, claimchunk=1); dry-run and trim both report 2,026 chunks,
estimated_bytes=11166493, reclaimable_bytes=8401693, 6 regions scanned, 4 whole
regions, 2 kept inhabited, 6 skipped claimed, 0 skipped regions;
`DRY_RUN_UNCHANGED=True`; out-of-spawn `r.50.50.mca` stays at 5 chunks across stop +
second restart; `r.51.50.mca` stays absent; spawn-area chunks are regenerated by
vanilla spawn loading (spawn recorded counts after stop: 400/409/414/438).

## Reproducing the local test

1. Install Forge 1.18.2-40.2.17 server + Java 17 in a temporary directory.
2. Place the CI-built `trimmy-1.18.2-forge-<version>.jar` in `mods/`.
3. Generate a fresh world (`eula=true`, server starts once, stop).
4. Patch/add claim fixtures and synthetic regions (see `docs/TEST-EVIDENCE.md` and
   the fixture logic above), or use the unit tests for offline coverage.
5. Start server, `save-all flush`, `save-off`, run status/dry-run/trim/confirm, stop,
   restart, and verify region headers/chunk presence as above.

## Per-lane live smoke test status

Only **1.18.2 Forge** has a recorded live dedicated-server run. The other mod lanes
(including 1.16.5/1.17.1) and the Paper/Spigot plugin are CI-built and unit-tested; live claim-format/runtime
verification is tracked in [ROADMAP.md](ROADMAP.md). Before a real trim on any lane,
run `trimmy status` and a dry-run on the target server.

## Provenance verification

To confirm there is no copied third-party code:

- Compare source files against upstream repositories by normalizing packages/imports
  and whitespace; no Trimmy file matches a Chunky/upstream file.
- Check each built jar for nested jars and unexpected package prefixes:

```bash
JAR=trimmy-1.18.2-forge-1.6.0.jar
unzip -Z1 "$JAR" | grep -cE '\.jar$'                                   # expect 0
unzip -Z1 "$JAR" | grep -E '^(org/popcraft|com/google|org/apache|org/slf4j)' # expect no matches
```

Trimmy has **no shaded third-party libraries** on any lane: config/Flan JSON uses
the original `data.Json` parser; NBT/SNBT/region parsing are original Trimmy code;
Fabric API/loader and Minecraft/loader APIs are runtime-provided, not bundled.

## Release artifact verification

For each release:

1. Confirm the fourteen-lane `Build and Test Trimmy` run for the release commit is green,
   or the tag-triggered `Release Trimmy` workflow completed successfully.
2. Download artifacts for all fourteen lanes and compare each SHA256 with the uploaded
   release asset and `SHA256SUMS`.
3. Inspect metadata inside each release jar:

```bash
unzip -p trimmy-1.18.2-forge-1.6.0.jar META-INF/mods.toml | grep -E 'version|license|displayTest'
unzip -p trimmy-1.21.1-neoforge-1.6.0.jar META-INF/neoforge.mods.toml | grep -E 'version|license|displayTest'
unzip -p trimmy-26.1.2-neoforge-1.6.0.jar META-INF/neoforge.mods.toml | grep -E 'version|license|displayTest'
unzip -p trimmy-1.18.2-fabric-1.6.0.jar fabric.mod.json | grep -E '"id"|"version"|"license"|"environment"'
```

4. Confirm the tag commit equals the CI run head SHA.

## Adding tests

- Put pure-Java tests in `shared/test/java/network/vonix/trimmy/trim/` and run
  `python3 scripts/generate-lanes.py` so every lane gets them.
- For claim providers: include missing-directory (empty), malformed/truncated
  (fail-closed), positive/negative coordinates, multi-dimension filtering, and a
  realistic fixture in the provider's actual format.
- For trim changes: assert dry-run byte identity, exact counters, kept/claimed/
  high-inhabited preservation, POI/entity/`.mcc` cleanup, whole-region deletion,
  and corrupt-region skip.
- CI must pass all fourteen lanes before merge/release.
