# Publishing (CurseForge / Modrinth / GitHub Releases)

Operational checklist for publishing Trimmy releases. The same CI-built, SHA-verified
jar must be used everywhere; never upload a locally rebuilt jar.

## Release artifact

Build and verify via GitHub Actions:

1. Version bumped in `build.gradle`, `TrimmyMod.VERSION`, `CHANGELOG.md`.
2. CI workflow `Build and Test Trimmy` green on the release commit
   (`./gradlew --no-daemon build test`, 28 tests).
3. Download the `trimmy-forge-1.18.2` artifact:
   `Trimmy-1.18.2-<version>.jar` and `Trimmy-1.18.2-<version>-sources.jar`.
4. Record SHA256 of the main jar.
5. Verify jar metadata:

   ```bash
   unzip -p Trimmy-1.18.2-<version>.jar META-INF/mods.toml | grep -E 'version=|license=|displayTest'
   unzip -p Trimmy-1.18.2-<version>.jar META-INF/MANIFEST.MF | grep Implementation-Version
   unzip -Z1 Trimmy-1.18.2-<version>.jar | grep -cE '\.jar$'   # must be 0
   ```

6. Tag `v<version>` at the release commit; create the GitHub release with the CI
   artifact attached. Re-download the release asset and compare SHA256 against the
   CI artifact.

## CurseForge project metadata (suggested)

| Field | Value |
| --- | --- |
| Name | Trimmy (verify availability before creating; no existing MC mod named Trimmy found as of 1.0.0) |
| Slug | `trimmy` if available (fallback e.g. `trimmy-world-trim`) |
| Summary | Server-side world trim mod with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk. |
| Game version | Minecraft 1.18.2 |
| Mod loader | Forge |
| Environment | **Server** (clients do not need it) |
| License | MIT |
| Categories | Server, Utility, Management/World Gen? (choose closest CF categories) |
| Source | `https://github.com/Vonix-Network/trimmy` |
| Issues | `https://github.com/Vonix-Network/trimmy/issues` |
| Documentation | `https://github.com/Vonix-Network/trimmy/tree/master/docs` |
| Release file | `Trimmy-1.18.2-<version>.jar` (attach sources jar as an additional file if desired) |
| Changelog | Copy the matching `CHANGELOG.md` section |
| Permissions | Original MIT code by Vonix Network; no third-party assets/code |

### Recommended CurseForge description structure

1. Short overview (server-side, no client install, dry-run first).
2. Supported versions/loaders (1.18.2 Forge 40.2.x, Java 17).
3. Feature list (inhabited-time filter, dry-run, claim protection, region engine).
4. Commands quick reference + link to `docs/COMMANDS.md`.
5. Safety warning + link to `docs/SAFETY.md` (backup, `save-all flush`, `save-off`,
   `trimmy confirm`, restart, spawn-area caveat).
6. Claim mod coverage table + link to `docs/CLAIM-PROTECTION.md` (note Cadmus not
   yet supported; other loaders/versions on roadmap).
7. Links: GitHub source, issues, full docs, roadmap.

### CurseForge review checklist

- [ ] Project license set to MIT; `LICENSE` present in repo; `mods.toml` license MIT.
- [ ] Environment set to Server; `displayTest="IGNORE_SERVER_VERSION"` in metadata.
- [ ] No copied code from other mods; clean-room provenance documented in README.
- [ ] No bundled third-party jars; no client assets/telemetry.
- [ ] Uploaded jar matches the GitHub release asset SHA256 and CI artifact.
- [ ] File name/version/changelog consistent.
- [ ] Tested on Forge 1.18.2 dedicated server (see `docs/TEST-EVIDENCE.md`).

## Modrinth metadata (optional, once public)

| Field | Value |
| --- | --- |
| Slug | `trimmy` (was available on Modrinth when checked for 1.0.0; re-check at upload) |
| Project type | Mod |
| Loaders | Forge |
| Game versions | 1.18.2 |
| Environment | Server only |
| License | MIT |
| Links | Source/issues/docs from GitHub repo |
| File | Same verified CI jar |

## GitHub repository settings

- Description: `Trimmy — server-side Minecraft world trim mod (Forge 1.18.2):
  inhabited-time filter, dry-run, Flan/OPAC/FTB Chunks/ClaimChunk claim protection`
- Topics: `minecraft`, `forge`, `minecraft-mod`, `world-trim`, `chunk-trim`,
  `claims`, `flan`, `open-parties-and-claims`, `ftb-chunks`, `claimchunk`,
  `server-side`
- Issues enabled; private security reporting enabled; default branch `master`.
- Visibility: public for CurseForge/Modrinth source links (repo contains no
  secrets; history is a clean MIT commit).

## Version/name policy

- Mod name **Trimmy**, mod id `trimmy`, jar prefix `Trimmy-1.18.2-`.
- Do not change mod id; worlds/commands/config paths depend on it.
- Keep `TRIMMY_*` machine output fields stable across releases.
- Semver rules and changelog requirements are in `docs/DEVELOPMENT.md`.
