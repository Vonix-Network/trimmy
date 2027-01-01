package network.vonix.trimmy.trim;

import network.vonix.trimmy.data.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Machine-readable trim report, written after every dry-run and real trim. One JSON file
 * per run under the Trimmy config directory, with per-dimension numbers (deleted, kept by
 * inhabited time, skipped claimed, skipped regions, estimated and immediately reclaimable
 * bytes), the skipped dimensions with their policy reasons, the aggregated scan warnings
 * and the backup-hook outcome.
 */
public final class TrimReport {

    /** Result of one dimension in one run. */
    public static final class DimensionEntry {
        public final String dimensionId;
        public final String mode;
        public final long thresholdTicks;
        public final long regionsScanned;
        public final long wholeRegions;
        public final long chunksDeleted;
        public final long keptInhabited;
        public final long skippedClaimed;
        public final long unclaimedEligible;
        public final long skippedRegions;
        public final long estimatedBytes;
        public final long reclaimableBytes;
        public final double elapsedSeconds;
        public final boolean cancelled;
        public final List<String> warnings;

        public DimensionEntry(final String dimensionId, final String mode, final long thresholdTicks,
                              final long regionsScanned, final long wholeRegions, final long chunksDeleted,
                              final long keptInhabited, final long skippedClaimed, final long unclaimedEligible,
                              final long skippedRegions, final long estimatedBytes, final long reclaimableBytes,
                              final double elapsedSeconds, final boolean cancelled, final List<String> warnings) {
            this.dimensionId = dimensionId;
            this.mode = mode;
            this.thresholdTicks = thresholdTicks;
            this.regionsScanned = regionsScanned;
            this.wholeRegions = wholeRegions;
            this.chunksDeleted = chunksDeleted;
            this.keptInhabited = keptInhabited;
            this.skippedClaimed = skippedClaimed;
            this.unclaimedEligible = unclaimedEligible;
            this.skippedRegions = skippedRegions;
            this.estimatedBytes = estimatedBytes;
            this.reclaimableBytes = reclaimableBytes;
            this.elapsedSeconds = elapsedSeconds;
            this.cancelled = cancelled;
            this.warnings = warnings == null ? new ArrayList<>() : new ArrayList<>(warnings);
        }
    }

    /** One dimension the policy refused or skipped, with its reason label. */
    public static final class SkippedDimension {
        public final String dimensionId;
        public final String reason;

        public SkippedDimension(final String dimensionId, final String reason) {
            this.dimensionId = dimensionId;
            this.reason = reason;
        }
    }

