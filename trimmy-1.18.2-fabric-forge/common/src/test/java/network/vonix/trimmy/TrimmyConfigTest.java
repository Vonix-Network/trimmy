package network.vonix.trimmy;

import network.vonix.trimmy.dimension.DimensionPolicy;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The configuration is TOML and carries the dimension denylist. A broken file must fail
 * closed: defaults are used and every dimension is refused until the file is fixed.
 */
public class TrimmyConfigTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private Path configDir() throws IOException {
        return temporaryFolder.newFolder("config").toPath();
    }

    @Test
    public void defaultFileIsWrittenAsToml() throws IOException {
        final Path dir = configDir();
        final TrimmyConfig config = TrimmyConfig.load(dir);
        final Path file = dir.resolve("trimmy.toml");
        assertTrue("config file must exist", Files.exists(file));
        final String text = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(text, text.contains("inhabitedTimeTicks = 6000"));
        assertTrue(text, text.contains("confirmTimeoutSeconds = 60"));
        assertTrue(text, text.contains("deniedDimensions = []"));
        assertEquals(6000, config.getInhabitedTimeTicks());
        assertEquals(60, config.getConfirmTimeoutSeconds());
        assertFalse(config.isConfigBroken());
    }

    @Test
    public void deniedDimensionsAreReadFromToml() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.toml"),
                "inhabitedTimeTicks = 1200\n"
                        + "confirmTimeoutSeconds = 120\n"
                        + "deniedDimensions = [\"minecraft:the_end\", \"somemod:keep_me\"]\n",
                StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertEquals(1200, config.getInhabitedTimeTicks());
        assertEquals(120, config.getConfirmTimeoutSeconds());
        assertEquals(2, config.getDeniedDimensions().size());
        assertTrue(config.getDeniedDimensions().contains("minecraft:the_end"));
        assertFalse(config.isConfigBroken());

        final DimensionPolicy policy = config.toDimensionPolicy();
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("minecraft:the_end"));
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("somemod:keep_me"));
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("minecraft:overworld"));
    }

    @Test
    public void commentsAndBlankLinesAreIgnored() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.toml"),
                "# Trimmy configuration.\n"
                        + "\n"
                        + "inhabitedTimeTicks = 42 # inline comment\n"
                        + "deniedDimensions = [\n"
                        + "  \"a\",  # first\n"
                        + "  \"b\",\n"
                        + "]\n",
                StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertEquals(42, config.getInhabitedTimeTicks());
        assertEquals(2, config.getDeniedDimensions().size());
    }

    @Test
    public void brokenConfigFailsClosedAndRefusesEveryDimension() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.toml"), "this is not = = valid toml\n",
                StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertTrue("config must be marked broken", config.isConfigBroken());
        assertEquals(6000, config.getInhabitedTimeTicks());
        assertEquals(60, config.getConfirmTimeoutSeconds());
        final DimensionPolicy policy = config.toDimensionPolicy();
        assertEquals(DimensionPolicy.Decision.CONFIG_ERROR, policy.decide("minecraft:overworld"));
        assertEquals(DimensionPolicy.Decision.CONFIG_ERROR, policy.decide("minecraft:the_nether"));
    }

    @Test
    public void wrongTypeIsTreatedAsBroken() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.toml"), "inhabitedTimeTicks = \"lots\"\n",
                StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertTrue(config.isConfigBroken());
    }

    @Test
    public void legacyJsonConfigIsMigratedOnce() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.json"),
                "{\"inhabitedTimeTicks\": 999, \"confirmTimeoutSeconds\": 30}", StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertEquals(999, config.getInhabitedTimeTicks());
        assertEquals(30, config.getConfirmTimeoutSeconds());
        assertTrue("migrated toml must exist", Files.exists(dir.resolve("trimmy.toml")));
        final String text = Files.readString(dir.resolve("trimmy.toml"), StandardCharsets.UTF_8);
        assertTrue(text, text.contains("inhabitedTimeTicks = 999"));
    }

    @Test
    public void outOfRangeValuesAreClamped() throws IOException {
        final Path dir = configDir();
        Files.writeString(dir.resolve("trimmy.toml"),
                "inhabitedTimeTicks = -5\nconfirmTimeoutSeconds = 9999\n", StandardCharsets.UTF_8);
        final TrimmyConfig config = TrimmyConfig.load(dir);
        assertEquals(0, config.getInhabitedTimeTicks());
        assertEquals(600, config.getConfirmTimeoutSeconds());
    }

    @Test
    public void savedConfigRoundTripsThroughToml() throws IOException {
        final Path dir = configDir();
        final TrimmyConfig config = TrimmyConfig.load(dir);
        config.deniedDimensions.add("minecraft:the_end");
        config.allowedDimensions.add("somemod:resource_world");
        config.allowUnknownDimensions = true;
        config.save();

        final TrimmyConfig reloaded = TrimmyConfig.load(dir);
        assertEquals(1, reloaded.getDeniedDimensions().size());
        assertTrue(reloaded.getDeniedDimensions().contains("minecraft:the_end"));
        assertEquals(1, reloaded.getAllowedDimensions().size());
        assertTrue(reloaded.isAllowUnknownDimensions());
        assertFalse(reloaded.isConfigBroken());
    }
}
