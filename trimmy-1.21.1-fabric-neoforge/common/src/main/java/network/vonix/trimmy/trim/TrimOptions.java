package network.vonix.trimmy.trim;

import java.util.Locale;

/**
 * Parses the optional tokens after {@code chunky trim <world> <shape> <cx> <cz> <rx> <rz>}:
 * {@code [outside|inside]} {@code [unclaimed]} {@code [<maxTicks>|inhabited=<maxTicks>|inhabited=<min>..<max>]}
 * {@code [dry-run]}.
 *
 * <p>{@code unclaimed} switches the trim to unclaimed-only mode: every chunk in the
 * selection that no claim provider protects is eligible for deletion, regardless of how
 * long it has been inhabited. Without an explicit inhabited bound that means <em>all</em>
 * unclaimed chunks, including long-inhabited player builds that were never claimed, so the
 * command layer warns about it before the operator confirms. Combining {@code unclaimed}
 * with {@code inhabited=<maxTicks>} keeps the inhabited-time bound and only deletes
 * unclaimed chunks at or below that threshold.
 *
 * <p>Without {@code unclaimed} the behaviour is unchanged: the inhabited-time filter decides
 * what is deleted and claimed chunks are skipped.
 */
public final class TrimOptions {
    /**
     * Report value for the inhabited bound when unclaimed mode runs without one. Chosen as a
     * negative number so machine parsers that read {@code threshold_ticks} as an integer keep
     * working; {@code mode=unclaimed} plus {@code inhabited_bound=none} disambiguate it.
     */
    public static final long UNBOUNDED = -1L;

    private final boolean inside;
    private final boolean dryRun;
    private final boolean unclaimed;
    private final boolean inhabitedBounded;
    private final InhabitedTimeFilter inhabitedFilter;

    private TrimOptions(final boolean inside, final boolean dryRun, final boolean unclaimed,
                        final boolean inhabitedBounded, final InhabitedTimeFilter inhabitedFilter) {
        this.inside = inside;
        this.dryRun = dryRun;
        this.unclaimed = unclaimed;
        this.inhabitedBounded = inhabitedBounded;
        this.inhabitedFilter = inhabitedFilter;
    }

    public static TrimOptions parse(final String[] args, final int startIndex, final long defaultMaxTicks) {
        boolean inside = false;
        boolean sideSeen = false;
        boolean dryRun = false;
        boolean unclaimed = false;
        InhabitedTimeFilter filter = null;
        for (int i = startIndex; i < args.length; ++i) {
            final String token = args[i];
            if (token == null || token.isEmpty()) {
                continue;
            }
            final String lower = token.toLowerCase(Locale.ROOT);
            if ("outside".equals(lower)) {
                if (sideSeen) {
                    throw new IllegalArgumentException(token);
                }
                inside = false;
                sideSeen = true;
            } else if ("inside".equals(lower)) {
                if (sideSeen) {
                    throw new IllegalArgumentException(token);
                }
                inside = true;
                sideSeen = true;
            } else if ("unclaimed".equals(lower)) {
                unclaimed = true;
            } else if ("dry-run".equals(lower) || "dryrun".equals(lower) || "dry_run".equals(lower)) {
                dryRun = true;
            } else if (lower.startsWith("inhabited=")) {
                if (filter != null) {
                    throw new IllegalArgumentException(token);
                }
                filter = parseInhabited(token.substring("inhabited=".length()));
            } else if (filter == null) {
                filter = new InhabitedTimeFilter(parseTicks(token));
            } else {
                throw new IllegalArgumentException(token);
            }
        }
        final boolean bounded;
        if (filter == null) {
            if (unclaimed) {
                // Unclaimed mode without an explicit bound deletes every unclaimed chunk.
                filter = new InhabitedTimeFilter(0L, Long.MAX_VALUE);
                bounded = false;
            } else {
                // Unchanged default behaviour: the configured inhabited-time threshold applies.
                filter = new InhabitedTimeFilter(defaultMaxTicks);
                bounded = true;
            }
        } else {
            bounded = true;
        }
        return new TrimOptions(inside, dryRun, unclaimed, bounded, filter);
    }

    private static InhabitedTimeFilter parseInhabited(final String value) {
        final int range = value.indexOf("..");
        if (range < 0) {
            return new InhabitedTimeFilter(parseTicks(value));
        }
        final String min = value.substring(0, range);
        final String max = value.substring(range + 2);
        if (min.isEmpty() && max.isEmpty()) {
            throw new IllegalArgumentException(value);
        }
        final long minTicks = min.isEmpty() ? 0L : parseTicks(min);
        final long maxTicks = max.isEmpty() ? Long.MAX_VALUE : parseTicks(max);
        if (minTicks > maxTicks) {
            throw new IllegalArgumentException(value);
        }
        return new InhabitedTimeFilter(minTicks, maxTicks);
    }

    private static long parseTicks(final String value) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException("empty ticks value");
        }
        final char last = Character.toLowerCase(value.charAt(value.length() - 1));
        long multiplier = 1L;
        String number = value;
        switch (last) {
            case 's':
                multiplier = 20L;
                number = value.substring(0, value.length() - 1);
                break;
            case 'm':
                multiplier = 20L * 60L;
                number = value.substring(0, value.length() - 1);
                break;
            case 'h':
                multiplier = 20L * 60L * 60L;
                number = value.substring(0, value.length() - 1);
                break;
            case 'd':
                multiplier = 20L * 60L * 60L * 24L;
                number = value.substring(0, value.length() - 1);
                break;
            default:
                break;
        }
        try {
            final long ticks = Math.multiplyExact(Long.parseLong(number), multiplier);
            if (ticks < 0) {
                throw new IllegalArgumentException("negative ticks");
            }
            return ticks;
        } catch (final NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException(value);
        }
    }

    public boolean isInside() {
        return inside;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    /** True when the trim targets unclaimed chunks only. */
    public boolean isUnclaimed() {
        return unclaimed;
    }

    /**
     * True when an inhabited-time bound is applied. Always true outside unclaimed mode; in
     * unclaimed mode it is false only when no explicit bound was given, in which case every
     * unclaimed chunk is eligible.
     */
    public boolean isInhabitedBounded() {
        return inhabitedBounded;
    }

    /** True when unclaimed mode runs without an inhabited bound: the dangerous combination. */
    public boolean isUnboundedUnclaimed() {
        return unclaimed && !inhabitedBounded;
    }

    /** Stable mode label used in the report lines: {@code unclaimed} or {@code inhabited}. */
    public String modeName() {
        return unclaimed ? "unclaimed" : "inhabited";
    }

    /**
     * The inhabited bound applied to this trim, or {@link #UNBOUNDED} when unclaimed mode runs
     * without one.
     */
    public long effectiveMaxTicks() {
        return inhabitedBounded ? inhabitedFilter.maxTicks() : UNBOUNDED;
    }

    public InhabitedTimeFilter inhabitedFilter() {
        return inhabitedFilter;
    }
}
