#!/usr/bin/env python3
"""Generates the Trimmy Paper/Spigot plugin lane from shared sources."""
from pathlib import Path
import os
import shutil

ROOT = Path(__file__).resolve().parent.parent
SHARED = ROOT / "shared"
LANE = ROOT / "trimmy-paper"
VERSION = "1.6.0"
JUNIT = "junit:junit:4.13.2"

PAPER_GRADLE = '''plugins {
    id 'java-library'
}

group = 'network.vonix'
version = '1.6.0'

repositories {
    mavenCentral()
    maven { url = 'https://repo.papermc.io/repository/maven-public/' }
}

dependencies {
    compileOnly 'io.papermc.paper:paper-api:1.18.2-R0.1-SNAPSHOT'
    testImplementation 'junit:junit:4.13.2'
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
    withSourcesJar()
}

tasks.withType(JavaCompile).configureEach {
    options.encoding = 'UTF-8'
    options.release = 17
}

processResources {
    inputs.property 'version', project.version
    filesMatching('plugin.yml') {
        expand version: inputs.properties.version
    }
}

tasks.named('jar') {
    archiveFileName = "trimmy-paper-${project.version}.jar"
}

test {
    useJUnit()
    testLogging {
        events "passed", "skipped", "failed"
    }
}
'''

PAPER_CACHE_HANDLER_STUB = '''package network.vonix.trimmy.platform;

/**
 * Paper has no Minecraft region cache to evict, so the handler is a no-op. The parameter
 * is Object so this package compiles without any Minecraft server classes.
 */
public interface RegionCacheHandler {
    void evict(Object level);
}
'''

PLUGIN_YML = '''name: Trimmy
version: '${version}'
main: network.vonix.trimmy.paper.TrimmyPlugin
api-version: '1.18'
authors: [Vonix Network]
description: Server-side world trim with inhabited-time filter, dry-run and claim protection.
website: https://github.com/Vonix-Network/trimmy
commands:
  trimmy:
    description: Trim old uninhabited chunks (status, trim, confirm, cancel, reload)
    usage: /trimmy status | trim <world|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run] | confirm | cancel | backup | reload
    permission: trimmy.admin
permissions:
  trimmy.admin:
    description: Allows use of Trimmy commands
    default: op
'''

PLUGIN_SOURCE = '''package network.vonix.trimmy.paper;

import network.vonix.trimmy.TrimmyConfig;
import network.vonix.trimmy.TrimmyCore;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;

public final class TrimmyPlugin extends JavaPlugin implements CommandExecutor {
    private PaperTrimmy trimmy;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        final TrimmyConfig config = TrimmyConfig.load(getDataFolder().toPath());
        TrimmyCore.configure(getDataFolder().toPath(), null);
        trimmy = new PaperTrimmy(this, config);
        if (getCommand("trimmy") != null) {
            getCommand("trimmy").setExecutor(this);
        }
        // Drive the scheduler once per second (20 ticks).
        Bukkit.getScheduler().runTaskTimer(this, (Runnable) () -> trimmy.onServerTick(), 20L, 20L);
    }

    @Override
    public void onDisable() {
        if (trimmy != null) {
            trimmy.shutdown();
        }
    }

    @Override
    public boolean onCommand(final CommandSender sender, final Command command, final String label,
                             final String[] args) {
        if (!sender.hasPermission("trimmy.admin")) {
            sender.sendMessage("[Trimmy] You do not have permission to use /trimmy.");
            return true;
        }
        trimmy.execute(sender, args);
        return true;
    }
}
'''

