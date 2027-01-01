# Development

## Toolchain matrix

Trimmy follows the VSU-style multi-lane layout: one Gradle project per Minecraft
version with shared `common/` code plus loader modules (`fabric/`, `forge/`, or
`neoforge/`), and a standalone NeoForge/ModDevGradle lane for 26.1.2.

| MC | Lane directory | Loaders | Java | Gradle | Loom / plugin | Loader versions |
| --- | --- | --- | --- | --- | --- | --- |
| 1.16.5 | `trimmy-1.16.5-fabric-forge` | Fabric, Forge | 11 (CI JDK 17) | 8.10.2 | Loom 1.7-SNAPSHOT | Fabric loader 0.15.11 / API 0.42.0+1.16; Forge 1.16.5-36.2.42 (no-op cache eviction) |
| 1.17.1 | `trimmy-1.17.1-fabric-forge` | Fabric, Forge | 17 | 8.10.2 | Loom 1.7-SNAPSHOT | Fabric loader 0.19.2 / API 0.46.1+1.17; Forge 1.17.1-37.1.1 (no-op cache eviction) |
| 1.18.2 | `trimmy-1.18.2-fabric-forge` | Fabric, Forge | 17 | 8.10.2 | Architectury Loom 1.7-SNAPSHOT | Fabric loader 0.19.2 / API 0.77.0+1.18.2; Forge 1.18.2-40.3.11 |
| 1.19.2 | `trimmy-1.19.2-fabric-forge` | Fabric, Forge | 17 | 8.10.2 | Loom 1.7-SNAPSHOT | Fabric loader 0.19.2 / API 0.77.0+1.19.2; Forge 1.19.2-43.5.1 |
| 1.20.1 | `trimmy-1.20.1-fabric-forge` | Fabric, Forge | 17 | 8.10.2 | Loom 1.7-SNAPSHOT | Fabric loader 0.19.2 / API 0.92.9+1.20.1; Forge 1.20.1-47.4.10 |
| 1.21.1 | `trimmy-1.21.1-fabric-neoforge` | Fabric, NeoForge | 21 | 8.14.3 | Loom 1.11-SNAPSHOT | Fabric loader 0.16.0 / API 0.116.10+1.21.1; NeoForge 21.1.215 |
| 26.1.2 | `trimmy-26.1.2-neoforge` | NeoForge | 25 | 9.2.0 | ModDevGradle 2.0.140 | NeoForge 26.1.2.93 |

Tests use JUnit 4.13.2 (`junit:junit`). License: MIT.

## Canonical source and lane generator

- **`shared/`** is the canonical source of truth for the loader-neutral core and
  the 113-test suite.
- **`scripts/generate-lanes.py`** regenerates all five lane directories from
  `shared/` plus templates in `scripts/templates/` and build/metadata templates:
  - common sources + tests copied into each lane
  - `TrimmyCommand.java` generated per MC version (Component/sendSuccess,
    permission predicate, dimension identifier API)
  - `WorldTarget.java` generated per MC version
  - loader entries, `RegionCacheHandler` implementations, mixins/ATs, metadata,
    Gradle wrapper/settings/build files
- After editing anything under `shared/` or templates, run:

  ```bash
  python3 scripts/generate-lanes.py
  python3 scripts/generate-paper.py
  ```

  Review the generated diff and commit generated lane changes with the shared
  change. Do not hand-edit generated copies without updating `shared/` or the
  generator (unless the change is lane-specific loader glue and is also encoded in
  the generator).

## Build and test

```bash
# 1.18.2 / 1.19.2 / 1.20.1 lanes:
cd trimmy-1.16.5-fabric-forge
./gradlew --no-daemon :common:test :fabric:build :forge:build
cd trimmy-1.17.1-fabric-forge
./gradlew --no-daemon :common:test :fabric:build :forge:build
cd trimmy-1.18.2-fabric-forge
./gradlew --no-daemon :common:test :fabric:build :forge:build
# outputs: fabric/build/libs/trimmy-1.18.2-fabric-<ver>.jar
#          forge/build/libs/trimmy-1.18.2-forge-<ver>.jar

cd trimmy-1.21.1-fabric-neoforge
./gradlew --no-daemon :common:test :fabric:build :neoforge:build

# 26.1.2 standalone lane:
cd trimmy-26.1.2-neoforge
./gradlew --no-daemon test build

# Paper/Spigot plugin lane:
cd trimmy-paper
./gradlew --no-daemon test build
```

Useful commands:

```bash
./gradlew --no-daemon :common:test     # shared unit tests only
./gradlew --no-daemon :fabric:build    # one loader module
./gradlew --no-daemon :forge:remapJar  # remapped jar only
```

