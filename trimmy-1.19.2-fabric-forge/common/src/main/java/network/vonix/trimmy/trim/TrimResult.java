package network.vonix.trimmy.trim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    boolean cancelled;

    /**
     * Aggregated scan warnings, e.g. unreadable or empty region files. Each distinct
     * message appears once with a occurrence count, so a world with hundreds of empty
     * region files produces one line instead of hundreds.
     */
    private final Map<String, Integer> warnings = new LinkedHashMap<>();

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

    /** True when the job was cancelled before every region had been processed. */
    public boolean isCancelled() {
        return cancelled;
    }

    /** Cap on distinct warning messages kept in one result. */
    public static final int MAX_DISTINCT_WARNINGS = 12;
    /** Single bucket used once the distinct-warning cap is reached. */
    public static final String FURTHER_WARNINGS_KEY = "further warnings suppressed";

    /**
     * Records one occurrence of a warning. Identical messages are aggregated into a
     * single entry with a count; distinct messages are capped so a pathological world
     * cannot grow the list without bound.
     */
    public void addWarning(final String message) {
        final String text = message == null ? "unknown warning" : message.trim();
        if (text.isEmpty()) {
            return;
        }
        synchronized (warnings) {
            final Integer existing = warnings.get(text);
            if (existing != null) {
                warnings.put(text, existing + 1);
                return;
            }
            if (warnings.size() < MAX_DISTINCT_WARNINGS) {
                warnings.put(text, 1);
            } else {
                // One shared bucket: the cap must not grow with the number of distinct
                // messages, otherwise it is not a cap.
                warnings.merge(FURTHER_WARNINGS_KEY, 1, Integer::sum);
            }
        }
    }

    /**
     * The aggregated warnings: one entry per distinct message, rendered as
     * {@code message (xN)} when it occurred more than once. At most
     * {@value #MAX_DISTINCT_WARNINGS} entries.
     */
    public List<String> getWarnings() {
        final List<String> out = new ArrayList<>();
        synchronized (warnings) {
            for (final Map.Entry<String, Integer> entry : warnings.entrySet()) {
                final int count = entry.getValue();
                out.add(count > 1 ? entry.getKey() + " (x" + count + ")" : entry.getKey());
            }
        }
        return out;
    }

    /** Total number of warning occurrences across all distinct messages. */
    public int getWarningCount() {
        synchronized (warnings) {
            int total = 0;
            for (final int count : warnings.values()) {
                total += count;
            }
            return total;
        }
    }
}
