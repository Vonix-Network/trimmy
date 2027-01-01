package network.vonix.trimmy.trim;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GriefPreventionClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void readsGriefPreventionYamlClaimsForWorldIncludingNegativeCoordinates() throws IOException {
        final Path plugins = temporaryFolder.newFolder("plugins").toPath();
        final Path claimsDir = plugins.resolve("GriefPreventionData/ClaimData");
        Files.createDirectories(claimsDir);
        Files.writeString(claimsDir.resolve("1.yml"),
                "Lesser Boundary Corner: survival;-20;60;-1\n"
                        + "Greater Boundary Corner: survival;-1;70;15\n"
                        + "Owner: 11111111-1111-1111-1111-111111111111\n");
        Files.writeString(claimsDir.resolve("2.yml"),
                "Lesser Boundary Corner: creative;0;60;0\n"
                        + "Greater Boundary Corner: creative;15;70;15\n");
        Files.writeString(claimsDir.resolve("3.yml"),
                "\"Lesser Boundary Corner\": \"survival;32;60;32\"\n"
                        + "\"Greater Boundary Corner\": \"survival;47;70;47\"\n");

        final GriefPreventionClaims survival = GriefPreventionClaims.load(plugins, "survival");
        assertTrue(survival.isClaimed(-2, -1));
        assertTrue(survival.isClaimed(-1, 0));
        assertTrue(survival.isClaimed(2, 2));
        assertFalse(survival.isClaimed(0, 0));
        assertFalse(survival.isClaimed(3, 3));
        assertEquals(2, survival.claimCount());
        assertEquals("griefprevention", survival.providerName());

        final GriefPreventionClaims creative = GriefPreventionClaims.load(plugins, "creative");
        assertTrue(creative.isClaimed(0, 0));
        assertFalse(creative.isClaimed(-1, 0));
        assertEquals(1, creative.claimCount());

        assertTrue(GriefPreventionClaims.load(plugins, "other").isEmpty());
    }

    @Test
    public void missingDirectoryEmptyAndMalformedFailsClosed() throws IOException {
        final Path missing = temporaryFolder.getRoot().toPath().resolve("missing");
        assertTrue(GriefPreventionClaims.load(missing, "world").isEmpty());

        final Path claimsDir = temporaryFolder.newFolder("badplugins", "GriefPreventionData", "ClaimData").toPath();
        Files.writeString(claimsDir.resolve("broken.yml"), "Lesser Boundary Corner: world;1;2;3\n");
        try {
            GriefPreventionClaims.loadDirectory(claimsDir, "world");
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("broken.yml"));
        }
    }
}