> On a fresh machine the first Loom/ModDevGradle run downloads Minecraft/loader and
> runs mapping setup; it can take minutes. CI uses `gradle/actions/setup-gradle@v4`
> for caching. Builds and tests are expected to run in CI; keep local build checks
> light on shared hosts.

Outputs:

```text
<lane>/<loader>/build/libs/trimmy-<mc>-<loader>-<version>.jar           # release jar (Forge/Fabric/NeoForge 1.21.1)
<lane>/build/libs/trimmy-26.1.2-neoforge-<version>.jar                  # 26.1.2 release jar
*-sources.jar / *-dev-shadow.jar                                        # non-release artifacts (never upload)
```

## Project conventions

- **Original code only.** Trimmy is MIT-licensed clean-room code. Do not copy
  source code, comments, or assets from Chunky, MCA Selector, claim mods, or any
  other project. Learning an on-disk format (field names, paths, binary layout) and
  writing an independent parser is fine; copy-paste is not.
- **No third-party runtime libraries.** Use only the Java standard library,
  Minecraft/loader APIs, and (Fabric lanes) Fabric API. JSON parsing is the original
  `network.vonix.trimmy.data.Json`; NBT/region parsing is original Trimmy code. Do
  not add shaded/JiJ jars.
- **Server-side only.** No client code, packets, screens, or assets. Forge/NeoForge
  metadata keeps `displayTest = "IGNORE_SERVER_VERSION"`; Fabric uses
  `"environment": "server"`.
- **Fail-closed parsing.** Claim readers throw `IOException` on malformed data;
  region reader throws and TrimJob skips the region without writing. Never
  “best-effort” delete when claim data is unreadable.
- **Pure core.** `shared/main/java/.../{data,region,trim}` and `TrimmyConfig` must
  stay free of Minecraft imports. Only `platform/RegionCacheHandler` in shared
  references `ServerLevel`; loader glue lives in loader modules and generated
  `command/TrimmyCommand.java` / `platform/WorldTarget.java`.
- **Style:** Java 17-compatible source (also compiles on 21/25 lanes), 4-space
  indentation, `final` locals/parameters where practical, braces everywhere,
  English identifiers, no Lombok, reflection only for the 26.1.2 cache-eviction
  fallback (or genuinely needed loader glue).
- **Counters/bytes:** keep `TRIMMY_*` field names and semantics stable; scripts
  parse them. Document any new field in [COMMANDS.md](COMMANDS.md).

## Source map

