# Contributing to Trimmy

Thanks for considering a contribution! Trimmy is a server-side Minecraft world trim
mod maintained by Vonix Network. It is released under the MIT license and must
remain entirely original, clean-room code. The repo covers nine VSU-style lanes
(1.18.2/1.19.2/1.20.1 Fabric+Forge, 1.21.1 Fabric+NeoForge, 26.1.2 NeoForge)
generated from `shared/`.

## Ways to contribute

- Report bugs with the issue template (include version, MC/Forge/Java, logs,
  commands, and whether it reproduces on a test world).
- Improve documentation (typos, unclear steps, new claim-mod formats).
- Add tests or claim provider fixtures.
- Fix bugs or implement roadmap items (new claim providers, loader/version lanes).
- Review pull requests and share dry-run/live test results.

For security issues, **do not open a public issue** — follow [SECURITY.md](SECURITY.md).

## Ground rules

1. **Clean-room only.** Do not copy source code, comments, or assets from Chunky,
   MCA Selector, claim mods, or any other project. You may read documentation and
   mod source to understand on-disk formats and write an independent implementation.
   State in your PR that the code is original.
2. **MIT license.** By contributing you agree your contribution is licensed under
   the repository’s MIT license.
3. **Server-side only.** No client code, UI, packets, or bundled third-party jars.
4. **Fail-closed and dry-run-first.** Never weaken claim fail-closed behavior,
   confirmation prompts, or dry-run guarantees. Destructive behavior changes need
   strong tests and safety documentation.
5. **Tests required for behavior changes.** Run the lane tests (or let the 14-lane
   CI run them): e.g. `cd trimmy-1.18.2-fabric-forge && ./gradlew --no-daemon
   :common:test :fabric:build :forge:build`. Shared core changes must pass every
   lane and be made in `shared/` then propagated with
   `python3 scripts/generate-lanes.py` (review the generated lane diff). Add unit
   tests for new parsing/trim logic and update docs.
6. **Keep machine output stable.** `TRIMMY_STATUS`, `TRIMMY_CLAIMS`, `TRIMMY_SCAN`,
   `TRIMMY_SCAN_TOTAL`, `TRIMMY_RESULT` field names are a public contract for
   operators/scripts. Add fields rather than renaming/removing; document changes.

## Development workflow

1. Fork the repository (or create a branch if you have write access).
2. Make focused commits with clear messages.
3. Update:
   - code + tests,
   - `README.md` / `docs/` if behavior/commands/config changed,
   - `CHANGELOG.md` under an “Unreleased” or version heading.
4. Ensure CI (`Build and Test Trimmy`) passes on your branch.
5. Open a pull request using the PR template; describe the change, tests run, and
   any compatibility/claim-format impact.

Build/test details and architecture are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)
and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Adding a claim provider

Read [docs/CLAIM-PROTECTION.md](docs/CLAIM-PROTECTION.md) and follow the checklist in
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#adding-a-claim-provider):

- Implement `ChunkClaims` in `shared/main/java/network/vonix/trimmy/trim/`
  (read-only, from disk, no compile-time dependency).
- Fail closed on malformed/truncated data.
- Wire into `ClaimIndex.load` with a provider-specific error prefix.
- Add fixtures/tests under `shared/test/java/...` (missing dir, malformed, negative
  coords, multi-dimension, claimed chunk preserved by `TrimJobTest`).
- Run `python3 scripts/generate-lanes.py`, update docs (`CLAIM-PROTECTION`,
  `COMMANDS`, `README`, `CHANGELOG`), and ensure the fourteen-lane CI passes.

## Porting to another loader/version

Follow [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#porting-to-another-loader-or-minecraft-version)
and [docs/ROADMAP.md](docs/ROADMAP.md). Keep the loader-neutral core free of
Minecraft imports, add loader glue, re-verify claim formats on the target version,
and include a live dedicated-server smoke test result in the PR.

## Reporting bugs

Use the [bug report form](https://github.com/Vonix-Network/trimmy/issues/new/choose).
Include:

- Trimmy, Minecraft, Forge, Java and OS versions.
- Installed claim mods and versions.
- Exact commands run (dry-run/trim/confirm), config file contents.
- `[Trimmy]`/`TRIMMY_*` log lines and any `Cannot open region` /
  `Skipped unreadable region` lines.
- Whether it reproduces on a test world copy.

Never paste secrets, tokens, or full world backups into issues.

## Code style

- Java 17, 4-space indentation, braces everywhere, `final` locals/params where
  practical, no Lombok, no shaded libraries.
- Keep pure core packages (`trim/`, `data/`, `region/`, config) free of Minecraft
  imports.
- Keep public command/output messages and README/docs in English.

## Code of Conduct

Participation is governed by [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
