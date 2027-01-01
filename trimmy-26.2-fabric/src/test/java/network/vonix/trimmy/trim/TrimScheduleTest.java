package network.vonix.trimmy.trim;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The automatic-trim scheduler: first run one interval after arming, one warning ahead of
 * the run, player-count guard with a short retry, no run while another job is busy, and
 * no immediate run when the schedule is (re-)enabled.
 */
public class TrimScheduleTest {

    private static final long MINUTE = 60_000L;

    @Test
    public void disabledScheduleNeverRuns() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        for (long now = 0; now < 10 * MINUTE; now += MINUTE) {
            final TrimSchedule.Decision decision = schedule.tick(now, 0, false, 60, 5, 0, false);
            assertEquals(TrimSchedule.Action.NONE, decision.action);
        }
    }

    @Test
    public void reEnablingDoesNotFireImmediately() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        // Disabled for two hours: the pending run must be pushed forward, not fired at once.
        schedule.tick(120 * MINUTE, 0, false, 60, 5, 0, false);
        final TrimSchedule.Decision firstEnabled = schedule.tick(121 * MINUTE, 0, true, 60, 5, 0, false);
        assertEquals(TrimSchedule.Action.NONE, firstEnabled.action);
        assertTrue(firstEnabled.nextRunAtMillis > 121 * MINUTE);
    }

    @Test
    public void firstRunHappensOneIntervalAfterArming() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        // Arm with a 60 minute interval.
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(0L, 0, true, 60, 0, 0, false).action);
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(59 * MINUTE, 0, true, 60, 0, 0, false).action);
        final TrimSchedule.Decision start = schedule.tick(60 * MINUTE, 0, true, 60, 0, 0, false);
        assertEquals(TrimSchedule.Action.START, start.action);
        // Next run is a further interval out.
        assertEquals(120 * MINUTE, start.nextRunAtMillis);
    }

    @Test
    public void warningFiresOnceAheadOfTheRun() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.tick(0L, 0, true, 60, 5, 0, false);
        // 54 minutes in: still before the 5-minute warning window (opens at 55).
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(54 * MINUTE, 0, true, 60, 5, 0, false).action);
        // 57 minutes in: inside the warning window -> WARN exactly once.
        assertEquals(TrimSchedule.Action.WARN, schedule.tick(57 * MINUTE, 0, true, 60, 5, 0, false).action);
        assertTrue(schedule.hasWarned());
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(58 * MINUTE, 0, true, 60, 5, 0, false).action);
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(59 * MINUTE, 0, true, 60, 5, 0, false).action);
        assertEquals(TrimSchedule.Action.START, schedule.tick(60 * MINUTE, 0, true, 60, 5, 0, false).action);
        assertFalse("warning flag resets for the next run", schedule.hasWarned());
    }

    @Test
    public void zeroWarningWindowNeverWarns() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.tick(0L, 0, true, 60, 0, 0, false);
        for (long now = MINUTE; now < 60 * MINUTE; now += MINUTE) {
            assertEquals(TrimSchedule.Action.NONE, schedule.tick(now, 0, true, 60, 0, 0, false).action);
        }
        assertEquals(TrimSchedule.Action.START, schedule.tick(60 * MINUTE, 0, true, 60, 0, 0, false).action);
    }

    @Test
    public void playerGuardPostponesByFiveMinutes() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.tick(0L, 0, true, 60, 0, 0, false);
        final TrimSchedule.Decision skip = schedule.tick(60 * MINUTE, 3, true, 60, 0, 0, false);
        assertEquals(TrimSchedule.Action.SKIP, skip.action);
        assertTrue(skip.reason, skip.reason.contains("3 players"));
        assertEquals(65 * MINUTE, skip.nextRunAtMillis);
        // Still busy players: postpone again.
        assertEquals(TrimSchedule.Action.SKIP, schedule.tick(65 * MINUTE, 1, true, 60, 0, 0, false).action);
        // Server empty: the postponed run starts.
        assertEquals(TrimSchedule.Action.START, schedule.tick(70 * MINUTE, 0, true, 60, 0, 0, false).action);
    }

    @Test
    public void playerGuardAllowsConfiguredPlayerCount() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.tick(0L, 0, true, 60, 0, 2, false);
        // maxOnlinePlayers = 2 allows up to two players.
        assertEquals(TrimSchedule.Action.START, schedule.tick(60 * MINUTE, 2, true, 60, 0, 2, false).action);
    }

    @Test
    public void runningJobHoldsTheRun() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.tick(0L, 0, true, 60, 0, 0, false);
        assertEquals(TrimSchedule.Action.NONE,
                schedule.tick(60 * MINUTE, 0, true, 60, 0, 0, true).action);
        // Once the job finishes the pending run still fires.
        assertEquals(TrimSchedule.Action.START,
                schedule.tick(61 * MINUTE, 0, true, 60, 0, 0, false).action);
    }

    @Test
    public void resetRestartsTheInterval() {
        final TrimSchedule schedule = new TrimSchedule(0L);
        schedule.reset(10 * MINUTE, 30);
        assertEquals(40 * MINUTE, schedule.getNextRunAtMillis());
        assertEquals(TrimSchedule.Action.NONE, schedule.tick(39 * MINUTE, 0, true, 30, 0, 0, false).action);
        // 39 minutes is before the run; at 41 the run fires (next run pushed to 71).
        assertEquals(TrimSchedule.Action.START, schedule.tick(41 * MINUTE, 0, true, 30, 0, 0, false).action);
        assertEquals(71 * MINUTE, schedule.getNextRunAtMillis());
    }
}
