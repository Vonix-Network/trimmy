# Installation

## Requirements

| Requirement | Value |
| --- | --- |
| Minecraft | 1.18.2 (`[1.18.2,1.19)`) |
| Server loader | Forge `40.2.x` (tested on `1.18.2-40.2.17`; dependency range `[40,)`) |
| Java | 17 (required by Minecraft 1.18.2 / Forge 40) |
| Side | **Server only** — clients do not need Trimmy |
| Disk | Temporary space for the trimmed world backup recommended before real trims |
| Permissions | Command permission level 4 (server console or op) |

Trimmy is a server-side Forge mod. It does not add blocks, items, entities,
networking, or client screens; `displayTest = "IGNORE_SERVER_VERSION"` keeps the
server compatible with unmodified clients.

## Install

1. Stop the server (or install while stopped).
2. Download the release jar from
   [GitHub Releases](https://github.com/Vonix-Network/trimmy/releases/latest):
   `Trimmy-1.18.2-<version>.jar`.
3. Place the jar in the server's `mods/` directory. Do **not** rename it or extract
   it; do not install it on clients.
4. Start the server.
5. Confirm the log contains a line like:

   ```text
   [trimmy/]: Trimmy 1.0.0 ready (threshold=6000 ticks, confirmTimeout=60s)
   ```

6. Trimmy creates `config/trimmy.json` in the server's config directory on first
   startup. Review it if you want a different default threshold or confirmation
   timeout ([CONFIGURATION.md](CONFIGURATION.md)).

## Verify the installation

From the server console (omit the leading slash):

```text
trimmy
trimmy status
```

Expected:

- `trimmy` prints the usage summary with the running Trimmy version.
- `trimmy status` prints `TRIMMY_STATUS worlds=<n> threshold_ticks=6000` and one
  `TRIMMY_CLAIMS world=<dimension> ...` line per loaded dimension.
- If a claim store exists but is malformed, `trimmy status` prints
  `TRIMMY_CLAIMS_ERROR world=<dimension> error=<reason>` for that dimension
  without affecting the other dimensions. A real trim or dry-run will abort
  fail-closed on that dimension until the claim data is fixed.

## Server-only confirmation

- `mods.toml` sets `displayTest="IGNORE_SERVER_VERSION"`.
- The jar contains no client assets, no mixins that alter gameplay, and no packet
  handlers.
- Players connect with a vanilla or modded client that does not include Trimmy.

## Updating Trimmy

1. Read [CHANGELOG.md](../CHANGELOG.md) and check
   [COMPATIBILITY.md](COMPATIBILITY.md) for the target Minecraft/Forge version.
2. Stop the server, replace the old jar in `mods/` with the new one, and start the
   server.
3. Run `trimmy status` and a dry-run to verify the new version behaves as expected.
4. Configuration fields are preserved across updates; new fields use defaults when
   absent.

## Uninstalling

1. Stop the server.
2. Remove `Trimmy-*.jar` from `mods/`.
3. Optionally delete `config/trimmy.json`.
4. Start the server.

Trimmy does not write custom data into the world save. Trimming itself is
permanent — always keep backups before real trims.

## Compatibility notes when installing alongside claim mods

- Claim mods **do not** need to be present for Trimmy to read their claim files;
  Trimmy reads the files directly from the world directory.
- If a claim mod is installed and actively used, run `save-all flush` before a
  `trimmy status`/`dry-run`/trim so its claim files are flushed to disk first.
- Verify claim detection with `trimmy status` or the `TRIMMY_CLAIMS` line before a
  real trim. A `total=0` line for a server that definitely has claims means the
  claim path/version is not recognized — stop and investigate before trimming.
  See [CLAIM-PROTECTION.md](CLAIM-PROTECTION.md).

## Next steps

- Read the complete command reference: [COMMANDS.md](COMMANDS.md)
- Read the mandatory safe trim workflow: [SAFETY.md](SAFETY.md)
- Run a dry-run before any real trim.
