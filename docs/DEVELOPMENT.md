# Development

## Toolchain

| Tool | Version / notes |
| --- | --- |
| JDK | 17 (Temurin in CI; required by MC 1.18.2 / Forge 40) |
| Gradle | Wrapper 7.4.2 (`./gradlew`) |
| Loom | Architectury Loom `0.12.0-SNAPSHOT` (`loom.platform=forge`) |
| Minecraft | `1.18.2`, official Mojang mappings |
| Forge | `1.18.2-40.2.17` |
| Tests | JUnit 4.13.2 |
| License | MIT |

The build is a single-module Forge project. `build.gradle` declares `archivesBaseName
= "Trimmy-1.18.2"` and `remapJar` outputs `Trimmy-1.18.2-<version>.jar`.

## Build and test

```bash
./gradlew --no-daemon build test
```

Outputs:

```text
build/libs/Trimmy-1.18.2-<version>.jar           # remapped Forge mod jar (release artifact)
build/libs/Trimmy-1.18.2-<version>-sources.jar   # sources jar
build/reports/tests/test/                        # HTML test report
```

Useful commands:

```bash
./gradlew --no-daemon test          # unit tests only
./gradlew --no-daemon remapJar      # remapped mod jar only
./gradlew --no-daemon clean build test
```

> On a fresh machine the first Loom run downloads Minecraft/Forge and runs MCP
> setup; it can take several minutes. CI uses `gradle/actions/setup-gradle@v4` for
> caching. Builds and tests are expected to run in CI; keep local build read-only
> checks light on shared hosts.

## Project conventions

- **Original code only.** Trimmy is MIT-licensed clean-room code. Do not copy
  source code, comments, or assets from Chunky, MCA Selector, claim mods, or any
  other project. Learning an on-disk format (field names, paths, binary layout) and
  writing an independent parser is fine; copy-paste is not.
- **No third-party runtime libraries.** Use only Java 17 standard library,
  Minecraft/Forge APIs, and libraries already provided by the Minecraft runtime
  (e.g. Gson for JSON config/Flan parsing). Do not shade or bundle jars.
- **Server-side only.** No client code, packets, screens, or assets. Forge metadata
  must keep `displayTest="IGNORE_SERVER_VERSION"`; any future Fabric lane uses
  `"environment": "server"`.
- **Fail-closed parsing.** Claim readers throw `IOException` on malformed data;
  region reader throws and TrimJob skips the region without writing. Never
  “best-effort” delete when claim data is unreadable.
- **Pure core.** `trim/`, `data/`, `region/`, `TrimmyConfig` should stay free of
  Minecraft imports so they can be reused by future loader/version lanes. Loader
  glue belongs in `TrimmyMod`, `command/`, `platform/`.
- **Style:** Java 17, 4-space indentation, `final` locals/parameters where
  practical, braces on all blocks, english identifiers, no Lombok, no reflection
  unless needed for loader integration.
- **Counters/bytes:** keep `TRIMMY_*` field names and semantics stable; scripts
  parse them. Document any new field in [COMMANDS.md](COMMANDS.md).

## Source map

