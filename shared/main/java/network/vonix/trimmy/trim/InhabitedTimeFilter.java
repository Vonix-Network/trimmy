package network.vonix.trimmy.trim;

/**
 * Chunky trim filter: delete only chunks whose InhabitedTime is within the range.
 * The default Claws policy is max 6000 ticks (inclusive), matching the 1.21.1 trim.
 */
public final class InhabitedTimeFilter {
    private final long minTicks;
    private final long maxTicks;

    public InhabitedTimeFilter(final long maxTicks) {
        this(0, maxTicks);
    }

    public InhabitedTimeFilter(final long minTicks, final long maxTicks) {
        if (minTicks < 0 || maxTicks < minTicks) {
            throw new IllegalArgumentException("invalid inhabited time range");
        }
        this.minTicks = minTicks;
        this.maxTicks = maxTicks;
    }

    public boolean matches(final long inhabitedTime) {
        return inhabitedTime >= minTicks && inhabitedTime <= maxTicks;
    }

    public long minTicks() {
        return minTicks;
    }

    public long maxTicks() {
        return maxTicks;
    }
}
