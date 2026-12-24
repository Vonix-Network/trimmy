# Security Policy

## Supported versions

| Version | Supported |
| --- | --- |
| 1.2.x (all fourteen lanes) | Yes |
| < 1.0.0 | No (pre-release clean-room history removed) |

Trimmy is a server-side Minecraft mod across fourteen lanes (Forge/Fabric/NeoForge,
1.18.2–26.1.2). It has no network code, telemetry, or remote services, and does
not bundle third-party libraries.

## Reporting a vulnerability

**Please do not open a public issue for security problems.**

Use GitHub’s private vulnerability reporting for this repository:

<https://github.com/Vonix-Network/trimmy/security/advisories/new>

Include:

- Trimmy version, Minecraft/Forge/Java versions and OS.
- A description of the issue and impact.
- Reproduction steps or a proof-of-concept (if safe to share).
- Affected files/components (e.g. claim reader, region writer, command handling).

We will acknowledge the report, investigate, and coordinate a fix/release. Please
allow reasonable time before public disclosure.

## Security scope

In scope:

- Claim protection bypasses (a claimed chunk being deleted).
- Fail-closed violations (trim proceeding after malformed/unreadable claim data).
- Region/trim logic that modifies files outside the selected world/dimension or
  deletes chunks that should be kept.
- Command/permission issues (e.g. non-op source executing destructive commands).
- Path traversal or parsing vulnerabilities in config/NBT/SNBT/claim readers.

Out of scope:

- The consequences of an operator intentionally running a real trim without a
  backup or ignoring the dry-run/confirmation workflow.
- Issues caused by unsupported Minecraft/Forge versions, corrupt worlds, or
  non-vanilla region compressors (LZ4 is explicitly unsupported/skipped).
- Minecraft/Forge/claim-mod vulnerabilities themselves (report upstream).
- Denial of service from intentionally scanning enormous worlds under
  administrator permission (disk I/O is inherent to trimming; use maintenance
  windows).

## Destructive-command safety policy

Trimmy commands require permission level 4 (console/op). Real trims:

- Require a dry-run recommendation and an explicit `/trimmy confirm` within the
  configured timeout.
- Abort before deleting anything if any claim provider exists but cannot be read.
- Skip unreadable regions fail-safe.
- Never target `all` dimensions in a real trim.

Operators must take a full backup before real trims; see [docs/SAFETY.md](docs/SAFETY.md).