See [ARCHITECTURE.md](docs/ARCHITECTURE.md#source-layout) for the package map and
[COMMANDS.md](COMMANDS.md) for command/output contracts.

## Adding a claim provider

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
   disk; detect gzip/NBT/SNBT variants as needed; throw `IOException` on malformed
   data.
3. Wire into `ClaimIndex.load(...)` inside its own try/catch with a provider-name
   prefix error, and include it in `providerSummary()`/status output (which
   iterates `sources()` automatically).
4. Add tests in `src/test/java/network/vonix/trimmy/trim/` for missing data,
   malformed/truncated data, negative coordinates, multi-dimension filtering, and
   realistic fixtures. Add a synthetic region fixture to `TrimJobTest` proving a
   claimed chunk is kept.
5. Update `docs/CLAIM-PROTECTION.md`, `docs/COMMANDS.md` (`TRIMMY_CLAIMS` field),
   `README.md`, and `CHANGELOG.md`.

## Porting to another loader or Minecraft version

Recommended approach (matches Vonix’s multi-lane scaffold experience):

1. **Split common vs loader glue** (if not already): keep the pure-Java core
   (`trim/`, `data/`, `region/`, config) in a common source set and implement
   loader-specific entrypoints/commands/platform hooks per lane. Vonix template
   scaffolds live in `~/DEV/vonix-server-utilities/vonix_server_utils-<mc>-*-template/`.
2. **Pick the lane toolchain:**
   - 1.18.2 / 1.19.2 / 1.20.1: Loom 1.7-SNAPSHOT, Gradle 8.10.2, JDK 17; or keep the
     1.18.2 Forge lane’s existing Gradle 7.4.2/Loom 0.12.0-SNAPSHOT stack when
     extending that module.
   - 1.21.1: Loom 1.11-SNAPSHOT, Gradle 8.14.3, Gradle JVM JDK 21 (compiled
     release 21); Fabric/NeoForge.
   - 26.1.2: separate NeoForge/ModDevGradle Java 25 lane.
3. **Loader glue checklist:**
   - Entrypoint + event registration (`RegisterCommandsEvent` etc.).
   - Command tree: register `/trimmy` with permission level 4; adapt
     `CommandSourceStack.sendSuccess` signature per MC version.
   - `WorldTarget` paths: dimension storage folder (`DimensionType.getStorageFolder`
     or loader API), world root for OPAC/FTB/ClaimChunk, config directory.
   - Region-cache eviction: access transformer for Forge/NeoForge (field names
     change across MC versions) or accessor mixin for Fabric; verify with a real
     server save after trim.
   - Metadata: server-only marker, license MIT, mod id `trimmy`, dependency ranges.
4. **Re-verify claim formats per MC version.** Claim mods change paths/schemas
   across versions (e.g. OPAC, FTB Chunks, Cadmus). Inspect the target version’s
   source or generate real fixtures; add/adjust providers and tests. Add Cadmus
   (1.19.4+) when porting to 1.19.4/1.20/1.21 lanes.
5. **Test matrix:** unit tests + live dedicated server smoke test using
   `docs/TESTING.md` procedure (including out-of-spawn persistence across restart).
6. **CI:** build/test each lane, upload `Trimmy-<mc>-<loader>-<version>.jar`, and
   publish per-lane GitHub release assets.

## Release checklist

1. Update version in:
   - `build.gradle` (`version = "x.y.z"`)
   - `src/main/java/network/vonix/trimmy/TrimmyMod.java` (`VERSION`)
   - `CHANGELOG.md` (new semver section)
   - `docs/TEST-EVIDENCE.md` / docs references if release-specific
2. Commit and push; wait for **GitHub Actions** `Build and Test Trimmy` to pass on
   the exact commit.
3. Download the CI artifact (`trimmy-forge-1.18.2`) into `artifacts/` and record
   its SHA256.
4. Inspect metadata inside the jar (`META-INF/mods.toml` version/license/displayTest,
   `MANIFEST.MF`, `TrimmyMod.class` version string).
5. Optionally run the live Forge 1.18.2 smoke test with that exact jar.
6. Tag `v<version>` at the release commit and push the tag.
7. Create GitHub release `v<version>` with the CI-built jar asset and release notes
   pointing to `CHANGELOG.md` and `docs/TEST-EVIDENCE.md`.
8. Re-download the release asset (e.g. `gh release download`) and verify its SHA256
   matches the CI artifact; never upload a locally rebuilt jar for a release.
9. For CurseForge: set project license MIT, environment Server, game version
   1.18.2, loader Forge, upload the same verified jar, link repo/source and docs.

## Versioning

Semantic versioning:

- **MAJOR** — incompatible command/output/config changes or major behavior changes.
- **MINOR** — new features (claim providers, commands, loaders/versions) in a
  backward-compatible way.
- **PATCH** — bug fixes, docs corrections, metadata-only changes.

All notable changes go in `CHANGELOG.md`.

## Commit style

Short imperative summary lines, e.g.:

```text
Add FTB Chunks claim provider
Fix dry-run progress percentage for empty worlds
Release Trimmy 1.0.0
```

Keep commits scoped; include tests with behavior changes; update docs alongside
code.