See [ARCHITECTURE.md](ARCHITECTURE.md#repository-and-source-layout) for the full
lane/core layout and [COMMANDS.md](COMMANDS.md) for command/output contracts.

## Reusing this multi-lane scaffold for other House mods

The same layout scales to other Vonix House mods:

- Keep one loader-neutral `shared/` core + shared JUnit tests as the single source
  of truth; never fork logic per lane.
- Keep a generator script that copies `shared/` into each lane and writes only the
  thin loader glue (entrypoint, command registration, region-cache eviction, metadata).
  Trimmy's `scripts/generate-lanes.py` (mod lanes) and `scripts/generate-paper.py`
  (Paper plugin) are working references.
- Keep a standalone executable lane (`trimmy-paper`) that compiles only the pure
  core + a platform adapter (Bukkit here), so plugin servers are covered without a
  mod loader.
- Use one GitHub Actions matrix for all lanes and one tag-triggered release workflow
  producing one jar per lane plus `SHA256SUMS`.
- New Minecraft/loader lanes should be new generator entries, not hand-edited copies;
  shared claim/NBT/region providers live once in `shared/` so every lane (including
  Paper) gets them.

## Adding a claim provider

Implement in `shared/main/java/network/vonix/trimmy/trim/`, add tests under
`shared/test/java/...`, then regenerate lanes.

1. Implement `network.vonix.trimmy.trim.ChunkClaims`:

   ```java
   public final class MyClaims implements ChunkClaims {
       public static MyClaims load(Path worldDir, Path dimDir, String dimId) throws IOException { ... }
       @Override public boolean isClaimed(int chunkX, int chunkZ) { ... }
       @Override public String providerName() { return "myclaims"; }
       @Override public int claimCount() { return count; }
   }
   ```

2. Use a per-region `BitSet` map (`regionKey = (regionX << 32) | regionZ`, slot
   `(chunkX & 31) + (chunkZ & 31) * 32`) for fast lookup; parse files read-only from
   disk; detect gzip/NBT/SNBT/JSON variants as needed; throw `IOException` on
   malformed data.
3. Wire into `ClaimIndex.load(...)` inside its own try/catch with a provider-name
   prefix error; `providerSummary()`/status iterate `sources()` automatically.
4. Add tests for missing data, malformed/truncated data, negative coordinates,
   multi-dimension filtering, realistic fixtures, and a synthetic region fixture in
   `TrimJobTest` proving a claimed chunk is kept.
5. Update `docs/CLAIM-PROTECTION.md`, `docs/COMMANDS.md` (`TRIMMY_CLAIMS` fields),
   `README.md`, and `CHANGELOG.md`; regenerate lanes and run all lane CI.

## Porting to another loader or Minecraft version

1. Add an entry to `VERSIONS` in `scripts/generate-lanes.py` (MC version, loaders,
   Java release, Loom/Gradle versions, loader versions, metadata ranges, Fabric
   command callback style, pack format). For a new toolchain family (e.g. 26.x
   ModDevGradle), add a `generate_*` function analogous to
   `generate_neoforge_26_lane()`.
2. Verify `TrimmyCommand` template replacements cover API changes:
   - `CommandSourceStack.sendSuccess` (Component vs Supplier)
   - `Component.literal` vs `TextComponent` (1.18.2)
   - permission check API (pre-26 `hasPermission(4)`; 26 permission-set API)
   - dimension key identifier (`location()` vs `identifier()`)
   - world path API (`server.getWorldPath(LevelResource.ROOT)`)
3. Implement region-cache eviction for the lane:
   - Forge/NeoForge: access transformer field names (SRG for Forge ≤1.20.1;
     official names on NeoForge 1.21.1) or reflection fallback for new NeoForge.
   - Fabric: Mixin `@Accessor` interfaces + `trimmy.mixins.json`; verify Loom
     generates/remaps the mixin refmap.
4. Re-verify claim store paths/schemas for the target MC version and add real
   fixtures; add new claim providers (e.g. Cadmus for 1.19.4+) as needed.
5. Add a CI matrix cell in `.github/workflows/build.yml` and `release.yml` with the
   lane directory, JDK, Gradle task, and artifact selection pattern.
6. Run CI; download and inspect the jar metadata; run a live dedicated-server smoke
   test using [TESTING.md](TESTING.md) (including out-of-spawn persistence).

## Release checklist

1. Update version in:
   - `scripts/generate-lanes.py` (`VERSION`), then run the generator
   - `TrimmyCore.VERSION` in `shared/` (source of truth; generator copies)
   - `CHANGELOG.md` (new semver section)
   - docs release/matrix references (`README.md`, `docs/INDEX.md`,
     `docs/TEST-EVIDENCE.md`, `docs/PUBLISHING.md`)
2. Regenerate lanes, commit, push; wait for the **fourteen-lane** `Build and Test
   Trimmy` workflow to pass on the exact commit.
3. Download all fourteen CI artifacts; record SHA256 for each release jar:
   `trimmy-1.16.5-fabric`, `trimmy-1.16.5-forge`, `trimmy-1.17.1-fabric`,
   `trimmy-1.17.1-forge`, `trimmy-1.18.2-fabric`, `trimmy-1.18.2-forge`,
   `trimmy-1.19.2-fabric`, `trimmy-1.19.2-forge`, `trimmy-1.20.1-fabric`,
   `trimmy-1.20.1-forge`, `trimmy-1.21.1-fabric`, `trimmy-1.21.1-neoforge`,
   `trimmy-26.1.2-neoforge`, `trimmy-paper`.
4. Inspect metadata inside each jar (mods.toml/neoforge.mods.toml/fabric.mod.json
   version/license/server-only markers; `TrimmyCore.class` version string; zero
   nested `.jar` entries; no unexpected package prefixes).
5. Optionally run the live Forge 1.18.2 smoke test with the exact lane jar.
6. Tag `v<version>` at the release commit and push the tag. The tag-triggered
   `Release Trimmy` workflow builds all fourteen lanes from the tag, selects one jar per
   lane (including `trimmy-paper-1.6.0.jar`), publishes the GitHub release with ten
   assets + `SHA256SUMS`.
7. Read back the release remotely: confirm fourteen assets, compare each asset SHA256
   with the CI artifact and with `SHA256SUMS`; confirm tag commit == release target.
8. For CurseForge/Modrinth: upload the matching lane jars to the project with Game
   Versions 1.18.2/1.19.2/1.20.1/1.21.1/26.1.2 and loaders Forge/Fabric/NeoForge as
   applicable; set Environment Server, License MIT; never upload a locally rebuilt
   jar.

## Versioning

Semantic versioning:

- **MAJOR** — incompatible command/output/config changes or major behavior changes.
- **MINOR** — new features (claim providers, loader lanes, commands) in a
  backward-compatible way.
- **PATCH** — bug fixes, docs corrections, metadata-only changes.

All notable changes go in `CHANGELOG.md`.

## Commit style

Short imperative summary lines, e.g.:

```text
Add FTB Chunks claim provider
Fix dry-run progress percentage for empty worlds
Add VSU-style fourteen-lane matrix
Release Trimmy 1.6.0
```

Keep commits scoped; include tests with behavior changes; update docs alongside
code.
