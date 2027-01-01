# Publishing (CurseForge / Modrinth / GitHub Releases)

Operational checklist for publishing Trimmy releases. The same CI-built, SHA-verified
lane jars must be used everywhere; never upload a locally rebuilt jar.

## Release artifact matrix (1.6.0)

Nine lane jars are produced per release (CI workflow `Build and Test Trimmy`; tag
workflow `Release Trimmy` attaches all fourteen + `SHA256SUMS`):

| Asset | MC | Loader | Depends on |
| --- | --- | --- | --- |
| `trimmy-1.16.5-fabric-1.6.0.jar` | 1.16.5 | Fabric | Fabric API |
| `trimmy-1.16.5-forge-1.6.0.jar` | 1.16.5 | Forge | — |
| `trimmy-1.17.1-fabric-1.6.0.jar` | 1.17.1 | Fabric | Fabric API |
| `trimmy-1.17.1-forge-1.6.0.jar` | 1.17.1 | Forge | — |
| `trimmy-1.18.2-fabric-1.6.0.jar` | 1.18.2 | Fabric | Fabric API |
| `trimmy-1.18.2-forge-1.6.0.jar` | 1.18.2 | Forge | — |
| `trimmy-1.19.2-fabric-1.6.0.jar` | 1.19.2 | Fabric | Fabric API |
| `trimmy-1.19.2-forge-1.6.0.jar` | 1.19.2 | Forge | — |
| `trimmy-1.20.1-fabric-1.6.0.jar` | 1.20.1 | Fabric | Fabric API |
| `trimmy-1.20.1-forge-1.6.0.jar` | 1.20.1 | Forge | — |
| `trimmy-1.21.1-fabric-1.6.0.jar` | 1.21.1 | Fabric | Fabric API |
| `trimmy-1.21.1-neoforge-1.6.0.jar` | 1.21.1 | NeoForge | — |
| `trimmy-26.1.2-neoforge-1.6.0.jar` | 26.1.2 | NeoForge | — |
| `trimmy-paper-1.6.0.jar` | 1.18.2–1.21.x | Paper/Spigot plugin (Bukkit) | — (optional GriefPrevention / `claims.json`) |

## Build and verify via GitHub Actions

1. Version bumped in `scripts/generate-lanes.py` (`VERSION`), `TrimmyCore.VERSION`,
   `CHANGELOG.md`; lanes regenerated (`python3 scripts/generate-lanes.py`).
2. CI workflow `Build and Test Trimmy` green on the release commit (9 matrix cells,
   each runs its lane tests — 113 tests per lane — and uploads one jar).
3. Download all fourteen `trimmy-<mc>-<loader>` artifacts and record SHA256 for each.
4. Verify metadata in each jar:

   ```bash
   # Forge 1.18/1.19/1.20 and NeoForge 1.21.1:
   unzip -p trimmy-<mc>-<loader>-<ver>.jar META-INF/mods.toml \
     | grep -E 'version|license|displayTest'
   unzip -p trimmy-1.21.1-neoforge-<ver>.jar META-INF/neoforge.mods.toml \
     | grep -E 'version|license|displayTest'
   # Fabric:
   unzip -p trimmy-<mc>-fabric-<ver>.jar fabric.mod.json \
     | grep -E '"id"|"version"|"license"|"environment"'
   # Every lane:
   unzip -Z1 trimmy-<mc>-<loader>-<ver>.jar | grep -cE '\.jar$'   # must be 0
   unzip -Z1 trimmy-<mc>-<loader>-<ver>.jar | grep -E '^(org/popcraft|com/google|org/apache)'  # expect none
   ```

5. Tag `v<version>` at the release commit and push. The tag-triggered
   `Release Trimmy` workflow builds all fourteen lanes from the tag, selects exactly one
   release jar per lane, and publishes the GitHub release with ten jars +
   `SHA256SUMS`.
6. Read back the release: confirm fourteen assets, compare each with CI artifacts and
   the `SHA256SUMS` file; confirm tag commit matches CI run head SHA.

## CurseForge project metadata (suggested)

