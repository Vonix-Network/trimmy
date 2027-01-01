package network.vonix.trimmy;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Runs the operator-configured backup command before a real trim (fail-closed: if the
 * hook fails, times out or cannot start, the trim aborts and nothing is deleted) and on
 * demand via {@code /trimmy backup}.
 *
 * <p>The command runs on the Trimmy worker thread, on the server host, with the server's
 * working directory. Output is captured and echoed into the server log so operators can
 * see what the hook did.
 */
public final class BackupRunner {

    /** Result of one hook run. */
    public static final class Result {
        public final boolean success;
        public final boolean timedOut;
        public final int exitCode;
        public final String message;

        Result(final boolean success, final boolean timedOut, final int exitCode, final String message) {
            this.success = success;
            this.timedOut = timedOut;
            this.exitCode = exitCode;
            this.message = message == null ? "" : message;
        }

        /** A one-line summary safe to show in command output. */
        public String summary() {
            if (timedOut) {
                return "backup command timed out";
            }
            if (success) {
                return "backup command completed";
            }
            return "backup command failed with exit code " + exitCode;
        }
    }

    private BackupRunner() {
    }

    /** Runs {@code command} on the host; output is logged. Never throws. */
    public static Result run(final String command, final long timeoutSeconds) {
        if (command == null || command.trim().isEmpty()) {
            return new Result(false, false, -1, "no backup command is configured");
        }
        final List<String> argv = new ArrayList<>();
        final String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            argv.add("cmd.exe");
            argv.add("/c");
            argv.add(command);
        } else {
            argv.add("/bin/sh");
            argv.add("-c");
            argv.add(command);
        }
        final Process process;
        try {
            process = new ProcessBuilder(argv).redirectErrorStream(true).start();
        } catch (final Exception e) {
            TrimmyLog.warn("Backup command could not start: {}", e.getMessage());
            return new Result(false, false, -1, "backup command could not start: " + e.getMessage());
        }
        // Drain output on a daemon thread so a chatty or long-running hook can never block
        // the timeout check (a blocking read would wait for the process to exit).
        final StringBuilder output = new StringBuilder();
        final Thread drainer = new Thread(() -> {
            try (final BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (output) {
                        if (output.length() < 4000) {
                            if (output.length() > 0) {
                                output.append('\n');
                            }
                            output.append(line);
                        }
                    }
                }
            } catch (final Exception ignored) {
                // Output capture is best effort; the exit code decides.
            }
        }, "trimmy-backup-drain");
        drainer.setDaemon(true);
        drainer.start();
        boolean finished = false;
        try {
            finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!finished) {
            process.destroyForcibly();
            try {
                drainer.join(2000L);
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            TrimmyLog.warn("Backup command timed out after {}s: {}", timeoutSeconds, command);
            return new Result(false, true, -1, "backup command timed out after " + timeoutSeconds + "s");
        }
        try {
            drainer.join(5000L);
        } catch (final InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        final int exit = process.exitValue();
        final boolean ok = exit == 0;
        final String captured;
        synchronized (output) {
            captured = output.toString();
        }
        if (ok) {
            TrimmyLog.info("Backup command completed ({}s budget): {}", timeoutSeconds, command);
            if (!captured.isEmpty()) {
                TrimmyLog.info("Backup command output: {}", captured);
            }
        } else {
            TrimmyLog.warn("Backup command failed with exit code {}: {}", exit, command);
            if (!captured.isEmpty()) {
                TrimmyLog.warn("Backup command output: {}", captured);
            }
        }
        return new Result(ok, false, exit, captured);
    }
}
