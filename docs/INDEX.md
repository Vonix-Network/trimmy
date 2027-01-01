# Trimmy Documentation Index

Trimmy is a server-side Minecraft world trim mod by Vonix Network. This directory
contains the complete reference documentation. Start with the
[README](../README.md) if you are new to the project.

## Audience guide

| You want to… | Read |
| --- | --- |
| Learn the concepts and run a first trim | [GUIDE.md](GUIDE.md) |
| Install or upgrade Trimmy on a server | [INSTALLATION.md](INSTALLATION.md) |
| Look up a command, argument, output line, or error | [COMMANDS.md](COMMANDS.md) |
| Understand which claim mods are protected and how their files are read | [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md) |
| Change thresholds, confirm timeout, backup, schedule or config behaviour | [CONFIGURATION.md](CONFIGURATION.md) |
| Run a safe live trim with backups and rollback | [SAFETY.md](SAFETY.md) |
| Size a trim and understand scan cost / benchmarks | [PERFORMANCE.md](PERFORMANCE.md) |
| Get a short answer to a common question | [FAQ.md](FAQ.md) |
| Understand the implementation, data flow and counters | [ARCHITECTURE.md](ARCHITECTURE.md) |
| Check supported versions, loaders and compatibility | [COMPATIBILITY.md](COMPATIBILITY.md) |
| See how Trimmy is tested and review recorded evidence | [TESTING.md](TESTING.md), [TEST-EVIDENCE.md](TEST-EVIDENCE.md) |
| Diagnose a failed command, skipped region, or claim abort | [TROUBLESHOOTING.md](TROUBLESHOOTING.md) |
| Build, contribute, add a claim provider or port a loader | [DEVELOPMENT.md](DEVELOPMENT.md), [CONTRIBUTING.md](../CONTRIBUTING.md) |
| See future loaders, Minecraft versions and claim mods | [ROADMAP.md](ROADMAP.md) |
| Publish Trimmy to CurseForge / Modrinth / GitHub Releases | [PUBLISHING.md](PUBLISHING.md), [CURSEFORGE.md](CURSEFORGE.md) |

## Project policies

- [Contributing](../CONTRIBUTING.md) — contribution workflow, clean-room and test requirements
- [Security](../SECURITY.md) — vulnerability reporting and destructive-command policy
- [Code of Conduct](../CODE_OF_CONDUCT.md) — community expectations
- [Support](../SUPPORT.md) — where to ask for help and what to include
- [Changelog](../CHANGELOG.md) — release history (semver)
- [License](../LICENSE) — MIT

## Release at a glance (1.6.0)

- **Minecraft / loaders (14 lanes):** 1.18.2 Fabric+Forge, 1.19.2 Fabric+Forge,
  1.20.1 Fabric+Forge, 1.21.1 Fabric+NeoForge, 26.1.2 NeoForge
- **Java:** 17 (1.18–1.20), 21 (1.21.1), 25 (26.1.2)
- **Side:** server-only (`displayTest = "IGNORE_SERVER_VERSION"` / Fabric `environment: server`)
- **Mod id / jars:** `trimmy` / `trimmy-<mc>-<loader>-1.6.0.jar`
- **Commands:** `/trimmy status|trim|confirm|cancel|backup|reload` (permission level 4)
- **Claim providers:** Flan, Open Parties and Claims, FTB Chunks, ClaimChunk
- **Default filter:** delete chunks with `InhabitedTime <= 6000` ticks
- **Operations:** optional backup hook before real trims, scheduled automatic trims
  (dry-run by default, player-count guard), JSON report per run, safe cancel
- **License:** MIT, original clean-room implementation

## Machine-readable console markers

Trimmy prints stable single-line markers for scripts and operators:

- `TRIMMY_STATUS worlds=<n> threshold_ticks=<ticks>`
- `TRIMMY_CLAIMS world=<dimension> flan=<n> opac=<n> ftbchunks=<n> claimchunk=<n> total=<n>`
- `TRIMMY_SCAN world=<dimension> chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> regions_scanned=<n> whole_regions=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>`
- `TRIMMY_SCAN_TOTAL dimensions=<n> chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>`
- `TRIMMY_RESULT world=<dimension> deleted_chunks=<n> estimated_bytes=<n> reclaimable_bytes=<n> regions_scanned=<n> whole_regions=<n> kept_inhabited=<n> skipped_claimed=<n> unclaimed_eligible=<n> skipped_regions=<n> threshold_ticks=<ticks> mode=<inhabited|unclaimed> inhabited_bound=<ticks|none> elapsed_s=<seconds>`
- `TRIMMY_WARNINGS world=<dimension> count=<n> skipped_regions=<n>` / `TRIMMY_WARNING world=<dimension> message=<text>`
- `TRIMMY_REPORT path=<file>` (or `TRIMMY_REPORT error=<reason>`)

See [COMMANDS.md](COMMANDS.md#output-reference) for field definitions.
