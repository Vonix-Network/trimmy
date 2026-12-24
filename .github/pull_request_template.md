## Summary

<!-- What changed and why? -->

## Type

- [ ] Bug fix
- [ ] Feature (claim provider / command / trim behavior)
- [ ] Loader or Minecraft version port
- [ ] Documentation / repo maintenance
- [ ] Release

## Testing

- [ ] `./gradlew --no-daemon build test` passes (28+ unit tests)
- [ ] Added/updated unit tests for behavior changes
- [ ] Live Forge 1.18.2 server smoke test performed (if trim/claim/command behavior changed) — include dry-run vs trim numbers
- [ ] Verified dry-run leaves region files byte-identical

## Safety & contract

- [ ] Dry-run-first and fail-closed claim protection guarantees preserved
- [ ] `TRIMMY_*` output fields kept compatible or documented
- [ ] Docs updated (`README.md`, `docs/`)
- [ ] `CHANGELOG.md` updated

## Provenance

- [ ] This contribution is original code (no copied source from Chunky, MCA Selector, claim mods, or other projects), licensed MIT
- [ ] No third-party jars/Libraries shaded or bundled

## Notes for reviewers

<!-- Compatibility, claim-mod version notes, migration steps, screenshots/log excerpts -->
