# Roadmap

Trimmy 1.1.0 completes the full VSU-style lane matrix: all nine Minecraft/loader
cells build and test in CI.

## Loader / version matrix

| Minecraft | Forge | NeoForge | Fabric | Java | Status |
| --- | --- | --- | --- | --- | --- |
| 1.18.2 | ✅ | — | ✅ | 17 | **Shipped 1.1.0**; Forge smoke-tested live |
| 1.19.2 | ✅ | — | ✅ | 17 | **Shipped 1.1.0**; CI + unit tests |
| 1.20.1 | ✅ | — | ✅ | 17 | **Shipped 1.1.0**; CI + unit tests |
| 1.21.1 | — | ✅ | ✅ | 21 | **Shipped 1.1.0**; CI + unit tests (priority for Vonix NeoForge servers) |
| 26.1.2 | — | ✅ | — | 25 | **Shipped 1.1.0**; CI + unit tests (ModDevGradle lane) |

Future lane work:

- Live dedicated-server smoke tests for each additional lane (dry-run == trim,
  claim preservation, out-of-spawn restart persistence), especially 1.21.1
  NeoForge/Fabric and 1.20.1 Forge/Fabric.
- Verify/refresh claim-store formats against each target version's claim mod
  releases (Flan 1.12.x, OPAC newer versions, FTB Chunks newer SNBT, ClaimChunk).
- Any new Minecraft version supported by VSU (e.g. newer 1.21.x/26.x releases) as a
  new independent lane.

## Claim-protection roadmap

Planned additions:

- **Cadmus** (1.19.4+) — per-dimension claim save data; add for 1.19.4/1.20.1/1.21.1+
  lanes, with fixtures and fail-closed tests.
- Re-validate existing providers against newer versions:
  - Flan (1.12.x) claim JSON path/schema.
  - Open Parties and Claims newer versions (`player-claims` NBT layout, server
    claims representation, anchors semantics).
  - FTB Chunks newer versions (SNBT path/layout/team files).
  - ClaimChunk newer versions (`claimchunk.dat` version/structure).
- Optional generic provider extension mechanism/config for custom claim stores
  (preserving fail-closed guarantees).

## Feature candidates

Ideas, not commitments; all must preserve the fail-closed/dry-run-first contract:

- Region compaction (shrinking partially trimmed `.mca` files) or documented offline
  compaction workflow (MCA Selector).
- Additional filter criteria (last modified/status/data version) while keeping
  `InhabitedTime` the default.
- More shapes or coordinate unit suffixes.
- Bounded parallel region scanning (still one trim job at a time).
- Per-world config profiles for multi-world networks.
- Additional structured output for fleet automation (keep `TRIMMY_*` stable).

## Non-goals

- Client UI/map integration; Trimmy stays server-side.
- Claim management (creating/removing claims); Trimmy only reads claim stores.
- Bukkit/Paper plugin ports.
- Telemetry, network calls, or remote services.
