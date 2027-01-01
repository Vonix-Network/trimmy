package network.vonix.trimmy.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import network.vonix.trimmy.BackupRunner;
import network.vonix.trimmy.TrimmyConfig;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.TrimmyLog;
import network.vonix.trimmy.dimension.DimensionPolicy;
import network.vonix.trimmy.dimension.DimensionSelection;
import network.vonix.trimmy.platform.WorldTarget;
import network.vonix.trimmy.trim.ClaimIndex;
import network.vonix.trimmy.trim.InhabitedTimeFilter;
import network.vonix.trimmy.trim.TrimJob;
import network.vonix.trimmy.trim.TrimOptions;
import network.vonix.trimmy.trim.TrimReport;
import network.vonix.trimmy.trim.TrimResult;
import network.vonix.trimmy.trim.TrimSchedule;
import network.vonix.trimmy.trim.TrimShape;
import network.vonix.trimmy.trim.TrimShapes;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@code /trimmy} command tree. Server console/op only (permission level 4).
 *
 * <p>Syntax:
 * <pre>
 * /trimmy status
 * /trimmy trim &lt;dimension|all&gt; &lt;shape&gt; &lt;centerX&gt; &lt;centerZ&gt; &lt;radiusX&gt; &lt;radiusZ&gt; [outside|inside]
 *          [unclaimed] [&lt;maxTicks&gt;|inhabited=&lt;max&gt;|inhabited=&lt;min&gt;..&lt;max&gt;] [dry-run]
 * /trimmy confirm
 * /trimmy cancel   — clears the pending trim AND stops a running job safely
 * /trimmy backup   — runs the configured backup hook on demand
 * /trimmy reload
 * </pre>
 *
 * <p>Also hosts the scheduler glue: the platform entry registers
 * {@link #onServerTick} every tick; it is throttled to once per second and drives the
 * configured scheduled trims (warnings, player-count guard, dry-run option).
 */
public final class TrimmyCommand {
    private static final long PROGRESS_INTERVAL_MILLIS = 10_000L;
    private static final long TICK_THROTTLE_MILLIS = 1_000L;
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    /** Set by /trimmy cancel; consumed by the running trim between dimensions. */
    private static final AtomicBoolean CANCEL_REQUESTED = new AtomicBoolean(false);
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        final Thread thread = new Thread(runnable, "trimmy-worker");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile PendingTrim pending;
    /** The trim job currently executing on the worker thread, if any. */
    private static volatile TrimJob activeJob;
    private static final TrimSchedule SCHEDULE = new TrimSchedule(System.currentTimeMillis());
    private static volatile long lastTickMillis = 0L;

    private TrimmyCommand() {
    }

    public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("trimmy")
                .requires(source -> {
                    if (!source.isPlayer()) {
                        return true;
                    }
                    return source.permissions() instanceof net.minecraft.server.permissions.LevelBasedPermissionSet perms
                            && perms.level().isEqualOrHigherThan(net.minecraft.server.permissions.PermissionLevel.byId(4));
                })
                .executes(context -> {
                    send(context.getSource(), "Trimmy " + TrimmyCore.VERSION + " — /trimmy status | trim <dimension|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run] | confirm | cancel | backup | reload");
                    return 1;
                })
                .then(Commands.literal("status").executes(TrimmyCommand::status))
                .then(Commands.literal("reload").executes(TrimmyCommand::reload))
                .then(Commands.literal("cancel").executes(TrimmyCommand::cancel))
                .then(Commands.literal("backup").executes(TrimmyCommand::backup))
                .then(Commands.literal("confirm").executes(TrimmyCommand::confirm))
                .then(Commands.literal("trim")
                        .then(Commands.argument("args", StringArgumentType.greedyString())
                                .executes(TrimmyCommand::trim))));
    }

    /** Resets the schedule so the first automatic run is one full interval from now. */
    public static void resetSchedule() {
        SCHEDULE.reset(System.currentTimeMillis(), TrimmyCore.getConfig().getScheduleIntervalMinutes());
    }

    /**
     * Scheduler glue, registered on the server tick by the platform entry and throttled
     * to once per second. Never throws: a scheduler problem must never break the server.
     */
    public static void onServerTick(final MinecraftServer server) {
        final long now = System.currentTimeMillis();
        if (now - lastTickMillis < TICK_THROTTLE_MILLIS) {
            return;
        }
        lastTickMillis = now;
        try {
            final TrimmyConfig config = TrimmyCore.getConfig();
            final int players = server.getPlayerList().getPlayerCount();
            final TrimSchedule.Decision decision = SCHEDULE.tick(now, players,
                    config.isScheduleEnabled(), config.getScheduleIntervalMinutes(),
                    config.getScheduleWarningMinutes(), config.getScheduleMaxOnlinePlayers(),
                    RUNNING.get());
            if (decision.action == TrimSchedule.Action.WARN) {
                final long minutes = Math.max(1L, (decision.nextRunAtMillis - now + 59_999L) / 60_000L);
                broadcast(server, "Scheduled trim of " + scheduleTargetDescription(config)
                        + " starts in about " + minutes + " minute(s) ("
                        + (config.isScheduleDryRun() ? "dry-run" : "REAL deletion")
                        + "). It only runs while at most " + config.getScheduleMaxOnlinePlayers()
                        + " player(s) are online.");
            } else if (decision.action == TrimSchedule.Action.SKIP) {
                TrimmyLog.info("Scheduled trim postponed ({}); retrying at the next check", decision.reason);
            } else if (decision.action == TrimSchedule.Action.START) {
                if (RUNNING.compareAndSet(false, true)) {
                    WORKER.submit(() -> {
                        try {
                            runScheduled(server);
                        } finally {
                            RUNNING.set(false);
                        }
                    });
                } else {
                    TrimmyLog.info("Scheduled trim skipped: another Trimmy job is running");
                }
            }
        } catch (final Throwable t) {
            TrimmyLog.warn("Scheduler tick failed: {}", t.getMessage());
        }
    }

    private static String scheduleTargetDescription(final TrimmyConfig config) {
        if (config.getScheduleDimensions().isEmpty()) {
            return "every permitted dimension";
        }
        return String.join(", ", config.getScheduleDimensions());
    }

    /** Builds the TrimOptions for a scheduled run from the config. */
    private static TrimOptions scheduleOptions(final TrimmyConfig config) {
        final List<String> tokens = new ArrayList<>();
        if ("unclaimed".equals(config.getScheduleMode())) {
            // Scheduled unclaimed runs are unbounded: mode selects the deletion rule and
            // there is deliberately no inhabited bound for the automated path.
            tokens.add("unclaimed");
        } else {
            tokens.add(String.valueOf(config.getScheduleInhabitedTimeTicks()));
        }
        if (config.isScheduleDryRun()) {
            tokens.add("dry-run");
        }
        return TrimOptions.parse(tokens.toArray(new String[0]), 0, config.getInhabitedTimeTicks());
    }

    /** The scheduled trim body; the caller owns the RUNNING flag. */
    private static void runScheduled(final MinecraftServer server) {
        final TrimmyConfig config = TrimmyCore.getConfig();
        // Re-check after enqueue: the config may have been disabled or a reload may have
        // invalidated the schedule while this run was waiting for the worker.
        if (!config.isScheduleEnabled()) {
            return;
        }
        final List<WorldTarget> targets = new ArrayList<>();
        final DimensionPolicy policy = config.toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        final List<String> wanted = config.getScheduleDimensions();
        for (final ServerLevel level : server.getAllLevels()) {
            final WorldTarget candidate = WorldTarget.of(server, level);
            if (!wanted.isEmpty() && !matchesScheduleDimension(wanted, candidate.getId())) {
                continue;
            }
            selection.accept(policy, candidate.getId());
            if (selection.getAllowed().contains(candidate.getId())) {
                targets.add(candidate);
            }
        }
        if (targets.isEmpty()) {
            broadcast(server, "Scheduled trim: no dimension may be trimmed ("
                    + selection.summary() + "). Nothing was deleted.");
            writeScheduledReport(server, config, "scheduled", new ArrayList<TrimReport.DimensionEntry>(),
                    selection, config.isScheduleDryRun(), System.currentTimeMillis(), "not run");
            return;
        }
        if (!config.isScheduleDryRun() && config.getBackupCommand().isEmpty()) {
            broadcast(server, "Scheduled REAL trim refused: schedule.dryRun is false but no backupCommand "
                    + "is configured. Configure backupCommand in trimmy.toml or keep the schedule dry-run.");
            return;
        }
        broadcast(server, "Scheduled trim starting: " + targets.size() + " dimension(s) ("
                + (config.isScheduleDryRun() ? "dry-run" : "REAL deletion")
                + ", mode=" + config.getScheduleMode() + "). " + selection.summary());
        runTrim(server, message -> broadcast(server, message), targets,
                config.getScheduleShape(), config.getScheduleCenterX(), config.getScheduleCenterZ(),
                config.getScheduleRadiusX(), config.getScheduleRadiusZ(),
                scheduleOptions(config), config.isScheduleDryRun(), selection, "scheduled");
    }

    private static boolean matchesScheduleDimension(final List<String> wanted, final String id) {
        for (final String token : wanted) {
            final String normalized = token.trim().toLowerCase(Locale.ROOT);
            if (id.equalsIgnoreCase(token) || id.toLowerCase(Locale.ROOT).endsWith(":" + normalized)) {
                return true;
            }
        }
        return false;
    }

    private static int reload(final CommandContext<CommandSourceStack> context) {
        TrimmyCore.getConfig().reload();
        final TrimmyConfig config = TrimmyCore.getConfig();
        send(context.getSource(), "Configuration reloaded: inhabitedTimeTicks="
                + config.getInhabitedTimeTicks()
                + " confirmTimeoutSeconds=" + config.getConfirmTimeoutSeconds()
                + " deniedDimensions=" + config.getDeniedDimensions().size()
                + " allowedDimensions=" + config.getAllowedDimensions().size()
                + " allowUnknownDimensions=" + config.isAllowUnknownDimensions()
                + " backupCommand=" + (config.getBackupCommand().isEmpty() ? "none" : "set")
                + " exportReports=" + config.isExportReports()
                + " schedule=" + (config.isScheduleEnabled()
                        ? "every " + config.getScheduleIntervalMinutes() + "min ("
                                + config.getScheduleMode() + ", "
                                + (config.isScheduleDryRun() ? "dry-run" : "REAL") + ")"
                        : "disabled"));
        if (config.isConfigBroken()) {
            send(context.getSource(), "WARNING: the configuration could not be parsed ("
                    + config.getConfigError() + "). Every dimension is refused until the file is fixed.");
        }
        return 1;
    }

    private static int cancel(final CommandContext<CommandSourceStack> context) {
        pending = null;
        final TrimJob job = activeJob;
        if (job != null || RUNNING.get()) {
            // Stop both the current job (finishes its current region, then halts) and any
            // remaining dimensions (checked between dimensions via the request flag).
            CANCEL_REQUESTED.set(true);
            if (job != null) {
                job.cancel();
            }
            send(context.getSource(), "Pending trim cancelled. The running trim will stop after "
                    + "the region currently being processed; everything already deleted stays deleted.");
        } else {
            CANCEL_REQUESTED.set(false);
            send(context.getSource(), "Pending trim cancelled.");
        }
        return 1;
    }

    private static int backup(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String command = TrimmyCore.getConfig().getBackupCommand();
        if (command.isEmpty()) {
            send(source, "No backup hook configured. Set backupCommand in trimmy.toml and run /trimmy reload.");
            return 0;
        }
        final long timeout = TrimmyCore.getConfig().getBackupTimeoutSeconds();
        send(source, "Running backup hook (timeout " + timeout + "s); the server may stay responsive but "
                + "Trimmy jobs queue behind it...");
        WORKER.submit(() -> {
            final BackupRunner.Result result = BackupRunner.run(command, timeout);
            sendAsync(source.getServer(), source, "Backup hook: " + result.summary());
            if (!result.success && !result.message.isEmpty()) {
                sendAsync(source.getServer(), source, "Backup hook output: " + result.message);
            }
        });
        return 1;
    }

    private static int status(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        if (!RUNNING.compareAndSet(false, true)) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final List<WorldTarget> targets = new ArrayList<>();
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        for (final ServerLevel level : server.getAllLevels()) {
            final WorldTarget target = WorldTarget.of(server, level);
            targets.add(target);
            selection.accept(policy, target.getId());
        }
        final int threshold = TrimmyCore.getConfig().getInhabitedTimeTicks();
        WORKER.submit(() -> {
            try {
                sendAsync(server, source, "TRIMMY_STATUS worlds=" + targets.size() + " threshold_ticks=" + threshold
                        + " trimmable=" + selection.getAllowed().size()
                        + " skipped=" + selection.getSkipped().size());
                for (final WorldTarget target : targets) {
                    final DimensionPolicy.Decision decision = policy.decide(target.getId());
                    if (!decision.isAllowed()) {
                        sendAsync(server, source, "TRIMMY_SKIPPED_DIMENSION world=" + target.getId()
                                + " reason=" + decision.label()
                                + " detail=" + policy.describe(decision, target.getId()));
                        continue;
                    }
                    try {
                        final ClaimIndex claims = ClaimIndex.load(
                                target.getWorldDirectory(), target.getDimensionDirectory(), target.getId());
                        sendAsync(server, source, "TRIMMY_CLAIMS world=" + target.getId() + " "
                                + claims.providerSummary() + " total=" + claims.claimCount());
                        sendAsync(server, source, "World " + target.getId()
                                + ": threshold=" + threshold + " ticks, claims " + claims.providerSummary()
                                + ", region_dir=" + target.getRegionDirectory());
                    } catch (final IOException e) {
                        sendAsync(server, source, "TRIMMY_CLAIMS_ERROR world=" + target.getId() + " error=" + e.getMessage());
                    }
                }
                for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
                    sendAsync(server, source, "Skipped dimension " + skipped.getDimensionId() + ": "
                            + skipped.getReason());
                }
            } finally {
                RUNNING.set(false);
            }
        });
        return 1;
    }

    private static int trim(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String raw = StringArgumentType.getString(context, "args").trim();
        final String[] parts = raw.isEmpty() ? new String[0] : raw.split("\\s+");
        if (parts.length < 6) {
            send(source, "Usage: /trimmy trim <dimension|all> <shape> <centerX> <centerZ> <radiusX> <radiusZ> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run]");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final boolean allWorlds = "all".equalsIgnoreCase(parts[0]);
        final List<WorldTarget> candidates = new ArrayList<>();
        if (allWorlds) {
            for (final ServerLevel level : server.getAllLevels()) {
                candidates.add(WorldTarget.of(server, level));
            }
        } else {
            final ServerLevel level = findLevel(server, parts[0]);
            if (level == null) {
                final StringBuilder available = new StringBuilder();
                for (final ServerLevel candidate : server.getAllLevels()) {
                    if (available.length() > 0) {
                        available.append(", ");
                    }
                    available.append(candidate.dimension().identifier());
                }
                send(source, "Unknown dimension '" + parts[0] + "'. Available: " + available + ", all");
                return 0;
            }
            candidates.add(WorldTarget.of(server, level));
        }
        final String shapeName = parts[1].toLowerCase(Locale.ROOT);
        if (!"square".equals(shapeName) && !"circle".equals(shapeName)) {
            send(source, "Unknown shape '" + parts[1] + "' (supported: square, circle).");
            return 0;
        }
        final double centerX;
        final double centerZ;
        final double radiusX;
        final double radiusZ;
        try {
            centerX = Double.parseDouble(parts[2]);
            centerZ = Double.parseDouble(parts[3]);
            radiusX = Double.parseDouble(parts[4]);
            radiusZ = Double.parseDouble(parts[5]);
            if (radiusX < 0 || radiusZ < 0 || !Double.isFinite(centerX) || !Double.isFinite(centerZ)
                    || !Double.isFinite(radiusX) || !Double.isFinite(radiusZ)) {
                throw new NumberFormatException("invalid bounds");
            }
        } catch (final NumberFormatException e) {
            send(source, "Invalid coordinates/radius.");
            return 0;
        }
        final TrimOptions options;
        try {
            options = TrimOptions.parse(parts, 6, TrimmyCore.getConfig().getInhabitedTimeTicks());
        } catch (final IllegalArgumentException e) {
            send(source, "Invalid trim options near '" + e.getMessage() + "'. Use outside|inside, unclaimed, ticks, inhabited=N, inhabited=min..max, dry-run.");
            return 0;
        }
        if (allWorlds && !options.isDryRun()) {
            send(source, "'all' is only allowed with dry-run. Run real trims one dimension at a time.");
            return 0;
        }
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        final List<WorldTarget> targets = new ArrayList<>();
        for (final WorldTarget candidate : candidates) {
            if (selection.accept(policy, candidate.getId())) {
                targets.add(candidate);
            }
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(source, skipped.getReason());
        }
        if (!selection.getSkipped().isEmpty()) {
            send(source, "TRIMMY_SKIPPED_DIMENSIONS count=" + selection.getSkipped().size()
                    + " skipped=" + selection.summary());
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(source, "TRIMMY_SKIPPED_DIMENSION world=" + skipped.getDimensionId()
                    + " reason=" + skipped.getLabel());
        }
        if (targets.isEmpty()) {
            send(source, "No dimension may be trimmed. " + (selection.getSkipped().isEmpty()
                    ? "No dimensions were selected."
                    : "All " + selection.getSkipped().size() + " selected dimension(s) were skipped."));
            send(source, "Nothing was deleted.");
            return 0;
        }
        if (allWorlds && targets.size() != candidates.size()) {
            send(source, "Continuing with " + targets.size() + " of " + candidates.size()
                    + " dimensions; the rest were skipped.");
        }
        final String targetLabel = allWorlds ? "all dimensions" : targets.get(0).getId();
        if (options.isDryRun()) {
            if (!RUNNING.compareAndSet(false, true)) {
                send(source, "A trim is already running; try again when it finishes.");
                return 0;
            }
            WORKER.submit(() -> {
                try {
                    runTrim(server, message -> sendAsync(server, source, message), targets, shapeName,
                            centerX, centerZ, radiusX, radiusZ, options, true, selection, "command");
                } finally {
                    RUNNING.set(false);
                }
            });
            return 1;
        }
        if (RUNNING.get()) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        pending = new PendingTrim(targets.get(0).getId(), shapeName, centerX, centerZ, radiusX, radiusZ,
                options, System.currentTimeMillis() + TrimmyCore.getConfig().getConfirmTimeoutSeconds() * 1000L);
        final int timeout = TrimmyCore.getConfig().getConfirmTimeoutSeconds();
        send(source, "Warning: Chunks in " + targetLabel + " " + shapeName + " centered at "
                + format(centerX) + ", " + format(centerZ) + " with radius " + format(radiusX) + " " + format(radiusZ)
                + " will be permanently deleted if they match the filter. Type '/trimmy confirm' within "
                + timeout + " seconds.");
        send(source, filterDescription(options.inhabitedFilter()));
        if (options.isUnboundedUnclaimed()) {
            send(source, "WARNING: unclaimed mode without an inhabited bound deletes EVERY unclaimed chunk in "
                    + "the selection, including long-inhabited player builds that were never claimed. "
                    + "Add 'inhabited=<ticks>' to bound the trim by inhabited time.");
        } else if (options.isUnclaimed()) {
            send(source, "Unclaimed mode: only chunks that no claim provider protects are eligible, "
                    + "bounded by a maximum inhabited time of " + options.inhabitedFilter().maxTicks() + " ticks.");
        }
        send(source, "Claim protection is active: Flan, Open Parties and Claims, FTB Chunks, ClaimChunk — claimed chunks are never deleted.");
        return 1;
    }

    private static int confirm(final CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final PendingTrim request = pending;
        if (request == null) {
            send(source, "No pending trim. Run /trimmy trim ... first.");
            return 0;
        }
        pending = null;
        if (System.currentTimeMillis() > request.expiresAt) {
            send(source, "Pending trim expired; run /trimmy trim ... again.");
            return 0;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            send(source, "A trim is already running; try again when it finishes.");
            return 0;
        }
        final MinecraftServer server = source.getServer();
        final ServerLevel level = findLevel(server, request.worldId);
        if (level == null) {
            RUNNING.set(false);
            send(source, "World '" + request.worldId + "' is no longer loaded.");
            return 0;
        }
        final DimensionPolicy policy = TrimmyCore.getConfig().toDimensionPolicy();
        final DimensionPolicy.Decision decision = policy.decide(request.worldId);
        if (!decision.isAllowed()) {
            RUNNING.set(false);
            send(source, policy.describe(decision, request.worldId));
            send(source, "TRIMMY_SKIPPED_DIMENSION world=" + request.worldId + " reason=" + decision.label());
            send(source, "Nothing was deleted.");
            return 0;
        }
        final List<WorldTarget> targets = List.of(WorldTarget.of(server, level));
        send(source, "Confirmed. Starting trim of " + request.worldId + "...");
        WORKER.submit(() -> {
            try {
                runTrim(server, message -> sendAsync(server, source, message), targets, request.shapeName,
                        request.centerX, request.centerZ, request.radiusX, request.radiusZ,
                        request.options, false, new DimensionSelection(), "confirm");
            } finally {
                RUNNING.set(false);
            }
        });
        return 1;
    }

    /**
     * The shared trim body for command dry-runs, confirmed real trims and scheduled runs.
     * Every message goes through {@code out}; the caller owns the RUNNING flag.
     */
    private static void runTrim(final MinecraftServer server, final java.util.function.Consumer<String> out,
                                final List<WorldTarget> targets, final String shapeName,
                                final double centerX, final double centerZ, final double radiusX, final double radiusZ,
                                final TrimOptions options, final boolean dryRun,
                                final DimensionSelection selection, final String triggeredBy) {
        final long startAll = System.currentTimeMillis();
        final List<TrimReport.DimensionEntry> reportEntries = new ArrayList<>();
        boolean anyCancelled = false;
        String backupSummary = "not run";
        long totalChunks = 0L;
        long totalEstimated = 0L;
        long totalReclaimable = 0L;
        long totalKept = 0L;
        long totalSkipped = 0L;
        long totalSkippedRegions = 0L;
        long totalUnclaimedEligible = 0L;
        int scannedWorlds = 0;
        try {
            final TrimShape shape = TrimShapes.of(shapeName, centerX, centerZ, radiusX, radiusZ);
            for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
                out.accept("TRIMMY_SKIPPED_DIMENSION world=" + skipped.getDimensionId()
                        + " reason=" + skipped.getLabel());
            }
            // A real trim runs the backup hook first and aborts when it fails (fail-closed).
            if (!dryRun) {
                final String hook = TrimmyCore.getConfig().getBackupCommand();
                if (hook.isEmpty()) {
                    backupSummary = "no backup hook configured";
                    out.accept("WARNING: no backup hook is configured (backupCommand in trimmy.toml). "
                            + "Make sure a fresh world backup exists before confirming.");
                } else {
                    out.accept("Running the backup hook before deleting anything (timeout "
                            + TrimmyCore.getConfig().getBackupTimeoutSeconds() + "s)...");
                    final BackupRunner.Result backup = BackupRunner.run(hook,
                            TrimmyCore.getConfig().getBackupTimeoutSeconds());
                    backupSummary = backup.summary();
                    out.accept("Backup hook: " + backupSummary);
                    if (!backup.success) {
                        out.accept("The backup hook did not succeed (" + backupSummary
                                + "). Aborting the trim; nothing was deleted.");
                        writeReport(server, out, triggeredBy, false, startAll, backupSummary,
                                reportEntries, selection, false);
                        return;
                    }
                }
            }
            boolean abortedByCancel = false;
            for (final WorldTarget target : targets) {
                if (CANCEL_REQUESTED.get()) {
                    out.accept("Trim cancelled before " + target.getId() + "; nothing was deleted in it.");
                    abortedByCancel = true;
                    break;
                }
                out.accept(dryRun
                        ? "Dry run for " + target.getId() + " (" + shapeName + " " + format(centerX) + ", " + format(centerZ)
                        + " radius " + format(radiusX) + " " + format(radiusZ) + ")..."
                        : "Starting trim of " + target.getId() + "...");
                final ClaimIndex claims;
                try {
                    claims = ClaimIndex.load(target.getWorldDirectory(), target.getDimensionDirectory(), target.getId());
                } catch (final IOException e) {
                    out.accept("Could not read claim data: " + e.getMessage() + ". Aborting trim; nothing was deleted.");
                    writeReport(server, out, triggeredBy, dryRun, startAll, backupSummary,
                            reportEntries, selection, false);
                    return;
                }
                out.accept("TRIMMY_CLAIMS world=" + target.getId() + " " + claims.providerSummary()
                        + " total=" + claims.claimCount());
                final TrimJob job = new TrimJob(
                        target.getRegionDirectory(),
                        target.getPoiDirectory(),
                        target.getEntitiesDirectory(),
                        shape,
                        options.isInside(),
                        options.isInhabitedBounded() ? options.inhabitedFilter() : null,
                        claims,
                        dryRun,
                        options.isUnclaimed());
                activeJob = job;
                final long[] lastUpdate = {System.currentTimeMillis()};
                final TrimResult result;
                try {
                    result = job.run((done, total) -> {
                        final long now = System.currentTimeMillis();
                        if (now - lastUpdate[0] >= PROGRESS_INTERVAL_MILLIS || done == total) {
                            lastUpdate[0] = now;
                            final String percent = total == 0 ? "100.00" : String.format(Locale.ROOT, "%.2f", 100.0 * done / total);
                            out.accept((dryRun ? "Dry-run progress" : "Trim progress") + " "
                                    + target.getId() + ": " + done + "/" + total + " regions (" + percent + "%)");
                        }
                    });
                } finally {
                    activeJob = null;
                }
                CANCEL_REQUESTED.set(false);
                final List<String> warnings = result.getWarnings();
                if (!warnings.isEmpty()) {
                    out.accept("TRIMMY_WARNINGS world=" + target.getId()
                            + " count=" + result.getWarningCount()
                            + " skipped_regions=" + result.getSkippedRegions());
                    for (final String warning : warnings) {
                        out.accept("TRIMMY_WARNING world=" + target.getId() + " message=" + warning);
                    }
                }
                if (result.isCancelled()) {
                    anyCancelled = true;
                    abortedByCancel = true;
                    out.accept("Trim cancelled in " + target.getId() + " after " + result.getRegionsScanned()
                            + " region(s); regions already processed are complete, the rest were not touched.");
                }
                if (!dryRun) {
                    target.reloadChunkStorage();
                }
                final long maxTicks = options.effectiveMaxTicks();
                final String bound = options.isInhabitedBounded() ? String.valueOf(maxTicks) : "none";
                reportEntries.add(new TrimReport.DimensionEntry(
                        target.getId(), options.modeName(), options.isInhabitedBounded() ? maxTicks : -1L,
                        result.getRegionsScanned(), result.getWholeRegions(), result.getChunksDeleted(),
                        result.getKeptInhabited(), result.getSkippedClaimed(), result.getUnclaimedEligible(),
                        result.getSkippedRegions(), result.getEstimatedBytes(), result.getReclaimableBytes(),
                        result.getElapsedMillis() / 1000.0, result.isCancelled(), warnings));
                if (dryRun) {
                    out.accept(String.format(Locale.ROOT,
                            "Dry run for %s: would delete %d chunks (%d bytes estimated, %d bytes immediately reclaimable) "
                                    + "from %d regions; kept_inhabited=%d skipped_claimed=%d unclaimed_eligible=%d "
                                    + "skipped_regions=%d whole_regions=%d threshold_ticks=%d elapsed_s=%.3f",
                            target.getId(), result.getChunksDeleted(), result.getEstimatedBytes(),
                            result.getReclaimableBytes(), result.getRegionsScanned(), result.getKeptInhabited(),
                            result.getSkippedClaimed(), result.getUnclaimedEligible(),
                            result.getSkippedRegions(), result.getWholeRegions(),
                            maxTicks, result.getElapsedMillis() / 1000.0));
                    out.accept("TRIMMY_SCAN world=" + target.getId()
                            + " chunks=" + result.getChunksDeleted()
                            + " estimated_bytes=" + result.getEstimatedBytes()
                            + " reclaimable_bytes=" + result.getReclaimableBytes()
                            + " regions_scanned=" + result.getRegionsScanned()
                            + " whole_regions=" + result.getWholeRegions()
                            + " kept_inhabited=" + result.getKeptInhabited()
                            + " skipped_claimed=" + result.getSkippedClaimed()
                            + " unclaimed_eligible=" + result.getUnclaimedEligible()
                            + " skipped_regions=" + result.getSkippedRegions()
                            + " threshold_ticks=" + maxTicks
                            + " mode=" + options.modeName()
                            + " inhabited_bound=" + bound
                            + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", result.getElapsedMillis() / 1000.0));
                } else {
                    out.accept(String.format(Locale.ROOT, "Deleted %d chunks from %s in %.3f seconds.",
                            result.getChunksDeleted(), target.getId(), result.getElapsedMillis() / 1000.0));
                    out.accept("TRIMMY_RESULT world=" + target.getId()
                            + " deleted_chunks=" + result.getChunksDeleted()
                            + " estimated_bytes=" + result.getEstimatedBytes()
                            + " reclaimable_bytes=" + result.getReclaimableBytes()
                            + " regions_scanned=" + result.getRegionsScanned()
                            + " whole_regions=" + result.getWholeRegions()
                            + " kept_inhabited=" + result.getKeptInhabited()
                            + " skipped_claimed=" + result.getSkippedClaimed()
                            + " unclaimed_eligible=" + result.getUnclaimedEligible()
                            + " skipped_regions=" + result.getSkippedRegions()
                            + " threshold_ticks=" + maxTicks
                            + " mode=" + options.modeName()
                            + " inhabited_bound=" + bound
                            + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", result.getElapsedMillis() / 1000.0));
                }
                totalChunks += result.getChunksDeleted();
                totalEstimated += result.getEstimatedBytes();
                totalReclaimable += result.getReclaimableBytes();
                totalKept += result.getKeptInhabited();
                totalSkipped += result.getSkippedClaimed();
                totalSkippedRegions += result.getSkippedRegions();
                totalUnclaimedEligible += result.getUnclaimedEligible();
                scannedWorlds++;
                if (abortedByCancel) {
                    break;
                }
            }
            if (dryRun && targets.size() > 1) {
                out.accept("TRIMMY_SCAN_TOTAL dimensions=" + scannedWorlds
                        + " chunks=" + totalChunks
                        + " estimated_bytes=" + totalEstimated
                        + " reclaimable_bytes=" + totalReclaimable
                        + " kept_inhabited=" + totalKept
                        + " skipped_claimed=" + totalSkipped
                        + " unclaimed_eligible=" + totalUnclaimedEligible
                        + " skipped_regions=" + totalSkippedRegions
                        + " threshold_ticks=" + options.effectiveMaxTicks()
                        + " mode=" + options.modeName()
                        + " inhabited_bound=" + (options.isInhabitedBounded()
                                ? String.valueOf(options.effectiveMaxTicks()) : "none")
                        + " elapsed_s=" + String.format(Locale.ROOT, "%.3f", (System.currentTimeMillis() - startAll) / 1000.0));
            }
            if (abortedByCancel) {
                out.accept("Trim stopped by /trimmy cancel after " + scannedWorlds + " dimension(s); "
                        + totalChunks + " chunks were affected before the cancel. Remaining dimensions are untouched.");
            } else if (!dryRun) {
                out.accept("Trim finished. Restart the server when ready; if autosave was disabled, restart re-enables it.");
            }
            writeReport(server, out, triggeredBy, dryRun, startAll, backupSummary, reportEntries,
                    selection, !anyCancelled && !abortedByCancel && scannedWorlds == targets.size());
        } finally {
            RUNNING.set(false);
        }
    }

    /**
     * Writes the JSON report (when exportReports is enabled) and prints the
     * {@code TRIMMY_REPORT} marker. Failures to write never affect the trim result.
     */
    private static void writeReport(final MinecraftServer server, final java.util.function.Consumer<String> out,
                                    final String triggeredBy, final boolean dryRun, final long startedAtMillis,
                                    final String backupSummary, final List<TrimReport.DimensionEntry> entries,
                                    final DimensionSelection selection, final boolean completed) {
        try {
            if (!TrimmyCore.getConfig().isExportReports()) {
                return;
            }
            final Path configDirectory = TrimmyCore.getConfigDirectory();
            if (configDirectory == null) {
                out.accept("TRIMMY_REPORT error=no config directory; report not written");
                return;
            }
            final List<TrimReport.SkippedDimension> skipped = new ArrayList<>();
            for (final DimensionSelection.Skipped s : selection.getSkipped()) {
                skipped.add(new TrimReport.SkippedDimension(s.getDimensionId(), s.getLabel()));
            }
            final String json = TrimReport.toJson(TrimmyCore.VERSION, triggeredBy, dryRun,
                    !completed, startedAtMillis, backupSummary, entries, skipped);
            final Path path = TrimReport.write(configDirectory.resolve("trimmy-reports"), json, startedAtMillis);
            out.accept("TRIMMY_REPORT path=" + path);
        } catch (final IOException e) {
            out.accept("TRIMMY_REPORT error=could not write report: " + e.getMessage());
        } catch (final RuntimeException e) {
            out.accept("TRIMMY_REPORT error=could not write report: " + e.getMessage());
        }
    }

    private static void writeScheduledReport(final MinecraftServer server, final TrimmyConfig config,
                                             final String triggeredBy,
                                             final List<TrimReport.DimensionEntry> entries,
                                             final DimensionSelection selection, final boolean dryRun,
                                             final long startedAtMillis, final String backupSummary) {
        try {
            if (!config.isExportReports()) {
                return;
            }
            final Path configDirectory = TrimmyCore.getConfigDirectory();
            if (configDirectory == null) {
                return;
            }
            final List<TrimReport.SkippedDimension> skipped = new ArrayList<>();
            for (final DimensionSelection.Skipped s : selection.getSkipped()) {
                skipped.add(new TrimReport.SkippedDimension(s.getDimensionId(), s.getLabel()));
            }
            final String json = TrimReport.toJson(TrimmyCore.VERSION, triggeredBy, dryRun,
                    false, startedAtMillis, backupSummary, entries, skipped);
            TrimReport.write(configDirectory.resolve("trimmy-reports"), json, startedAtMillis);
        } catch (final IOException ignored) {
            // Best effort; the skip message above already told the operator what happened.
        }
    }

    private static ServerLevel findLevel(final MinecraftServer server, final String token) {
        if (token == null) {
            return null;
        }
        for (final ServerLevel level : server.getAllLevels()) {
            final String id = level.dimension().identifier().toString();
            if (id.equals(token) || id.endsWith(":" + token)) {
                return level;
            }
        }
        return null;
    }

    private static String filterDescription(final InhabitedTimeFilter filter) {
        if (filter.minTicks() <= 0) {
            return "Filtering chunks by a maximum inhabited time of " + filter.maxTicks()
                    + " ticks. Chunks with more inhabited time are kept.";
        }
        return "Filtering chunks by inhabited time between " + filter.minTicks() + " and " + filter.maxTicks()
                + " ticks. Chunks outside this range are kept.";
    }

    private static String format(final double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private static void send(final CommandSourceStack source, final String message) {
        source.sendSuccess(() -> Component.literal("[Trimmy] " + message), true);
    }

    private static void sendAsync(final MinecraftServer server, final CommandSourceStack source, final String message) {
        server.execute(() -> send(source, message));
    }

    private static void broadcast(final MinecraftServer server, final String message) {
        // May be called from the trim worker (scheduled runs); queue the announcement onto
        // the server thread so the player list is only touched where it is safe.
        try {
            server.execute(() -> {
                server.getPlayerList().broadcastSystemMessage(Component.literal("[Trimmy] " + message), false);
            });
        } catch (final Throwable ignored) {
            // An announcement must never break a trim.
        }
    }

    private static final class PendingTrim {
        final String worldId;
        final String shapeName;
        final double centerX;
        final double centerZ;
        final double radiusX;
        final double radiusZ;
        final TrimOptions options;
        final long expiresAt;

        PendingTrim(final String worldId, final String shapeName, final double centerX, final double centerZ,
                    final double radiusX, final double radiusZ, final TrimOptions options, final long expiresAt) {
            this.worldId = worldId;
            this.shapeName = shapeName;
            this.centerX = centerX;
            this.centerZ = centerZ;
            this.radiusX = radiusX;
            this.radiusZ = radiusZ;
            this.options = options;
            this.expiresAt = expiresAt;
        }
    }
}
