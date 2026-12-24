package network.vonix.trimmy.trim;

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
import static org.junit.Assert.fail;

public class FlanClaimsTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void readsFlan119FormatWithSubClaimsAdminClaimsAndNegativeCoordinates() throws IOException {
        final Path claims = temporaryFolder.newFolder("world", "data", "claims").toPath();
        // Player claim covering chunk (0,0) with a subclaim covering chunk (2,2)
        Files.writeString(claims.resolve("11111111-1111-1111-1111-111111111111.json"),
                "[{\"ID\":\"aaaa\",\"PosxXzZY\":[0,15,0,15,60],\"Name\":\"home\","
                        + "\"SubClaims\":[{\"ID\":\"bbbb\",\"PosxXzZY\":[32,47,32,47,60],\"Name\":\"farm\"}]}]", StandardCharsets.UTF_8);
        // Claim in negative space spanning chunks (-2,-2) through (-1,-1)
        Files.writeString(claims.resolve("22222222-2222-2222-2222-222222222222.json"),
                "[{\"ID\":\"cccc\",\"PosxXzZY\":[-20,-1,-20,-1,64],\"Name\":\"north\"}]", StandardCharsets.UTF_8);
        // Admin claim file
        Files.writeString(claims.resolve("!AdminClaims.json"),
                "[{\"ID\":\"dddd\",\"PosxXzZY\":[48,63,0,15,60],\"AdminClaim\":true}]", StandardCharsets.UTF_8);

        final FlanClaims flanClaims = FlanClaims.loadDirectory(claims);
        assertEquals(4, flanClaims.getClaimCount());
        assertTrue(flanClaims.isClaimed(0, 0));
        assertFalse(flanClaims.isClaimed(1, 0));
        assertTrue(flanClaims.isClaimed(2, 2));
        assertFalse(flanClaims.isClaimed(3, 2));
        assertTrue(flanClaims.isClaimed(3, 0));
        assertTrue(flanClaims.isClaimed(-1, -1));
        assertTrue(flanClaims.isClaimed(-2, -2));
        assertTrue(flanClaims.isClaimed(-1, -2));
        assertFalse(flanClaims.isClaimed(-3, -2));
        assertFalse(flanClaims.isClaimed(0, 1));
    }

    @Test
    public void missingDirectoryMeansNoClaims() throws IOException {
        final Path missing = temporaryFolder.getRoot().toPath().resolve("does-not-exist");
        final FlanClaims flanClaims = FlanClaims.loadDirectory(missing);
        assertTrue(flanClaims.isEmpty());
        assertEquals(0, flanClaims.getClaimCount());
        assertFalse(flanClaims.isClaimed(0, 0));
    }

    @Test
    public void malformedClaimFileFailsClosed() throws IOException {
        final Path claims = temporaryFolder.newFolder("broken", "data", "claims").toPath();
        Files.writeString(claims.resolve("bad.json"), "[{\"PosxXzZY\":[1,2]}", StandardCharsets.UTF_8);
        try {
            FlanClaims.loadDirectory(claims);
            fail("expected IOException");
        } catch (final IOException expected) {
            assertTrue(expected.getMessage().contains("bad.json"));
        }
    }
}
