package network.vonix.trimmy.trim;

import java.util.Locale;

/**
 * Parses the optional tokens after {@code chunky trim <world> <shape> <cx> <cz> <rx> <rz>}:
 * {@code [outside|inside]} {@code [<maxTicks>|inhabited=<maxTicks>|inhabited=<min>..<max>]} {@code [dry-run]}.
 */
public final class TrimOptions {
    private final boolean inside;
    private final boolean dryRun;
    private final InhabitedTimeFilter inhabitedFilter;

    private TrimOptions(final boolean inside, final boolean dryRun, final InhabitedTimeFilter inhabitedFilter) {
        this.inside = inside;
        this.dryRun = dryRun;
        this.inhabitedFilter = inhabitedFilter;
    }

    public static TrimOptions parse(final String[] args, final int startIndex, final long defaultMaxTicks) {
        boolean inside = false;
        boolean sideSeen = false;
        boolean dryRun = false;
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
        if (filter == null) {
            filter = new InhabitedTimeFilter(defaultMaxTicks);
        }
        return new TrimOptions(inside, dryRun, filter);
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

    public InhabitedTimeFilter inhabitedFilter() {
        return inhabitedFilter;
    }
}
