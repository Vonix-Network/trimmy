package network.vonix.trimmy.trim;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The JSON report carries the per-dimension numbers and the skipped-dimension reasons,
 * and is written as one file per run.
 */
public class TrimReportTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static TrimReport.DimensionEntry entry(final String id, final long deleted, final long kept,
                                                   final long claimed) {
        return new TrimReport.DimensionEntry(id, "inhabited", 6000L, 2L, 1L, deleted, kept, claimed,
                7L, 0L, 4096L, 2048L, 0.5D, false, Collections.singletonList("region r.1.0.mca failed: boom"));
    }

    @Test
    public void jsonContainsPerDimensionAndTotals() {
        final List<TrimReport.DimensionEntry> entries = Arrays.asList(
                entry("minecraft:overworld", 10L, 3L, 2L),
                entry("minecraft:the_nether", 5L, 1L, 0L));
        final List<TrimReport.SkippedDimension> skipped = Arrays.asList(
                new TrimReport.SkippedDimension("minecraft:the_end", "denied_by_config"),
                new TrimReport.SkippedDimension("compactmachines:player_machine", "personal_dimension"));
        final String json = TrimReport.toJson("1.6.0", "scheduled", true, false,
                1_767_225_600_000L, "backup command completed", entries, skipped);

        assertTrue(json, json.contains("\"trimmy\": \"1.6.0\""));
        assertTrue(json, json.contains("\"triggered_by\": \"scheduled\""));
        assertTrue(json, json.contains("\"dry_run\": true"));
        assertTrue(json, json.contains("\"cancelled\": false"));
        assertTrue(json, json.contains("\"backup\": \"backup command completed\""));
        assertTrue(json, json.contains("\"chunks_deleted\": 15"));
        assertTrue(json, json.contains("\"kept_inhabited\": 4"));
        assertTrue(json, json.contains("\"skipped_claimed\": 2"));
        assertTrue(json, json.contains("\"id\": \"minecraft:overworld\""));
        assertTrue(json, json.contains("\"id\": \"minecraft:the_nether\""));
        assertTrue(json, json.contains("\"id\": \"minecraft:the_end\""));
        assertTrue(json, json.contains("\"reason\": \"denied_by_config\""));
        assertTrue(json, json.contains("\"reason\": \"personal_dimension\""));
        assertTrue(json, json.contains("region r.1.0.mca failed: boom"));
        assertTrue(json, json.contains("\"estimated_bytes\": 8192"));
        assertTrue(json, json.contains("\"reclaimable_bytes\": 4096"));
    }

    @Test
    public void warningTextIsEscaped() {
        final TrimReport.DimensionEntry entry = new TrimReport.DimensionEntry(
                "minecraft:overworld", "inhabited", 6000L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0.0D,
                false, Collections.singletonList("odd \"quoted\" warning"));
        final String json = TrimReport.toJson("1.6.0", "command", true, false, 0L, "not run",
                Collections.singletonList(entry), Collections.<TrimReport.SkippedDimension>emptyList());
        assertTrue(json, json.contains("odd \\\"quoted\\\" warning"));
    }

    @Test
    public void writesOneFilePerRun() throws IOException {
        final Path reports = temporaryFolder.newFolder("reports").toPath();
        final String json = TrimReport.toJson("1.6.0", "confirm", false, false, 1_767_225_600_000L,
                "not run", Collections.singletonList(entry("minecraft:overworld", 1L, 0L, 0L)),
                Collections.<TrimReport.SkippedDimension>emptyList());
        final Path file = TrimReport.write(reports, json, 1_767_225_600_000L);
        assertTrue(Files.isRegularFile(file));
        assertTrue(file.getFileName().toString().startsWith("trim-"));
        assertTrue(file.getFileName().toString().endsWith(".json"));
        assertEquals(json, new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
    }
}
