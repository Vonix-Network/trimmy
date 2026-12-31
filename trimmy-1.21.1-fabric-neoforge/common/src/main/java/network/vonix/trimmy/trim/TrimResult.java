package network.vonix.trimmy.trim;

public final class TrimResult {
    long chunksDeleted;
    long estimatedBytes;
    long reclaimableBytes;
    int regionsScanned;
    int wholeRegions;
    int skippedRegions;
    long keptInhabited;
    long skippedClaimed;
    long unclaimedEligible;
    long elapsedMillis;
    boolean dryRun;

    public long getChunksDeleted() {
        return chunksDeleted;
    }

    public long getEstimatedBytes() {
        return estimatedBytes;
    }

    /**
     * Bytes that are immediately reclaimed by removing whole region/POI/entity files and
     * external chunk (.mcc) files. Individual chunk deletions inside a region only zero
     * header entries; the region file is not compacted by Chunky, so those bytes stay
     * allocated on disk until the region is rewritten.
     */
    public long getReclaimableBytes() {
        return reclaimableBytes;
    }

    public int getRegionsScanned() {
        return regionsScanned;
    }

    public int getWholeRegions() {
        return wholeRegions;
    }

    public int getSkippedRegions() {
        return skippedRegions;
    }

    public long getKeptInhabited() {
        return keptInhabited;
    }

    public long getSkippedClaimed() {
        return skippedClaimed;
    }

    /**
     * Existing candidate chunks that no claim provider protects and that pass the inhabited
     * bound, so they are eligible for deletion. Together with {@link #getSkippedClaimed()} and
     * {@link #getKeptInhabited()} this splits the scanned candidate chunks into the three
     * mutually exclusive buckets reported by the dry-run.
     */
    public long getUnclaimedEligible() {
        return unclaimedEligible;
    }

    public long getElapsedMillis() {
        return elapsedMillis;
    }

    public boolean isDryRun() {
        return dryRun;
    }
}