PAPER_TRIM = '''package network.vonix.trimmy.paper;

import network.vonix.trimmy.BackupRunner;
import network.vonix.trimmy.TrimmyConfig;
import network.vonix.trimmy.TrimmyCore;
import network.vonix.trimmy.dimension.DimensionPolicy;
import network.vonix.trimmy.dimension.DimensionSelection;
import network.vonix.trimmy.trim.*;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Paper/Spigot runtime: same command grammar and TRIM* markers as the mod lanes. */
public final class PaperTrimmy {
    private static final long PROGRESS_INTERVAL_MILLIS = 10_000L;
    private static final long TICK_THROTTLE_MILLIS = 1_000L;
    private final JavaPlugin plugin;
    private final TrimmyConfig config;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        final Thread thread = new Thread(r, "trimmy-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean cancelRequested = new AtomicBoolean(false);
    private volatile PendingTrim pending;
    private volatile TrimJob activeJob;
    private final TrimSchedule schedule = new TrimSchedule(System.currentTimeMillis());
    private volatile long lastTickMillis = 0L;

    public PaperTrimmy(final JavaPlugin plugin, final TrimmyConfig config) {
        this.plugin = plugin;
        this.config = config;
    }

    public void shutdown() {
        worker.shutdownNow();
    }

    /**
     * The canonical id used for the dimension policy. Paper worlds carry a namespaced
     * key ({@code minecraft:overworld}) on modern servers; older servers only expose the
     * bare folder name, which still classifies correctly.
     */
    private static String dimensionId(final World world) {
        try {
            final String key = world.getKey().toString();
            if (key != null && !key.isEmpty()) {
                return key;
            }
        } catch (final Throwable ignored) {
        }
        return world.getName();
    }

    public void execute(final CommandSender sender, final String[] args) {
        if (args.length == 0) {
            send(sender, "Trimmy " + TrimmyCore.VERSION + " — /trimmy status | trim <world|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run] | confirm | cancel | backup | reload");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "status":
                status(sender);
                return;
            case "reload":
                config.reload();
                send(sender, "Configuration reloaded: inhabitedTimeTicks=" + config.getInhabitedTimeTicks()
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
                    send(sender, "WARNING: the configuration could not be parsed ("
                            + config.getConfigError() + "). Every dimension is refused until the file is fixed.");
                }
                return;
            case "cancel":
                cancel(sender);
                return;
            case "backup":
                backup(sender);
                return;
            case "confirm":
                confirm(sender);
                return;
            case "trim":
                trim(sender, args);
                return;
            default:
                send(sender, "Unknown subcommand. Use /trimmy status | trim | confirm | cancel | backup | reload");
        }
    }

    private void cancel(final CommandSender sender) {
        pending = null;
        final TrimJob job = activeJob;
        if (job != null || running.get()) {
            cancelRequested.set(true);
            if (job != null) {
                job.cancel();
            }
            send(sender, "Pending trim cancelled. The running trim will stop after "
                    + "the region currently being processed; everything already deleted stays deleted.");
        } else {
            cancelRequested.set(false);
            send(sender, "Pending trim cancelled.");
        }
    }

    private void backup(final CommandSender sender) {
        final String command = config.getBackupCommand();
        if (command.isEmpty()) {
            send(sender, "No backup hook configured. Set backupCommand in the Trimmy config and run /trimmy reload.");
            return;
        }
        final long timeout = config.getBackupTimeoutSeconds();
        send(sender, "Running backup hook (timeout " + timeout + "s); Trimmy jobs queue behind it...");
        worker.submit(() -> {
            final BackupRunner.Result result = BackupRunner.run(command, timeout);
            sendSync(sender, "Backup hook: " + result.summary());
            if (!result.success && !result.message.isEmpty()) {
                sendSync(sender, "Backup hook output: " + result.message);
            }
        });
    }

    /**
     * Scheduler glue, called every second by the plugin's timer task. Never throws:
     * a scheduler problem must never break the server.
     */
    public void onServerTick() {
        final long now = System.currentTimeMillis();
        if (now - lastTickMillis < TICK_THROTTLE_MILLIS) {
            return;
        }
        lastTickMillis = now;
        try {
            final int players = Bukkit.getOnlinePlayers().size();
            final TrimSchedule.Decision decision = schedule.tick(now, players,
                    config.isScheduleEnabled(), config.getScheduleIntervalMinutes(),
                    config.getScheduleWarningMinutes(), config.getScheduleMaxOnlinePlayers(),
                    running.get());
            if (decision.action == TrimSchedule.Action.WARN) {
                final long minutes = Math.max(1L, (decision.nextRunAtMillis - now + 59_999L) / 60_000L);
                broadcast("Scheduled trim starts in about " + minutes + " minute(s) ("
                        + (config.isScheduleDryRun() ? "dry-run" : "REAL deletion")
                        + "). It only runs while at most " + config.getScheduleMaxOnlinePlayers()
                        + " player(s) are online.");
            } else if (decision.action == TrimSchedule.Action.SKIP) {
                plugin.getLogger().info("Scheduled trim postponed (" + decision.reason
                        + "); retrying at the next check");
            } else if (decision.action == TrimSchedule.Action.START) {
                if (running.compareAndSet(false, true)) {
                    worker.submit(() -> {
                        try {
                            runScheduled();
                        } finally {
                            running.set(false);
                        }
                    });
                } else {
                    plugin.getLogger().info("Scheduled trim skipped: another Trimmy job is running");
                }
            }
        } catch (final Throwable t) {
            plugin.getLogger().warning("Scheduler tick failed: " + t.getMessage());
        }
    }

    private void broadcast(final String message) {
        try {
            Bukkit.broadcastMessage("[Trimmy] " + message);
        } catch (final Throwable ignored) {
            // Console-only fallback if the broadcast API is unavailable.
        }
        plugin.getLogger().info(message);
    }

    private String scheduleTargetDescription() {
        if (config.getScheduleDimensions().isEmpty()) {
            return "every permitted dimension";
        }
        return String.join(", ", config.getScheduleDimensions());
    }

    /** Builds the TrimOptions for a scheduled run from the config. */
    private TrimOptions scheduleOptions() {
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

    private boolean matchesScheduleDimension(final List<String> wanted, final String id) {
        for (final String token : wanted) {
            final String normalized = token.trim().toLowerCase(Locale.ROOT);
            if (id.equalsIgnoreCase(token) || id.toLowerCase(Locale.ROOT).endsWith(":" + normalized)) {
                return true;
            }
        }
        return false;
    }

    /** The scheduled trim body; the caller owns the running flag. */
    private void runScheduled() {
        if (!config.isScheduleEnabled()) {
            return;
        }
        final DimensionPolicy policy = config.toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        final List<World> targets = new ArrayList<>();
        final List<String> wanted = config.getScheduleDimensions();
        for (final World world : Bukkit.getWorlds()) {
            final String id = dimensionId(world);
            if (!wanted.isEmpty() && !matchesScheduleDimension(wanted, id)) {
                continue;
            }
            if (selection.accept(policy, id)) {
                targets.add(world);
            }
        }
        if (targets.isEmpty()) {
            broadcast("Scheduled trim: no dimension may be trimmed ("
                    + selection.summary() + "). Nothing was deleted.");
            return;
        }
        if (!config.isScheduleDryRun() && config.getBackupCommand().isEmpty()) {
            broadcast("Scheduled REAL trim refused: schedule.dryRun is false but no backupCommand "
                    + "is configured. Configure backupCommand in the Trimmy config or keep the schedule dry-run.");
            return;
        }
        broadcast("Scheduled trim starting: " + targets.size() + " dimension(s) ("
                + (config.isScheduleDryRun() ? "dry-run" : "REAL deletion")
                + ", mode=" + config.getScheduleMode() + "). " + selection.summary());
        runTrim(message -> broadcast(message), targets, config.getScheduleShape(),
                config.getScheduleCenterX(), config.getScheduleCenterZ(),
                config.getScheduleRadiusX(), config.getScheduleRadiusZ(),
                scheduleOptions(), config.isScheduleDryRun(), selection, "scheduled");
    }

    private void status(final CommandSender sender) {
        if (!running.compareAndSet(false, true)) {
            send(sender, "A trim is already running; try again when it finishes.");
            return;
        }
        final List<World> worlds = new ArrayList<>(Bukkit.getWorlds());
        final int threshold = config.getInhabitedTimeTicks();
        final DimensionPolicy policy = config.toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        for (final World world : worlds) {
            selection.accept(policy, dimensionId(world));
        }
        worker.submit(() -> {
            try {
                sendSync(sender, "TRIMMY_STATUS worlds=" + worlds.size() + " threshold_ticks=" + threshold
                        + " trimmable=" + selection.getAllowed().size()
                        + " skipped=" + selection.getSkipped().size());
                for (final World world : worlds) {
                    final String id = dimensionId(world);
                    final DimensionPolicy.Decision decision = policy.decide(id);
                    if (!decision.isAllowed()) {
                        sendSync(sender, "TRIMMY_SKIPPED_DIMENSION world=" + id
                                + " reason=" + decision.label()
                                + " detail=" + policy.describe(decision, id));
                        continue;
                    }
                    try {
                        final ClaimIndex claims = loadClaims(world);
                        sendSync(sender, "TRIMMY_CLAIMS world=" + world.getName() + " " + claims.providerSummary()
                                + " total=" + claims.claimCount());
                        sendSync(sender, "World " + world.getName() + ": threshold=" + threshold
                                + " ticks, claims " + claims.providerSummary() + ", region_dir=" + regionDir(world));
                    } catch (final IOException e) {
                        sendSync(sender, "TRIMMY_CLAIMS_ERROR world=" + world.getName() + " error=" + e.getMessage());
                    }
                }
                for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
                    sendSync(sender, "Skipped dimension " + skipped.getDimensionId() + ": " + skipped.getReason());
                }
            } finally {
                running.set(false);
            }
        });
    }

    private void trim(final CommandSender sender, final String[] fullArgs) {
        if (fullArgs.length < 7) {
            send(sender, "Usage: /trimmy trim <world|all> <shape> <cx> <cz> <rx> <rz> [outside|inside] [unclaimed] [ticks|inhabited=N] [dry-run]");
            return;
        }
        final String[] parts = new String[fullArgs.length - 1];
        System.arraycopy(fullArgs, 1, parts, 0, parts.length);
        final boolean allWorlds = "all".equalsIgnoreCase(parts[0]);
        final List<World> candidates = new ArrayList<>();
        if (allWorlds) {
            candidates.addAll(Bukkit.getWorlds());
        } else {
            final World world = findWorld(parts[0]);
            if (world == null) {
                final StringBuilder names = new StringBuilder();
                for (final World candidate : Bukkit.getWorlds()) {
                    if (names.length() > 0) names.append(", ");
                    names.append(candidate.getName());
                }
                send(sender, "Unknown world '" + parts[0] + "'. Available: " + names + ", all");
                return;
            }
            candidates.add(world);
        }
        final String shapeName = parts[1].toLowerCase(Locale.ROOT);
        if (!"square".equals(shapeName) && !"circle".equals(shapeName)) {
            send(sender, "Unknown shape '" + parts[1] + "' (supported: square, circle).");
            return;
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
            send(sender, "Invalid coordinates/radius.");
            return;
        }
        final TrimOptions options;
        try {
            options = TrimOptions.parse(parts, 6, config.getInhabitedTimeTicks());
        } catch (final IllegalArgumentException e) {
            send(sender, "Invalid trim options near '" + e.getMessage() + "'. Use outside|inside, unclaimed, ticks, inhabited=N, inhabited=min..max, dry-run.");
            return;
        }
        if (allWorlds && !options.isDryRun()) {
            send(sender, "'all' is only allowed with dry-run. Run real trims one world at a time.");
            return;
        }
        final DimensionPolicy policy = config.toDimensionPolicy();
        final DimensionSelection selection = new DimensionSelection();
        final List<World> worlds = new ArrayList<>();
        for (final World candidate : candidates) {
            if (selection.accept(policy, dimensionId(candidate))) {
                worlds.add(candidate);
            }
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(sender, skipped.getReason());
        }
        if (!selection.getSkipped().isEmpty()) {
            send(sender, "TRIMMY_SKIPPED_DIMENSIONS count=" + selection.getSkipped().size()
                    + " skipped=" + selection.summary());
        }
        for (final DimensionSelection.Skipped skipped : selection.getSkipped()) {
            send(sender, "TRIMMY_SKIPPED_DIMENSION world=" + skipped.getDimensionId()
                    + " reason=" + skipped.getLabel());
        }
        if (worlds.isEmpty()) {
            send(sender, "No dimension may be trimmed. " + (selection.getSkipped().isEmpty()
                    ? "No dimensions were selected."
                    : "All " + selection.getSkipped().size() + " selected dimension(s) were skipped."));
            send(sender, "Nothing was deleted.");
            return;
        }
        if (allWorlds && worlds.size() != candidates.size()) {
            send(sender, "Continuing with " + worlds.size() + " of " + candidates.size()
                    + " dimensions; the rest were skipped.");
        }
        if (options.isDryRun()) {
            if (!running.compareAndSet(false, true)) {
                send(sender, "A trim is already running; try again when it finishes.");
                return;
            }
            worker.submit(() -> {
                try {
                    runTrim(message -> sendSync(sender, message), worlds, shapeName, centerX, centerZ,
                            radiusX, radiusZ, options, true, selection, "command");
                } finally {
                    running.set(false);
                }
            });
            return;
        }
        if (running.get()) {
            send(sender, "A trim is already running; try again when it finishes.");
            return;
        }
        pending = new PendingTrim(worlds.get(0).getName(), shapeName, centerX, centerZ, radiusX, radiusZ,
                options, System.currentTimeMillis() + config.getConfirmTimeoutSeconds() * 1000L);
        final int timeout = config.getConfirmTimeoutSeconds();
        send(sender, "Warning: Chunks in " + worlds.get(0).getName() + " " + shapeName + " centered at "
                + format(centerX) + ", " + format(centerZ) + " with radius " + format(radiusX) + " " + format(radiusZ)
                + " will be permanently deleted if they match the filter. Type '/trimmy confirm' within "
                + timeout + " seconds.");
        send(sender, filterDescription(options.inhabitedFilter()));
        if (options.isUnboundedUnclaimed()) {
            send(sender, "WARNING: unclaimed mode without an inhabited bound deletes EVERY unclaimed chunk in "
                    + "the selection, including long-inhabited player builds that were never claimed. "
                    + "Add 'inhabited=<ticks>' to bound the trim by inhabited time.");
        } else if (options.isUnclaimed()) {
            send(sender, "Unclaimed mode: only chunks that no claim provider protects are eligible, "
                    + "bounded by a maximum inhabited time of " + options.inhabitedFilter().maxTicks() + " ticks.");
        }
        send(sender, "Claim protection is active: Flan, Open Parties and Claims, FTB Chunks, ClaimChunk, Cadmus, force-loaded chunks, GriefPrevention, claims file — claimed chunks are never deleted.");
    }

    private void confirm(final CommandSender sender) {
        final PendingTrim request = pending;
        if (request == null) {
            send(sender, "No pending trim. Run /trimmy trim ... first.");
            return;
        }
        pending = null;
        if (System.currentTimeMillis() > request.expiresAt) {
            send(sender, "Pending trim expired; run /trimmy trim ... again.");
            return;
        }
        if (!running.compareAndSet(false, true)) {
            send(sender, "A trim is already running; try again when it finishes.");
            return;
        }
        final World world = Bukkit.getWorld(request.worldName);
        if (world == null) {
            running.set(false);
            send(sender, "World '" + request.worldName + "' is no longer loaded.");
            return;
        }
        final DimensionPolicy policy = config.toDimensionPolicy();
        final DimensionPolicy.Decision decision = policy.decide(dimensionId(world));
        if (!decision.isAllowed()) {
            running.set(false);
            send(sender, policy.describe(decision, dimensionId(world)));
            send(sender, "TRIMMY_SKIPPED_DIMENSION world=" + dimensionId(world) + " reason=" + decision.label());
            send(sender, "Nothing was deleted.");
            return;
        }
        send(sender, "Confirmed. Starting trim of " + request.worldName + "...");
        worker.submit(() -> {
            try {
                runTrim(message -> sendSync(sender, message), List.of(world), request.shapeName,
                        request.centerX, request.centerZ, request.radiusX, request.radiusZ,
                        request.options, false, new DimensionSelection(), "confirm");
            } finally {
                running.set(false);
            }
        });
    }

    private void runTrim(final java.util.function.Consumer<String> out, final List<World> worlds,
                         final String shapeName, final double centerX, final double centerZ,
                         final double radiusX, final double radiusZ, final TrimOptions options,
                         final boolean dryRun, final DimensionSelection selection, final String triggeredBy) {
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
                final String hook = config.getBackupCommand();
                if (hook.isEmpty()) {
                    backupSummary = "no backup hook configured";
                    out.accept("WARNING: no backup hook is configured (backupCommand in the Trimmy config). "
                            + "Make sure a fresh world backup exists before confirming.");
                } else {
                    out.accept("Running the backup hook before deleting anything (timeout "
                            + config.getBackupTimeoutSeconds() + "s)...");
                    final BackupRunner.Result backup = BackupRunner.run(hook, config.getBackupTimeoutSeconds());
                    backupSummary = backup.summary();
                    out.accept("Backup hook: " + backupSummary);
                    if (!backup.success) {
                        out.accept("The backup hook did not succeed (" + backupSummary
                                + "). Aborting the trim; nothing was deleted.");
                        writeReport(out, triggeredBy, false, startAll, backupSummary, reportEntries, selection, false);
                        return;
                    }
                }
            }
            boolean abortedByCancel = false;
            for (final World world : worlds) {
                if (cancelRequested.get()) {
                    out.accept("Trim cancelled before " + world.getName() + "; nothing was deleted in it.");
                    abortedByCancel = true;
                    break;
                }
                out.accept(dryRun
                        ? "Dry run for " + world.getName() + " (" + shapeName + " " + format(centerX) + ", " + format(centerZ)
                        + " radius " + format(radiusX) + " " + format(radiusZ) + ")..."
                        : "Starting trim of " + world.getName() + "...");
                final ClaimIndex claims;
                try {
                    claims = loadClaims(world);
                } catch (final IOException e) {
                    out.accept("Could not read claim data: " + e.getMessage() + ". Aborting trim; nothing was deleted.");
                    writeReport(out, triggeredBy, dryRun, startAll, backupSummary, reportEntries, selection, false);
                    return;
                }
                out.accept("TRIMMY_CLAIMS world=" + world.getName() + " " + claims.providerSummary()
                        + " total=" + claims.claimCount());
                final Path worldFolder = world.getWorldFolder().toPath().toAbsolutePath();
                final TrimJob job = new TrimJob(
                        regionDir(world),
                        Files.isDirectory(worldFolder.resolve("poi")) ? worldFolder.resolve("poi") : null,
                        Files.isDirectory(worldFolder.resolve("entities")) ? worldFolder.resolve("entities") : null,
                        shape, options.isInside(),
                        options.isInhabitedBounded() ? options.inhabitedFilter() : null,
                        claims, dryRun, options.isUnclaimed());
                activeJob = job;
                final long[] lastUpdate = {System.currentTimeMillis()};
                final TrimResult result;
                try {
                    result = job.run((done, total) -> {
                        final long now = System.currentTimeMillis();
                        if (now - lastUpdate[0] >= PROGRESS_INTERVAL_MILLIS || done == total) {
                            lastUpdate[0] = now;
                            final String percent = total == 0 ? "100.00" : String.format(Locale.ROOT, "%.2f", 100.0 * done / total);
                            out.accept((dryRun ? "Dry-run progress" : "Trim progress") + " " + world.getName() + ": "
                                    + done + "/" + total + " regions (" + percent + "%)");
                        }
                    });
                } finally {
                    activeJob = null;
                }
                cancelRequested.set(false);
                final List<String> warnings = result.getWarnings();
                if (!warnings.isEmpty()) {
                    out.accept("TRIMMY_WARNINGS world=" + world.getName()
                            + " count=" + result.getWarningCount()
                            + " skipped_regions=" + result.getSkippedRegions());
                    for (final String warning : warnings) {
                        out.accept("TRIMMY_WARNING world=" + world.getName() + " message=" + warning);
                    }
                }
                if (result.isCancelled()) {
                    anyCancelled = true;
                    abortedByCancel = true;
                    out.accept("Trim cancelled in " + world.getName() + " after " + result.getRegionsScanned()
                            + " region(s); regions already processed are complete, the rest were not touched.");
                }
                final long maxTicks = options.effectiveMaxTicks();
                final String bound = options.isInhabitedBounded() ? String.valueOf(maxTicks) : "none";
                reportEntries.add(new TrimReport.DimensionEntry(
                        world.getName(), options.modeName(), options.isInhabitedBounded() ? maxTicks : -1L,
                        result.getRegionsScanned(), result.getWholeRegions(), result.getChunksDeleted(),
                        result.getKeptInhabited(), result.getSkippedClaimed(), result.getUnclaimedEligible(),
                        result.getSkippedRegions(), result.getEstimatedBytes(), result.getReclaimableBytes(),
                        result.getElapsedMillis() / 1000.0, result.isCancelled(), warnings));
                if (dryRun) {
                    out.accept(String.format(Locale.ROOT,
                            "Dry run for %s: would delete %d chunks (%d bytes estimated, %d bytes immediately reclaimable) "
                                    + "from %d regions; kept_inhabited=%d skipped_claimed=%d unclaimed_eligible=%d "
                                    + "skipped_regions=%d whole_regions=%d threshold_ticks=%d elapsed_s=%.3f",
                            world.getName(), result.getChunksDeleted(), result.getEstimatedBytes(),
                            result.getReclaimableBytes(), result.getRegionsScanned(), result.getKeptInhabited(),
                            result.getSkippedClaimed(), result.getUnclaimedEligible(),
                            result.getSkippedRegions(), result.getWholeRegions(),
                            maxTicks, result.getElapsedMillis() / 1000.0));
                    out.accept("TRIMMY_SCAN world=" + world.getName()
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
                            result.getChunksDeleted(), world.getName(), result.getElapsedMillis() / 1000.0));
                    out.accept("TRIMMY_RESULT world=" + world.getName()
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
            if (dryRun && worlds.size() > 1) {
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
            writeReport(out, triggeredBy, dryRun, startAll, backupSummary, reportEntries, selection,
                    !anyCancelled && !abortedByCancel && scannedWorlds == worlds.size());
        } finally {
            running.set(false);
        }
    }

    /**
     * Writes the JSON report (when exportReports is enabled) and prints the
     * {@code TRIMMY_REPORT} marker. Failures to write never affect the trim result.
     */
    private void writeReport(final java.util.function.Consumer<String> out, final String triggeredBy,
                             final boolean dryRun, final long startedAtMillis, final String backupSummary,
                             final List<TrimReport.DimensionEntry> entries,
                             final DimensionSelection selection, final boolean completed) {
        try {
            if (!config.isExportReports()) {
                return;
            }
            final List<TrimReport.SkippedDimension> skipped = new ArrayList<>();
            for (final DimensionSelection.Skipped s : selection.getSkipped()) {
                skipped.add(new TrimReport.SkippedDimension(s.getDimensionId(), s.getLabel()));
            }
            final String json = TrimReport.toJson(TrimmyCore.VERSION, triggeredBy, dryRun,
                    !completed, startedAtMillis, backupSummary, entries, skipped);
            final Path path = TrimReport.write(plugin.getDataFolder().toPath().resolve("reports"), json, startedAtMillis);
            out.accept("TRIMMY_REPORT path=" + path);
        } catch (final IOException e) {
            out.accept("TRIMMY_REPORT error=could not write report: " + e.getMessage());
        } catch (final RuntimeException e) {
            out.accept("TRIMMY_REPORT error=could not write report: " + e.getMessage());
        }
    }

    private ClaimIndex loadClaims(final World world) throws IOException {
        final Path worldFolder = world.getWorldFolder().toPath().toAbsolutePath();
        final ClaimIndex core = ClaimIndex.load(worldFolder, worldFolder, world.getName());
        final List<ChunkClaims> sources = new ArrayList<>(core.sources());
        final Path pluginsDir = worldFolder.getParent() == null ? null : worldFolder.getParent().resolve("plugins");
        try {
            sources.add(GriefPreventionClaims.load(pluginsDir, world.getName()));
        } catch (final IOException e) {
            throw new IOException("GriefPrevention: " + describe(e), e);
        }
        try {
            sources.add(PaperClaimsFile.load(plugin.getDataFolder().toPath(), world.getName()));
        } catch (final IOException e) {
            throw new IOException("claims.json: " + describe(e), e);
        }
        return ClaimIndex.combine(sources);
    }

    private static String describe(final Exception e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    private World findWorld(final String token) {
        final World exact = Bukkit.getWorld(token);
        if (exact != null) {
            return exact;
        }
        if ("minecraft:overworld".equalsIgnoreCase(token) || "overworld".equalsIgnoreCase(token)) {
            for (final World world : Bukkit.getWorlds()) {
                if (world.getEnvironment() == World.Environment.NORMAL) return world;
            }
        }
        if ("minecraft:the_nether".equalsIgnoreCase(token) || "the_nether".equalsIgnoreCase(token) || "nether".equalsIgnoreCase(token)) {
            for (final World world : Bukkit.getWorlds()) {
                if (world.getEnvironment() == World.Environment.NETHER) return world;
            }
        }
        if ("minecraft:the_end".equalsIgnoreCase(token) || "the_end".equalsIgnoreCase(token) || "end".equalsIgnoreCase(token)) {
            for (final World world : Bukkit.getWorlds()) {
                if (world.getEnvironment() == World.Environment.THE_END) return world;
            }
        }
        for (final World world : Bukkit.getWorlds()) {
            if (world.getName().equalsIgnoreCase(token)) return world;
        }
        return null;
    }

    private static Path regionDir(final World world) {
        final Path path = world.getWorldFolder().toPath().toAbsolutePath().resolve("region");
        return Files.isDirectory(path) ? path : null;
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
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private void send(final CommandSender sender, final String message) {
        sender.sendMessage("[Trimmy] " + message);
    }

    private void sendSync(final CommandSender sender, final String message) {
        Bukkit.getScheduler().runTask(plugin, () -> send(sender, message));
    }

    private static final class PendingTrim {
        final String worldName;
        final String shapeName;
        final double centerX;
        final double centerZ;
        final double radiusX;
        final double radiusZ;
        final TrimOptions options;
        final long expiresAt;

        PendingTrim(final String worldName, final String shapeName, final double centerX, final double centerZ,
                    final double radiusX, final double radiusZ, final TrimOptions options, final long expiresAt) {
            this.worldName = worldName;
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
'''

