# Trimmy — Vonix House world trim mod

Server-side Minecraft world trim mod built by Vonix Network, inspired by
[Chunky](https://github.com/pop4959/Chunky) and
[MCA Selector](https://github.com/Querz/mcaselector). Trimmy scans region files
directly on the server host (no world download), deletes only old/uninhabited
chunks matching an inhabited-time filter, and **never deletes claimed chunks** from
any of the popular claim mods.

- **Minecraft:** 1.18.2
- **Loader:** Forge 40.2.x (server-side only; clients do not need it)
- **Mod id:** `trimmy`
- **License:** MIT (original code by Vonix Network; inspired by Chunky and
  MCA Selector — no code copied from either project or any claim mod)

## Features

- **Inhabited-time filter:** deletes chunks whose `InhabitedTime` is `<= 6000`
  ticks by default (configurable in `config/trimmy.json` or per command with
  `ticks`, `inhabited=N`, `inhabited=min..max`, and `s/m/h/d` suffixes).
- **Claim protection (all major claim mods, read directly from disk, no compile-time
  dependency):**
  - **Flan** 1.11.x — `<dimension>/data/claims/*.json` (including subclaims and
    `!AdminClaims.json`)
  - **Open Parties and Claims** — `<world>/data/openpartiesandclaims/player-claims/*.nbt`
  - **FTB Chunks** — `<world>/ftbchunks/*.snbt` (team claim files, 1.18.x)
  - **ClaimChunk** (Lupicus) — `<world>/data/claimchunk.dat`
  - Any claimed chunk is skipped regardless of inhabited time; a claimed chunk also
    blocks whole-region deletion. Malformed claim data aborts fail-closed before
    anything is deleted.
- **Scan-only dry-run:** reports chunks, estimated bytes, immediately reclaimable
  bytes, regions scanned/whole, kept by inhabited time, skipped claimed, skipped
  regions per dimension, plus machine-readable `TRIMMY_SCAN` / `TRIMMY_SCAN_TOTAL`
  lines. Writes nothing.
- **Chunky-style confirm flow:** `/trimmy trim ...` prints a warning and requires
  `/trimmy confirm` within 60 seconds. `/trimmy cancel` clears it.
- **Region-level trimming:** zeroes the 4 KiB location entry for deleted chunks,
  cleans matching POI/entity entries, deletes external `.mcc` chunk files, and
  removes entire region + POI + entity files when every chunk in a region qualifies.
  Unreadable regions are skipped fail-safe.
- **Server cache eviction:** after a real trim, cached `RegionFile` handles are
  dropped so later server saves cannot rewrite stale region headers.
- **Commands:**
  - `/trimmy status` — config threshold + detected claim providers/counts per world
  - `/trimmy trim <dimension|all> <shape> <centerX> <centerZ> <radiusX> <radiusZ> [outside|inside] [ticks|inhabited=N] [dry-run]`
  - `/trimmy confirm` / `/trimmy cancel`
  - `/trimmy reload` — reload `config/trimmy.json`

## Recommended live sequence (Claws of Berk example)

```
save-all flush
save-off

# scan only — deletes nothing; share these numbers with Pargon
trimmy trim all square 0 0 0 0 outside 6000 dry-run

# after approval, per dimension:
trimmy trim minecraft:overworld square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_nether square 0 0 0 0 outside 6000
trimmy confirm
trimmy trim minecraft:the_end square 0 0 0 0 outside 6000
trimmy confirm

# then restart the server fully (restart re-enables saving)
```

Shapes are chunk-aligned like Chunky: `square 0 0 0 0` selects the single chunk
containing (0,0). `all` is only allowed with dry-run.

## Build

Built and tested on GitHub Actions with JDK 17 (`./gradlew --no-daemon build test`).
The Forge jar is `build/libs/Trimmy-1.18.2-<version>.jar`.

## Notes

- Vanilla 1.18.2 spawn-loads a ~45x45 chunk area around world spawn and regenerates
  missing chunks there on restart. Out-of-spawn trimmed regions stay deleted across
  restarts; dry-run counts include the spawn area.
- `save-off` prevents autosaves racing the trim; it does not stop the server's
  shutdown save from flushing chunks already loaded in memory (spawn area).
