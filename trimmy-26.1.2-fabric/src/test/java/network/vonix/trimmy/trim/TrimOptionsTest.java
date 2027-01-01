package network.vonix.trimmy.trim;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TrimOptionsTest {
    private static String[] args(final String... trailing) {
        final String[] base = {"trim", "minecraft:overworld", "square", "0", "0", "0", "0"};
        final String[] result = new String[base.length + trailing.length];
        System.arraycopy(base, 0, result, 0, base.length);
        System.arraycopy(trailing, 0, result, base.length, trailing.length);
        return result;
    }

    @Test
    public void defaultThresholdAndOutsideAndNotDryRun() {
        final TrimOptions options = TrimOptions.parse(args(), 7, 6000);
        assertFalse(options.isInside());
        assertFalse(options.isDryRun());
        assertEquals(6000, options.inhabitedFilter().maxTicks());
        assertEquals(0, options.inhabitedFilter().minTicks());
        assertTrue(options.inhabitedFilter().matches(6000));
        assertTrue(options.inhabitedFilter().matches(0));
        assertFalse(options.inhabitedFilter().matches(6001));
    }

    @Test
    public void parses121CommandStyleAndDryRun() {
        final TrimOptions options = TrimOptions.parse(args("outside", "6000", "dry-run"), 7, 6000);
        assertFalse(options.isInside());
        assertTrue(options.isDryRun());
        assertEquals(6000, options.inhabitedFilter().maxTicks());
    }

    @Test
    public void parsesInhabitedKeyValueAndRangeAndUnits() {
        assertEquals(6000, TrimOptions.parse(args("outside", "inhabited=6000"), 7, 6000).inhabitedFilter().maxTicks());
        assertEquals(6000, TrimOptions.parse(args("outside", "inhabited=..6000"), 7, 6000).inhabitedFilter().maxTicks());
        assertEquals(6000, TrimOptions.parse(args("outside", "inhabited=5m"), 7, 6000).inhabitedFilter().maxTicks());
        final TrimOptions range = TrimOptions.parse(args("inside", "inhabited=100..200"), 7, 6000);
        assertTrue(range.isInside());
        assertEquals(100, range.inhabitedFilter().minTicks());
        assertEquals(200, range.inhabitedFilter().maxTicks());
        assertFalse(range.inhabitedFilter().matches(99));
        assertTrue(range.inhabitedFilter().matches(100));
        assertTrue(range.inhabitedFilter().matches(200));
        assertFalse(range.inhabitedFilter().matches(201));
    }

    @Test
    public void explicitThresholdOverridesConfigDefault() {
        assertEquals(1234, TrimOptions.parse(args("outside", "1234"), 7, 6000).inhabitedFilter().maxTicks());
    }

    @Test
    public void rejectsUnknownTokensAndBadValues() {
        for (final String[] bad : new String[][]{
                args("outside", "6000", "nonsense"),
                args("outside", "inhabited=-5"),
                args("outside", "inhabited=10..5"),
                args("outside", "6000", "7000"),
                args("outside", "inside")
        }) {
            try {
                TrimOptions.parse(bad, 7, 6000);
                fail("expected rejection");
            } catch (final IllegalArgumentException expected) {
                // expected
            }
        }
    }

    @Test
    public void defaultBehaviourIsUnchangedWithoutUnclaimedFlag() {
        final TrimOptions options = TrimOptions.parse(args("outside"), 7, 6000);
        assertFalse("unclaimed mode must be opt-in", options.isUnclaimed());
        assertEquals("inhabited", options.modeName());
        assertTrue(options.isInhabitedBounded());
        assertFalse(options.isUnboundedUnclaimed());
        assertEquals(6000, options.effectiveMaxTicks());
        assertTrue(options.inhabitedFilter().matches(6000));
        assertFalse(options.inhabitedFilter().matches(6001));
    }

    @Test
    public void unclaimedWithoutBoundDisablesTheInhabitedLimit() {
        final TrimOptions options = TrimOptions.parse(args("outside", "unclaimed"), 7, 6000);
        assertTrue(options.isUnclaimed());
        assertEquals("unclaimed", options.modeName());
        assertFalse("no explicit bound means no inhabited limit", options.isInhabitedBounded());
        assertTrue(options.isUnboundedUnclaimed());
        assertEquals(TrimOptions.UNBOUNDED, options.effectiveMaxTicks());
        // The default threshold must not leak into unbounded unclaimed mode.
        assertTrue(options.inhabitedFilter().matches(Long.MAX_VALUE));
    }

    @Test
    public void unclaimedCombinesWithAnInhabitedBound() {
        final TrimOptions options = TrimOptions.parse(args("outside", "unclaimed", "inhabited=6000"), 7, 6000);
        assertTrue(options.isUnclaimed());
        assertTrue(options.isInhabitedBounded());
        assertFalse(options.isUnboundedUnclaimed());
        assertEquals(6000, options.effectiveMaxTicks());
        assertTrue(options.inhabitedFilter().matches(6000));
        assertFalse(options.inhabitedFilter().matches(6001));
    }

    @Test
    public void unclaimedAcceptsBareTicksAsAnExplicitBound() {
        final TrimOptions options = TrimOptions.parse(args("outside", "unclaimed", "1234"), 7, 6000);
        assertTrue(options.isUnclaimed());
        assertTrue(options.isInhabitedBounded());
        assertEquals(1234, options.effectiveMaxTicks());
    }

    @Test
    public void unclaimedIsOrderIndependentAndWorksWithDryRun() {
        final TrimOptions options = TrimOptions.parse(args("dry-run", "unclaimed", "inside"), 7, 6000);
        assertTrue(options.isUnclaimed());
        assertTrue(options.isDryRun());
        assertTrue(options.isInside());
        assertFalse(options.isInhabitedBounded());
    }

    @Test
    public void unclaimedRejectsTwoInhabitedBoundsLikeOtherModes() {
        try {
            TrimOptions.parse(args("unclaimed", "6000", "7000"), 7, 6000);
            fail("expected rejection");
        } catch (final IllegalArgumentException expected) {
            // expected
        }
    }
}
