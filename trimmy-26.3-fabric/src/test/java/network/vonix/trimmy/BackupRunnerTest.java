package network.vonix.trimmy;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * The pre-trim backup hook is fail-closed: only a zero exit code lets a real trim start;
 * a failing, missing or timed-out hook aborts it.
 */
public class BackupRunnerTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static boolean posix() {
        return !System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    @Test
    public void emptyCommandIsRefusedWithoutRunning() {
        final BackupRunner.Result result = BackupRunner.run("  ", 10L);
        assertFalse(result.success);
        assertTrue(result.message, result.message.contains("no backup command"));
    }

    @Test
    public void successfulHookReportsSuccess() {
        if (!posix()) {
            return;
        }
        final BackupRunner.Result result = BackupRunner.run("true", 10L);
        assertTrue(result.summary(), result.success);
        assertFalse(result.timedOut);
        assertTrue(result.summary().contains("completed"));
    }

    @Test
    public void failingHookIsReportedAsFailure() {
        if (!posix()) {
            return;
        }
        final BackupRunner.Result result = BackupRunner.run("exit 3", 10L);
        assertFalse(result.success);
        assertFalse(result.timedOut);
        assertTrue(result.summary(), result.summary().contains("exit code 3"));
    }

    @Test
    public void hookOutputIsCaptured() {
        if (!posix()) {
            return;
        }
        final BackupRunner.Result result = BackupRunner.run("echo backed-up-ok", 10L);
        assertTrue(result.success);
        assertTrue(result.message, result.message.contains("backed-up-ok"));
    }

    @Test
    public void hookCanWriteTheBackupFile() throws IOException {
        if (!posix()) {
            return;
        }
        final Path target = temporaryFolder.newFolder("backups").toPath().resolve("world.tar");
        final BackupRunner.Result result = BackupRunner.run("echo data > '" + target + "'", 10L);
        assertTrue(result.summary(), result.success);
        assertTrue("the hook must actually run on the host", Files.isRegularFile(target));
    }

    @Test
    public void timedOutHookIsKilledAndFails() {
        if (!posix()) {
            return;
        }
        final long start = System.currentTimeMillis();
        final BackupRunner.Result result = BackupRunner.run("sleep 30", 1L);
        final long elapsed = System.currentTimeMillis() - start;
        assertFalse(result.success);
        assertTrue(result.timedOut);
        assertTrue(result.summary(), result.summary().contains("timed out"));
        assertTrue("timeout must return promptly (took " + elapsed + "ms)", elapsed < 10_000L);
    }

    @Test
    public void resultSummaryIsNeverNull() {
        final BackupRunner.Result result = BackupRunner.run("", 1L);
        assertNotNull(result.summary());
    }
}
