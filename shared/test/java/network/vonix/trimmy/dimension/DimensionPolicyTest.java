package network.vonix.trimmy.dimension;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The dimension policy is the gate that stops Trimmy from deleting player data, so it
 * must refuse anything it cannot confidently recognise as an ordinary world dimension.
 */
public class DimensionPolicyTest {

    private static DimensionPolicy strict(final String... denied) {
        return new DimensionPolicy(Arrays.asList(denied), Collections.<String>emptyList());
    }

    @Test
    public void vanillaDimensionsAreAlwaysTrimmable() {
        final DimensionPolicy policy = strict();
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("minecraft:overworld"));
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("minecraft:the_nether"));
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("minecraft:the_end"));
    }

    @Test
    public void deniedDimensionIsRefusedEvenWhenItLooksNormal() {
        final DimensionPolicy policy = strict("minecraft:the_end");
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("minecraft:the_end"));
        assertTrue(policy.decide("minecraft:the_end").isHardRefusal());
    }

    @Test
    public void deniedDimensionMatchesRegardlessOfNamespaceOrDashStyle() {
        final DimensionPolicy policy = strict("minecraft:the-nether");
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("minecraft:the_nether"));
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("the_nether"));
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("THE_NETHER"));
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("minecraft:the-nether"));
    }

    @Test
    public void deniedDimensionMatchesTheBarePathToo() {
        final DimensionPolicy policy = strict("the_end");
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("minecraft:the_end"));
    }

    @Test
    public void personalDimensionsAreSkippedWithoutAnyConfig() {
        final DimensionPolicy policy = strict();
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("compactmachines:player_machine"));
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("pocketdimension:player_1234"));
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("minecraft:player_9f8a7b6c"));
    }

    @Test
    public void dimensionCarryingAPlayerUuidIsTreatedAsPersonal() {
        final DimensionPolicy policy = strict();
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("somemod:550e8400-e29b-41d4-a716-446655440000"));
        assertTrue(DimensionPolicy.isPersonal("somemod:550e8400-e29b-41d4-a716-446655440000"));
    }

    @Test
    public void unknownDimensionsAreSkippedByDefault() {
        final DimensionPolicy policy = strict();
        assertEquals(DimensionPolicy.Decision.UNKNOWN_DIMENSION, policy.decide("somemod:resource_world"));
        assertFalse(policy.decide("somemod:resource_world").isAllowed());
    }

    @Test
    public void unknownDimensionsCanBeAllowedExplicitly() {
        final DimensionPolicy policy = new DimensionPolicy(
                Collections.<String>emptyList(), Arrays.asList("somemod:resource_world"), false, false);
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("somemod:resource_world"));
    }

    @Test
    public void allowedListCannotOverrideTheDenylist() {
        final DimensionPolicy policy = new DimensionPolicy(
                Arrays.asList("somemod:world"), Arrays.asList("somemod:world"), false, false);
        assertEquals(DimensionPolicy.Decision.DENIED_BY_CONFIG, policy.decide("somemod:world"));
    }

    @Test
    public void allowedListCannotOverridePersonalDetection() {
        final DimensionPolicy policy = new DimensionPolicy(
                Collections.<String>emptyList(), Arrays.asList("compactmachines:player_machine"), false, false);
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("compactmachines:player_machine"));
    }

    @Test
    public void allowUnknownDimensionsOpensUnrecognisedOnesOnly() {
        final DimensionPolicy policy = new DimensionPolicy(
                Collections.<String>emptyList(), Collections.<String>emptyList(), true, false);
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("somemod:resource_world"));
        assertEquals(DimensionPolicy.Decision.PERSONAL_DIMENSION,
                policy.decide("compactmachines:player_machine"));
        assertEquals(DimensionPolicy.Decision.ALLOWED, policy.decide("minecraft:overworld"));
    }

    @Test
    public void brokenConfigurationRefusesEveryDimension() {
        final DimensionPolicy policy = new DimensionPolicy(
                Collections.<String>emptyList(), Arrays.asList("minecraft:overworld"), true, true);
        assertEquals(DimensionPolicy.Decision.CONFIG_ERROR, policy.decide("minecraft:overworld"));
        assertEquals(DimensionPolicy.Decision.CONFIG_ERROR, policy.decide("minecraft:the_nether"));
        assertTrue(policy.decide("minecraft:overworld").isHardRefusal());
        assertTrue(policy.isConfigBroken());
    }

    @Test
    public void emptyDimensionIdIsTreatedAsUnknown() {
        final DimensionPolicy policy = strict();
        assertEquals(DimensionPolicy.Decision.UNKNOWN_DIMENSION, policy.decide(""));
        assertEquals(DimensionPolicy.Decision.UNKNOWN_DIMENSION, policy.decide(null));
    }

    @Test
    public void descriptionsNameTheDimensionAndTheReason() {
        final DimensionPolicy policy = strict("minecraft:the_end");
        final String denied = policy.describe(policy.decide("minecraft:the_end"), "minecraft:the_end");
        assertTrue(denied, denied.contains("minecraft:the_end"));
        assertTrue(denied, denied.contains("deniedDimensions"));

        final String personal = policy.describe(policy.decide("compactmachines:player_machine"),
                "compactmachines:player_machine");
        assertTrue(personal, personal.contains("compactmachines:player_machine"));
        assertTrue(personal, personal.contains("personal"));

        final String unknown = policy.describe(policy.decide("somemod:weird"), "somemod:weird");
        assertTrue(unknown, unknown.contains("allowedDimensions"));
    }

    @Test
    public void matchKeyStripsNamespaceAndNormalisesDashes() {
        assertEquals("the_nether", DimensionPolicy.matchKey("minecraft:the-nether"));
        assertEquals("the_nether", DimensionPolicy.matchKey("the_nether"));
        assertEquals("overworld", DimensionPolicy.matchKey("MINECRAFT:OVERWORLD"));
    }

    @Test
    public void isVanillaRecognisesTheThreeDefaultDimensions() {
        assertTrue(DimensionPolicy.isVanilla("minecraft:overworld"));
        assertTrue(DimensionPolicy.isVanilla("minecraft:the_nether"));
        assertTrue(DimensionPolicy.isVanilla("minecraft:the_end"));
        assertFalse(DimensionPolicy.isVanilla("somemod:world"));
    }
}
