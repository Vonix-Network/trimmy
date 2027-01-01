package network.vonix.trimmy.trim;

/**
 * Pure scheduling state machine for automatic trims. The platform layer (Fabric/Forge/
 * NeoForge/Paper) calls {@link #tick} once per second with the current online player
 * count; the machine returns the action to perform, if any.
 *
 * <p>Semantics:
 * <ul>
 *   <li>The first run happens one full interval after the scheduler is created (or reset),
 *       never immediately on startup.</li>
 *   <li>{@link Action#WARN} fires once, {@code warningMinutes} before the scheduled run, so
 *       operators and players can prepare. With a zero warning window no warning is emitted.</li>
 *   <li>{@link Action#START} fires when the interval elapses and the player guard passes.</li>
 *   <li>When the guard fails (more players online than allowed) the run is postponed by
 *       {@value #GUARD_RETRY_MINUTES} minutes and re-evaluated, instead of waiting a whole
 *       new interval.</li>
 *   <li>While any other trim is running the machine holds its position and re-evaluates
 *       on later ticks; nothing fires while the worker is busy.</li>
 *   <li>While disabled the pending run is pushed forward, so re-enabling the schedule never
 *       triggers an immediate trim.</li>
 * </ul>
 *
 * <p>All parameters are supplied per tick by the caller (typically read fresh from
 * {@code TrimmyConfig}), so {@code /trimmy reload} applies without touching the state.
 */
public final class TrimSchedule {

    /** What the platform layer should do for this tick. */
    public enum Action {
        /** Nothing to do. */
        NONE,
        /** Announce the upcoming scheduled run (once per pending run). */
        WARN,
        /** Start the scheduled trim now; the guard passed and the interval elapsed. */
        START,
        /** The interval elapsed but the player guard failed; postponed. */
        SKIP
    }

    /** Outcome of one scheduler tick. */
    public static final class Decision {
        public final Action action;
        /** Millis since epoch when the run (or postponed run) will next be attempted. */
        public final long nextRunAtMillis;
        /** Non-empty human readable reason for {@link Action#SKIP}. */
        public final String reason;

        Decision(final Action action, final long nextRunAtMillis, final String reason) {
            this.action = action;
            this.nextRunAtMillis = nextRunAtMillis;
            this.reason = reason;
        }
    }

    /** How long a guard-failed run waits before re-checking the player count. */
    public static final long GUARD_RETRY_MINUTES = 5L;

    private long nextRunAtMillis;
    private boolean warned;
    private boolean armed;

    public TrimSchedule(final long nowMillis) {
        this.nextRunAtMillis = nowMillis;
    }

    /** Schedules the next run a full interval from {@code nowMillis}. */
    public void reset(final long nowMillis, final long intervalMinutes) {
        this.nextRunAtMillis = nowMillis + intervalMinutes * 60_000L;
        this.warned = false;
        this.armed = true;
    }

    /** Millis since epoch of the next scheduled run attempt. */
    public long getNextRunAtMillis() {
        return nextRunAtMillis;
    }

    /** True when the warning for the pending run has already been emitted. */
    public boolean hasWarned() {
        return warned;
    }

    /**
     * Advances the machine by one tick.
     *
     * @param nowMillis            current wall-clock millis
     * @param onlinePlayers        players currently on the server
     * @param enabled              schedule enabled in the config
     * @param intervalMinutes      minutes between runs (clamped by the config loader)
     * @param warningMinutes       warning lead time in minutes (0 disables warnings)
     * @param maxOnlinePlayers     maximum allowed online players for the run to start
     * @param jobRunning           true while a trim/status job is in progress
     */
    public Decision tick(final long nowMillis, final int onlinePlayers, final boolean enabled,
                         final long intervalMinutes, final long warningMinutes,
                         final int maxOnlinePlayers, final boolean jobRunning) {
        if (!enabled) {
            // Keep the pending run out of the past so enabling never fires immediately.
            if (nowMillis >= nextRunAtMillis) {
                nextRunAtMillis = nowMillis + intervalMinutes * 60_000L;
                warned = false;
            }
            return new Decision(Action.NONE, nextRunAtMillis, "");
        }
        if (!armed) {
            // First enabled tick: the first run happens one full interval from now, so a
            // server restart or enabling the schedule never triggers an immediate trim.
            armed = true;
            nextRunAtMillis = nowMillis + intervalMinutes * 60_000L;
            warned = false;
            return new Decision(Action.NONE, nextRunAtMillis, "");
        }
        if (jobRunning) {
            return new Decision(Action.NONE, nextRunAtMillis, "");
        }
        if (nowMillis < nextRunAtMillis) {
            final long warningMillis = warningMinutes * 60_000L;
            if (!warned && warningMillis > 0 && nowMillis >= nextRunAtMillis - warningMillis) {
                warned = true;
                return new Decision(Action.WARN, nextRunAtMillis, "");
            }
            return new Decision(Action.NONE, nextRunAtMillis, "");
        }
        // Interval elapsed.
        if (onlinePlayers > maxOnlinePlayers) {
            nextRunAtMillis = nowMillis + GUARD_RETRY_MINUTES * 60_000L;
            warned = false;
            return new Decision(Action.SKIP, nextRunAtMillis,
                    onlinePlayers + " players online (allowed: " + maxOnlinePlayers + ")");
        }
        nextRunAtMillis = nowMillis + intervalMinutes * 60_000L;
        warned = false;
        return new Decision(Action.START, nextRunAtMillis, "");
    }
}