| Field | Value |
| --- | --- |
| Name | Trimmy (verify availability before creating; no existing MC mod named Trimmy found as of 1.0.0) |
| Slug | `trimmy` if available (fallback e.g. `trimmy-world-trim`) |
| Summary | Server-side world trim mod with inhabited-time filtering, dry-run and claim protection for Flan, Open Parties and Claims, FTB Chunks and ClaimChunk. |
| Game versions | 1.18.2, 1.19.2, 1.20.1, 1.21.1, 26.1.2 |
| Mod loaders | Forge, NeoForge, Fabric (per uploaded file) |
| Environment | **Server** (clients do not need it) |
| License | MIT |
| Categories | Server, Utility, World Gen / Management (closest CF categories) |
| Source | `https://github.com/Vonix-Network/trimmy` |
| Issues | `https://github.com/Vonix-Network/trimmy/issues` |
| Documentation | `https://github.com/Vonix-Network/trimmy/tree/master/docs` |
| Release files | The ten `trimmy-*` jars from the GitHub release (`trimmy-<mc>-<loader>-<version>.jar` mod lanes + `trimmy-paper-<version>.jar` plugin); attach sources jars as additional files if desired |
| Changelog | Copy the matching `CHANGELOG.md` section |
| Permissions | Original MIT code by Vonix Network; no third-party assets/code |

For Fabrics, add Fabric API as a required dependency on the file/project page.

### Recommended CurseForge description structure

1. Short overview (server-side, no client install, dry-run first).
2. Supported matrix: 1.18.2/1.19.2/1.20.1 Fabric+Forge, 1.21.1 Fabric+NeoForge,
   26.1.2 NeoForge; Java 17/21/25; Fabric API requirement.
3. Feature list (inhabited-time filter, dry-run, claim protection, region engine).
4. Commands quick reference + link to `docs/COMMANDS.md`.
5. Safety warning + link to `docs/SAFETY.md` (backup, `save-all flush`, `save-off`,
   `trimmy confirm`, restart, spawn-area caveat).
6. Claim mod coverage table + link to `docs/CLAIM-PROTECTION.md` (Cadmus not yet
   supported; note claim formats verified on 1.18.2, verify status on newer lanes).
7. Links: GitHub source, issues, full docs, roadmap.

### CurseForge review checklist

- [ ] Project license set to MIT; `LICENSE` present in repo; all lane metadata says MIT.
- [ ] Environment set to Server; `displayTest="IGNORE_SERVER_VERSION"` on
      Forge/NeoForge, `"environment": "server"` on Fabric.
- [ ] No copied code from other mods; clean-room provenance documented in README.
- [ ] No bundled third-party jars (0 nested `.jar` entries); no client assets/telemetry.
- [ ] Uploaded jars match GitHub release asset SHA256s and CI artifacts.
- [ ] File names/versions/changelogs consistent; correct MC version/loader per file.
- [ ] 1.18.2 Forge smoke-tested on dedicated server; other lanes plain CI + unit
      tests (state this honestly in the description/README).

## Modrinth metadata (optional)

| Field | Value |
| --- | --- |
| Slug | `trimmy` (was available on Modrinth when checked for 1.0.0; re-check at upload) |
| Project type | Mod |
| Loaders | Forge, NeoForge, Fabric |
| Game versions | 1.18.2, 1.19.2, 1.20.1, 1.21.1, 26.1.2 |
| Environment | Server only |
| License | MIT |
| Links | Source/issues/docs from GitHub repo |
| Files | The ten verified lane jars from the GitHub release |

## GitHub repository settings

- Description: `Trimmy — Vonix House server-side Minecraft world trim mod
  (Forge/Fabric/NeoForge, 1.18.2–26.1.2): inhabited-time filter, dry-run,
  Flan/Open Parties and Claims/FTB Chunks/ClaimChunk claim protection.`
- Topics: `minecraft`, `forge`, `neoforge`, `fabric`, `minecraft-mod`, `world-trim`,
  `chunk-trim`, `claims`, `flan`, `open-parties-and-claims`, `ftb-chunks`,
  `claimchunk`, `server-side`.
- Issues enabled; private security reporting enabled; default branch `master`.
- Visibility: public for CurseForge/Modrinth source links (repo contains no
  secrets; clean MIT history).

## Version/name policy

- Mod name **Trimmy**, mod id `trimmy`, jar prefix `trimmy-<mc>-<loader>-`.
- Do not change mod id; worlds/commands/config paths depend on it.
- Keep `TRIMMY_*` machine output fields stable across releases.
- Semver rules and changelog requirements are in `docs/DEVELOPMENT.md`.