PAPER_CLAIMS_FILE = '''package network.vonix.trimmy.paper;

import network.vonix.trimmy.data.Json;
import network.vonix.trimmy.trim.ChunkClaims;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional generic claim protection for Paper servers: {@code plugins/Trimmy/claims.json}
 * is a JSON array of claim rectangles:
 * {@code [{"world":"world","minX":0,"maxX":15,"minZ":0,"maxZ":15}]} (block coords,
 * inclusive; or minChunkX/maxChunkX/minChunkZ/maxChunkZ chunk coords).
 */
public final class PaperClaimsFile implements ChunkClaims {
    public static final String PROVIDER = "claimsfile";
    public static final String FILE_NAME = "claims.json";

    private final Map<Long, BitSet> claimedByRegion;
    private final int claimCount;

    private PaperClaimsFile(final Map<Long, BitSet> claimedByRegion, final int claimCount) {
        this.claimedByRegion = claimedByRegion;
        this.claimCount = claimCount;
    }

    public static PaperClaimsFile load(final Path pluginDataDirectory, final String worldName) throws IOException {
        if (pluginDataDirectory == null) {
            return new PaperClaimsFile(Map.of(), 0);
        }
        final Path file = pluginDataDirectory.resolve(FILE_NAME);
        if (!Files.isRegularFile(file)) {
            return new PaperClaimsFile(Map.of(), 0);
        }
        try {
            final Object root = Json.parse(Files.readString(file, StandardCharsets.UTF_8));
            if (!(root instanceof List)) {
                throw new IOException("expected a JSON array");
            }
            final Map<Long, BitSet> claimed = new HashMap<>();
            int count = 0;
            for (final Object item : (List<?>) root) {
                if (!(item instanceof Map)) {
                    throw new IOException("claim entry is not an object");
                }
                @SuppressWarnings("unchecked")
                final Map<String, Object> entry = (Map<String, Object>) item;
                final Object worldValue = entry.get("world");
                if (worldValue != null && !worldName.equals(String.valueOf(worldValue))) {
                    continue;
                }
                final int minChunkX;
                final int maxChunkX;
                final int minChunkZ;
                final int maxChunkZ;
                if (entry.containsKey("minChunkX")) {
                    minChunkX = intValue(entry.get("minChunkX"));
                    maxChunkX = intValue(entry.get("maxChunkX"));
                    minChunkZ = intValue(entry.get("minChunkZ"));
                    maxChunkZ = intValue(entry.get("maxChunkZ"));
                } else {
                    minChunkX = intValue(entry.get("minX")) >> 4;
                    maxChunkX = intValue(entry.get("maxX")) >> 4;
                    minChunkZ = intValue(entry.get("minZ")) >> 4;
                    maxChunkZ = intValue(entry.get("maxZ")) >> 4;
                }
                for (int cx = Math.min(minChunkX, maxChunkX); cx <= Math.max(minChunkX, maxChunkX); ++cx) {
                    for (int cz = Math.min(minChunkZ, maxChunkZ); cz <= Math.max(minChunkZ, maxChunkZ); ++cz) {
                        final long key = ((long) (cx >> 5) << 32) | ((cz >> 5) & 0xFFFFFFFFL);
                        claimed.computeIfAbsent(key, ignored -> new BitSet(1024))
                                .set((cx & 31) + (cz & 31) * 32);
                    }
                }
                count++;
            }
            return count == 0 ? new PaperClaimsFile(Map.of(), 0) : new PaperClaimsFile(claimed, count);
        } catch (final RuntimeException | IOException e) {
            throw new IOException("invalid " + FILE_NAME + " in " + file + ": "
                    + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), e);
        }
    }

    private static int intValue(final Object value) {
        if (!(value instanceof Number)) {
            throw new IllegalArgumentException("expected number, got " + value);
        }
        final long number = ((Number) value).longValue();
        if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("number out of range");
        }
        return (int) number;
    }

    @Override
    public boolean isClaimed(final int chunkX, final int chunkZ) {
        final BitSet bits = claimedByRegion.get(((long) (chunkX >> 5) << 32) | ((chunkZ >> 5) & 0xFFFFFFFFL));
        return bits != null && bits.get((chunkX & 31) + (chunkZ & 31) * 32);
    }

    @Override
    public String providerName() {
        return PROVIDER;
    }

    @Override
    public int claimCount() {
        return claimCount;
    }
}
'''