    private static final DateTimeFormatter FILE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter ISO =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.ROOT).withZone(ZoneOffset.UTC);

    private TrimReport() {
    }

    /** Builds the JSON document for one run. */
    public static String toJson(final String trimmyVersion, final String triggeredBy, final boolean dryRun,
                                final boolean cancelled, final long startedAtMillis,
                                final String backupSummary, final List<DimensionEntry> dimensions,
                                final List<SkippedDimension> skippedDimensions) {
        final StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"trimmy\": ").append(Json.escape(trimmyVersion)).append(",\n");
        json.append("  \"timestamp\": \"").append(ISO.format(Instant.ofEpochMilli(startedAtMillis))).append("\",\n");
        json.append("  \"triggered_by\": ").append(Json.escape(triggeredBy)).append(",\n");
        json.append("  \"dry_run\": ").append(dryRun).append(",\n");
        json.append("  \"cancelled\": ").append(cancelled).append(",\n");
        json.append("  \"backup\": ").append(Json.escape(backupSummary == null ? "not run" : backupSummary)).append(",\n");

        long chunks = 0, estimated = 0, reclaimable = 0, kept = 0, claimed = 0, skippedRegions = 0, scanned = 0, whole = 0, eligible = 0;
        for (final DimensionEntry d : dimensions) {
            chunks += d.chunksDeleted;
            estimated += d.estimatedBytes;
            reclaimable += d.reclaimableBytes;
            kept += d.keptInhabited;
            claimed += d.skippedClaimed;
            skippedRegions += d.skippedRegions;
            scanned += d.regionsScanned;
            whole += d.wholeRegions;
            eligible += d.unclaimedEligible;
        }
        json.append("  \"totals\": {\n");
        json.append("    \"chunks_deleted\": ").append(chunks).append(",\n");
        json.append("    \"estimated_bytes\": ").append(estimated).append(",\n");
        json.append("    \"reclaimable_bytes\": ").append(reclaimable).append(",\n");
        json.append("    \"kept_inhabited\": ").append(kept).append(",\n");
        json.append("    \"skipped_claimed\": ").append(claimed).append(",\n");
        json.append("    \"unclaimed_eligible\": ").append(eligible).append(",\n");
        json.append("    \"skipped_regions\": ").append(skippedRegions).append(",\n");
        json.append("    \"regions_scanned\": ").append(scanned).append(",\n");
        json.append("    \"whole_regions\": ").append(whole).append("\n");
        json.append("  },\n");

        json.append("  \"dimensions\": [");
        for (int i = 0; i < dimensions.size(); ++i) {
            final DimensionEntry d = dimensions.get(i);
            json.append(i == 0 ? "\n" : ",\n");
            json.append("    {\n");
            json.append("      \"id\": ").append(Json.escape(d.dimensionId)).append(",\n");
            json.append("      \"mode\": ").append(Json.escape(d.mode)).append(",\n");
            json.append("      \"threshold_ticks\": ").append(d.thresholdTicks).append(",\n");
            json.append("      \"regions_scanned\": ").append(d.regionsScanned).append(",\n");
            json.append("      \"whole_regions\": ").append(d.wholeRegions).append(",\n");
            json.append("      \"chunks_deleted\": ").append(d.chunksDeleted).append(",\n");
            json.append("      \"kept_inhabited\": ").append(d.keptInhabited).append(",\n");
            json.append("      \"skipped_claimed\": ").append(d.skippedClaimed).append(",\n");
            json.append("      \"unclaimed_eligible\": ").append(d.unclaimedEligible).append(",\n");
            json.append("      \"skipped_regions\": ").append(d.skippedRegions).append(",\n");
            json.append("      \"estimated_bytes\": ").append(d.estimatedBytes).append(",\n");
            json.append("      \"reclaimable_bytes\": ").append(d.reclaimableBytes).append(",\n");
            json.append("      \"elapsed_seconds\": ").append(String.format(Locale.ROOT, "%.3f", d.elapsedSeconds)).append(",\n");
            json.append("      \"cancelled\": ").append(d.cancelled).append(",\n");
            json.append("      \"warnings\": [");
            for (int w = 0; w < d.warnings.size(); ++w) {
                json.append(w == 0 ? "" : ", ").append(Json.escape(d.warnings.get(w)));
            }
            json.append("]\n");
            json.append("    }");
        }
        json.append(dimensions.isEmpty() ? "" : "\n  ");
        json.append("],\n");

        json.append("  \"skipped_dimensions\": [");
        for (int i = 0; i < skippedDimensions.size(); ++i) {
            final SkippedDimension s = skippedDimensions.get(i);
            json.append(i == 0 ? "\n" : ",\n");
            json.append("    {\"id\": ").append(Json.escape(s.dimensionId))
                    .append(", \"reason\": ").append(Json.escape(s.reason)).append("}");
        }
        json.append(skippedDimensions.isEmpty() ? "" : "\n  ");
        json.append("]\n");
        json.append("}\n");
        return json.toString();
    }

    /**
     * Writes the report into {@code reportsDirectory} as {@code trim-<UTC stamp>.json}.
     *
     * @return the written file's path
     * @throws IOException when the file cannot be written (the caller reports it but the
     *                     trim result itself is unaffected)
     */
    public static Path write(final Path reportsDirectory, final String json, final long startedAtMillis)
            throws IOException {
        Files.createDirectories(reportsDirectory);
        final Path file = reportsDirectory.resolve("trim-" + FILE_STAMP.format(Instant.ofEpochMilli(startedAtMillis)) + ".json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }
}
