# Performance

Trimmy scans and trims region files directly, on a background worker thread, without
loading chunks through the server. This page explains where the time goes, what the
1.6.0 performance work changed, and how to size a trim so it stays comfortable on a
live server.

## Where the time goes

A scan per region file does three things:

1. **Read and validate the header** — 4 KiB location table, 1024 entries. Validation
   checks every non-zero entry points at a real sector whose length prefix fits in
   the file. This is pure IO, tens of microseconds.
2. **Iterate the 1024 chunk positions** — shape test, claim lookup, existence check.
   In memory, negligible unless the region is inside the selection.
3. **Read chunk NBT** — only for existing, unclaimed, in-selection chunks in
   `inhabited` mode. This dominates everything else: the chunk payload is
   decompressed (zlib) and the NBT stream is walked to find `InhabitedTime`.

The practical consequence: **scan cost is roughly proportional to the number of
chunks whose NBT must be read**, not to world size. A trim that touches a small area
costs almost nothing regardless of how large the world is.

## What 1.6.0 changed

| Change | Why it matters |
| --- | --- |
| 64 KiB read-ahead window in `RegionFileReader` | Chunk header + payload reads no longer issue a small syscall each. Reads stay byte-identical (same validation, same errors). |
| Region-level shape short-circuit | A region is a 512×512 block square. If the shape cannot touch it, an `inside` trim skips the region **without opening it**; if the shape fully contains it, the per-chunk shape test is skipped. |
| No NBT read when there is no inhabited bound | Unbounded `unclaimed` mode has nothing to learn from chunk data, so it never decompresses. |
| Empty/short files skipped by size | A file shorter than the 8 KiB header can never be read. Previously it went through a 10 × 250 ms retry loop (2.5 s per file); now it is skipped by `Files.size` and reported once. |
| Aggregated warnings | No per-region `println`; warnings are counted, deduplicated and capped, then emitted per dimension. |
| Single stat per region | File size is reused instead of statting each region twice; POI/entity lengths come from the headers already read. |

## Measured numbers

Synthetic world, compiled shared core, JDK 17, wall clock including file IO
(`BenchmarkProbe`):

| Scenario | Result |
| --- | --- |
| 200 empty/short region files | **46 ms**, 1 aggregated warning (`x200`). Before: 200 × 2.5 s retry ≈ 500 s. |
| 1,024 chunks, `inhabited` scan (decompress + NBT each) | **65 ms** |
| 1,024 chunks, `unbounded unclaimed` scan (no NBT) | **14 ms** — 4.6× faster |
| 8 regions fully outside an `inside` shape | **0 regions opened**, 0 ms |

These are synthetic fixtures; real worlds have larger chunk payloads (tens of KiB
each) so expect roughly 0.1–1 ms per chunk on a spinning disk and much less on NVMe,
plus decompression. A 10,000-chunk trim is typically tens of seconds, not minutes.

## Claim lookups

Every provider stores claims as a per-region bitmap (`BitSet`) keyed by region
coordinate; `isClaimed` is a hash lookup plus a bit test. With all six mod providers
loaded, a 1,024-chunk region performs ~6k lookups — well under a millisecond. Claim
*loading* (parsing Flan JSON, OPAC NBT, FTB SNBT, …) happens once per dimension per
job, before the scan.

## Memory

- One region is processed at a time; no whole-world index is built.
- Per region, Trimmy keeps only the eligible chunk slots (ints), external file paths,
  and the two 4 KiB POI/entity headers.
- The chunk read-ahead window is a single 64 KiB buffer per open region.
- Peak heap for a trim is therefore small and roughly constant; the JSON report is a
  few KiB.

## Disk behaviour

- **Whole-region deletion** frees the region, POI, entity and `.mcc` files
  immediately.
- **Partial trims** zero location entries; the region file keeps its size. The space
  is only recovered when the region is later rewritten (by the server, or by an
  offline compactor such as MCA Selector while the server is stopped).
- Delete the world backup only after you have verified the trim; the backup needs
  disk headroom equal to the world size.
- `save-off` during a trim prevents the server from rewriting headers mid-scan; a
  restart re-enables saving.

## Tuning a trim

1. **Scope before threshold.** An `inside` trim of a small region is nearly free. An
   `outside` trim of a whole dimension reads every chunk, because every chunk is a
   candidate. Start with the area you actually want to clean.
2. **Raise the threshold to skip NBT work only in `unclaimed` mode.** In `inhabited`
   mode every candidate's NBT is read regardless of the threshold — the threshold
   filters *after* reading. If you want to avoid NBT entirely, use `unclaimed` (or
   `unclaimed` with a bound: the bound is applied after reading, so unbounded is the
   fast path).
3. **Do one dimension at a time for real trims.** That is enforced; for dry-runs,
   `all` scans sequentially on the same worker, so total time is the sum.
4. **Run scheduled trims off-peak.** The player-count guard exists for the server
   thread, but disk IO still competes with chunk saves. `maxOnlinePlayers = 0` keeps
   trims to empty-server windows.
5. **Watch `TRIMMY_WARNINGS`.** A pile of empty/short region files is harmless and
   aggregated; a growing `skipped_regions` with `failed:` warnings means unreadable
   data that should be investigated before the next real trim.

## Reproducing the benchmark

The probe used for the numbers above lives with the release test harness notes
(`BenchmarkProbe.java`): it builds synthetic regions, then runs the same `TrimJob`
against empty files, an inhabited scan, an unbounded unclaimed scan and an
`inside`-shape skip. Run it with the compiled shared classes:

```text
javac -d classes -cp classes BenchmarkProbe.java
java -cp classes BenchmarkProbe
```

The suite also asserts the important properties so a regression is caught in CI:

- `shortRegionFileIsSkippedWithoutRetryDelay` — one 4-byte region file is skipped in
  under 2 s (the old path took 2.5 s) and the warning is aggregated.
- `manyShortRegionsAggregateIntoOneWarning` — five empty files produce one `(x5)`
  entry.
- `insideTrimNeverOpensRegionsOutsideTheShape` — the far region file is byte-identical
  (never opened).
- `unboundedUnclaimedNeedsNoInhabitedTimeRead` — a region with an undecompressable
  payload is still deleted, proving the scan never reads NBT there.
