# Roadmap

Trimmy 1.0.0 ships **Minecraft 1.18.2, Forge 40.2.x** first to serve Claws of Berk
and validate the trim engine/claim readers on a real server. This roadmap covers
the broader Vonix matrix and claim-mod coverage.

## Loader / version matrix

Planned lanes (one Architectury/VSU-style project per Minecraft version, with
loader-specific glue and a shared loader-neutral core):

| Priority | Minecraft | Loaders | Notes |
| --- | --- | --- | --- |
| Shipped | 1.18.2 | Forge | **1.0.0**; Claws of Berk |
| 1 | 1.21.1 | NeoForge + Fabric | Vonix’s live `vonix-chunky-trim` servers are NeoForge 1.21.1; high priority |
| 2 | 1.20.1 | Forge + Fabric | Large modpack ecosystem |
| 2 | 1.19.2 | Forge + Fabric | Older packs |
| 3 | 1.18.2 | Fabric | Complete 1.18.2 coverage alongside Forge |
| 3 | 26.1.2 | NeoForge | Separate toolchain lane (Java 25 / ModDevGradle 2); API verification required |

Not planned: clients, Bukkit/Spigot/Paper plugins, Fabric/NeoForge 1.18.2 (not
current targets; 1.18.2 Fabric is optional priority 3).

### Per-lane work requirements

- Loader entrypoint, command registration (Brigadier syntax unchanged; sendSuccess
  signature varies), server-only metadata (`displayTest` / `environment: server`).
- `WorldTarget` equivalent (dimension folders, config directory, server-thread
  region-cache eviction via AT/Mixin/reflection).
- Re-verify region format/chunk NBT (`InhabitedTime`) for the MC version and
  supported compression modes.
- Re-verify claim store schemas/paths per version; add version-specific tests.
- CI build + unit tests + live dedicated server smoke test (dry-run == trim,
  out-of-spawn persistence across restart).

## Claim-protection roadmap

Planned additions:

- **Cadmus** (1.19.4+) — per-dimension claim save data; add for 1.19.4/1.20.1/1.21.1
  lanes.
- Re-validate existing providers against newer versions:
  - Flan (1.12.x) claim JSON path/schema.
  - Open Parties and Claims newer versions (verify `player-claims` NBT layout,
    server claims representation, anchors semantics).
  - FTB Chunks newer versions (SNBT path/layout, team files).
  - ClaimChunk newer versions (`claimchunk.dat` version/structure).
- Optional: generic provider extension mechanism/config for custom claim stores
  (design carefully to keep fail-closed guarantees).

## Feature candidates

These are ideas, not commitments; all must preserve the fail-closed/dry-run-first
contract:

- Region compaction (shrinking partially trimmed `.mca` files) or documented
  integration with offline compaction tools (MCA Selector) after a trim.
- Additional filter criteria (last modified/status/data version) while keeping
  `InhabitedTime` the default.
- More shapes or coordinate unit suffixes for convenience.
- Parallel region scanning with bounded I/O concurrency (still one trim job at a
  time).
- Per-world config profiles for multi-world networks.
- Additional output formats or structured logs for fleet automation (keep
  `TRIMMY_*` stable).

## Non-goals

- Client UI/map integration; Trimmy stays server-side.
- Claim management (creating/removing claims); Trimmy only reads claim stores.
- Bukkit/Paper plugin ports.
- Telemetry, network calls, or remote services.