def write(path: Path, text: str):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")


def generate():
    if LANE.exists():
        shutil.rmtree(LANE)
    LANE.mkdir(parents=True)
    write(LANE / "settings.gradle", "rootProject.name = 'trimmy-paper'\n")
    write(LANE / "build.gradle", PAPER_GRADLE)
    write(LANE / ".gitignore", ".gradle/\nbuild/\nout/\n")
    # copy shared pure core (data, dimension, region, trim, TrimmyConfig) and tests
    src = SHARED / "main/java/network/vonix/trimmy"
    dst = LANE / "src/main/java/network/vonix/trimmy"
    for sub in ["data", "dimension", "region", "trim"]:
        shutil.copytree(src / sub, dst / sub)
    shutil.copy2(src / "TrimmyConfig.java", dst / "TrimmyConfig.java")
    shutil.copy2(src / "TrimmyCore.java", dst / "TrimmyCore.java")
    shutil.copy2(src / "TrimmyLog.java", dst / "TrimmyLog.java")
    shutil.copy2(src / "BackupRunner.java", dst / "BackupRunner.java")
    # Paper has no Minecraft region cache to evict: a dependency-free handler stub keeps
    # TrimmyCore (version, config directory) usable without the mod platform package.
    write(dst / "platform/RegionCacheHandler.java", PAPER_CACHE_HANDLER_STUB)
    (LANE / "src/test/java/network/vonix/trimmy").mkdir(parents=True, exist_ok=True)
    shutil.copy2(SHARED / "test/java/network/vonix/trimmy/BackupRunnerTest.java",
                 LANE / "src/test/java/network/vonix/trimmy/BackupRunnerTest.java")
    # tests
    shutil.copytree(SHARED / "test/java/network/vonix/trimmy/trim",
                    LANE / "src/test/java/network/vonix/trimmy/trim")
    shutil.copytree(SHARED / "test/java/network/vonix/trimmy/dimension",
                    LANE / "src/test/java/network/vonix/trimmy/dimension")
    shutil.copy2(SHARED / "test/java/network/vonix/trimmy/TrimmyConfigTest.java",
                 LANE / "src/test/java/network/vonix/trimmy/TrimmyConfigTest.java")
    # paper classes
    write(dst / "paper/TrimmyPlugin.java", PLUGIN_SOURCE)
    write(dst / "paper/PaperTrimmy.java", PAPER_TRIM)
    write(dst / "paper/PaperClaimsFile.java", PAPER_CLAIMS_FILE)
    write(LANE / "src/main/resources/plugin.yml", PLUGIN_YML)
    # gradle wrapper from existing 1.18.2 lane
    wrapper_src = ROOT / "trimmy-1.18.2-fabric-forge"
    for f in ["gradlew", "gradlew.bat"]:
        shutil.copy2(wrapper_src / f, LANE / f)
    os.chmod(LANE / "gradlew", 0o755)
    shutil.copytree(wrapper_src / "gradle", LANE / "gradle")


if __name__ == "__main__":
    generate()
    print("generated trimmy-paper")
