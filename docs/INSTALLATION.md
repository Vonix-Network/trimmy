# Installation

## Choose your lane jar

Trimmy 1.6.0 ships one jar per Minecraft/loader lane. Use the jar matching the exact
Minecraft version and loader of your server:

| Server | Jar to install | Extra dependency |
| --- | --- | --- |
| Minecraft 1.18.2 Forge | `trimmy-1.18.2-forge-1.6.0.jar` | — |
| Minecraft 1.18.2 Fabric | `trimmy-1.18.2-fabric-1.6.0.jar` | Fabric API |
| Minecraft 1.19.2 Forge | `trimmy-1.19.2-forge-1.6.0.jar` | — |
| Minecraft 1.19.2 Fabric | `trimmy-1.19.2-fabric-1.6.0.jar` | Fabric API |
| Minecraft 1.20.1 Forge | `trimmy-1.20.1-forge-1.6.0.jar` | — |
| Minecraft 1.20.1 Fabric | `trimmy-1.20.1-fabric-1.6.0.jar` | Fabric API |
| Minecraft 1.21.1 NeoForge | `trimmy-1.21.1-neoforge-1.6.0.jar` | — |
| Minecraft 1.21.1 Fabric | `trimmy-1.21.1-fabric-1.6.0.jar` | Fabric API |
| Minecraft 26.1.2 NeoForge | `trimmy-26.1.2-neoforge-1.6.0.jar` | — |
| Minecraft 26.1.2 Fabric | `trimmy-26.1.2-fabric-1.6.0.jar` | Fabric API |
| Minecraft 1.21.11 NeoForge | `trimmy-1.21.11-neoforge-1.6.0.jar` | — |
| Minecraft 1.21.11 Fabric | `trimmy-1.21.11-fabric-1.6.0.jar` | Fabric API |
| Minecraft 26.2 NeoForge | `trimmy-26.2-neoforge-1.6.0.jar` | — |
| Minecraft 26.2 Fabric | `trimmy-26.2-fabric-1.6.0.jar` | Fabric API |
| Minecraft 26.3 NeoForge | `trimmy-26.3-neoforge-1.6.0.jar` | — |
| Minecraft 26.3 Fabric | `trimmy-26.3-fabric-1.6.0.jar` | Fabric API |
| Minecraft 26.4.1 NeoForge (beta) | `trimmy-26.4.1-neoforge-1.6.0.jar` | — |
| Minecraft 26.4.1 Fabric | `trimmy-26.4.1-fabric-1.6.0.jar` | Fabric API |

Java requirements: **17** for 1.18.2/1.19.2/1.20.1 lanes, **21** for 1.21.1 and
1.21.11, **25** for 26.1.2/26.2/26.3/26.4.1.

Trimmy is server-side only (`environment: server` on Fabric,
`displayTest = "IGNORE_SERVER_VERSION"` on Forge/NeoForge). Do **not** install it on
clients.

## Requirements

| Requirement | Value |
| --- | --- |
| Minecraft | One of the matrix versions above |
| Loader | Matching lane (Forge 40/43/47, NeoForge 21.1/26.1.2, Fabric loader 0.19.2/0.16.0) |
| Java | 17 (1.18–1.20), 21 (1.21.1), 25 (26.1.2) |
| Side | **Server only** |
| Permissions | Command permission level 4 (console/operator) |
| Disk | Temporary headroom for a full world backup before real trims |

Trimmy adds no blocks, items, entities, networking, or client screens.

## Install

1. Stop the server.
2. Download the matching jar from
   [GitHub Releases](https://github.com/Vonix-Network/trimmy/releases/latest).
3. Place the jar in the server's `mods/` directory. Do not rename/extract it; do not
   install it on clients.
4. Start the server.
5. Confirm the log contains a line like:

   ```text
   [trimmy/]: Trimmy 1.6.0 ready (threshold=6000 ticks, confirmTimeout=60s, schedule=disabled, backup=no hook)
   ```

6. Trimmy creates `config/trimmy.toml` in the server's config directory on first
   startup. Review it if you want a different default threshold or confirmation
   timeout ([CONFIGURATION.md](CONFIGURATION.md)).

## Install — Paper/Spigot plugin

1. Download `trimmy-paper-1.6.0.jar` from GitHub Releases.
2. Stop the server and place it in `plugins/` (Java 17+, Paper/Spigot 1.18.2–1.21.x).
3. Start the server. Trimmy creates `plugins/Trimmy/trimmy.toml`.
4. Run `/trimmy status` from console; claim providers `griefprevention` and
   `claimsfile` are included alongside force-loaded chunk protection (`forceload`).
5. Optional: add custom protected boxes to `plugins/Trimmy/claims.json` (see
   [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md)).
6. Use `save-all flush`, `save-off`, dry-run, trim, `confirm`, then restart the
   server as for mod lanes. The plugin does not evict Paper's internal region cache;
   restart immediately after a real trim.

## Install — Quilt

Use the matching Fabric jar (`trimmy-<mc>-fabric-1.6.0.jar`) with Quilted Fabric API
on Quilt. Trimmy has no Quilt-specific code; the Fabric jar's server-only metadata
applies.

## Verify the installation

From the server console (omit the leading slash):

```text
trimmy
trimmy status
```

Expected:

- `trimmy` prints the usage summary with the running Trimmy version.
- `trimmy status` prints `TRIMMY_STATUS worlds=<n> threshold_ticks=6000` and one
  `TRIMMY_CLAIMS world=<dimension> flan=... opac=... ftbchunks=... claimchunk=...
  total=...` line per loaded dimension.
- If a claim store exists but is malformed, `trimmy status` prints
  `TRIMMY_CLAIMS_ERROR world=<dimension> error=<reason>` for that dimension without
  affecting others. Real trims/dry-runs abort fail-closed until fixed.

## Updating Trimmy

1. Read [CHANGELOG.md](../CHANGELOG.md) and [COMPATIBILITY.md](COMPATIBILITY.md).
2. Stop the server, replace the old lane jar with the new matching lane jar, start.
3. Run `trimmy status` and a dry-run to verify expected behavior.
4. Config fields are preserved across updates; missing fields use defaults.

## Uninstalling

1. Stop the server.
2. Remove the Trimmy lane jar from `mods/`.
3. Optionally delete `config/trimmy.toml`.
4. Start the server.

Trimmy does not write custom data into the world save. Trimming itself is permanent
— always keep backups before real trims.

## Compatibility notes with claim mods

- Claim mods do not need to be present for Trimmy to read their claim files; Trimmy
  reads the files directly from the world directory.
- If a claim mod is installed and actively used, run `save-all flush` before
  `trimmy status`/dry-run/trim so its claim files are flushed to disk first.
- Verify claim detection with `trimmy status` (`TRIMMY_CLAIMS`). `total=0` on a
  server that definitely has claims means the claim path/format for that version is
  not recognized — stop and investigate before trimming
  ([CLAIM-PROTECTION.md](CLAIM-PROTECTION.md)).

## Next steps

- [COMMANDS.md](COMMANDS.md) — complete command reference
- [SAFETY.md](SAFETY.md) — mandatory safe trim workflow
- [TROUBLESHOOTING.md](TROUBLESHOOTING.md) — diagnostics and common errors
