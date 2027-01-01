# Configuration

Trimmy uses a single TOML config file in the server’s config directory:

```text
<server>/config/trimmy.toml          (mod lanes)
<server>/plugins/Trimmy/trimmy.toml  (Paper/Spigot plugin)
```

The file is created with defaults on first startup (mod construction / server
start). It is reloaded when the server starts and whenever `/trimmy reload` is run.

## Default file

```toml
# Trimmy configuration.
# This file is TOML; keys are bare, values are quoted strings, numbers or arrays.

# Default inclusive maximum InhabitedTime in ticks (20 ticks = 1 second).
inhabitedTimeTicks = 6000

# How long a trim confirmation stays valid, in seconds (clamped to 10..600).
confirmTimeoutSeconds = 60

# Dimensions that are never trimmed. A trim targeting one of these is refused.
deniedDimensions = []

# Dimensions explicitly allowed to be trimmed, even if Trimmy does not
# recognise them as ordinary world dimensions.
allowedDimensions = []

# When true, dimensions Trimmy cannot classify are trimmed as well.
# Keep this false so unknown dimensions are skipped (fail closed).
allowUnknownDimensions = false

# Backup command run before every real trim and via /trimmy backup.
# Empty disables the hook; a failing hook aborts the trim before anything is deleted.
backupCommand = ""

# Seconds the backup command may run before it is killed (clamped to 10..3600).
backupTimeoutSeconds = 600

# Write a JSON report after every dry-run and real trim.
exportReports = true

# Scheduled automatic trims. Disabled by default; scheduled runs are dry-runs
# unless schedule.dryRun is explicitly set to false.
[schedule]
enabled = false
intervalMinutes = 1440
warningMinutes = 5
mode = "inhabited"
inhabitedTimeTicks = 6000
shape = "square"
centerX = 0.0
centerZ = 0.0
radiusX = 0.0
radiusZ = 0.0
side = "outside"
dryRun = true
maxOnlinePlayers = 0
dimensions = []
```

## Fields

| Field | Type | Default | Valid range | Meaning |
| --- | --- | --- | --- | --- |
| `inhabitedTimeTicks` | integer | `6000` | `>= 0` (negative clamped to `0`) | Default inclusive maximum `InhabitedTime` in ticks used when a `trimmy trim` command omits an explicit filter token. `6000` ticks = 5 minutes of player proximity. A command token (`6000`, `inhabited=...`) overrides this for that command. |
| `confirmTimeoutSeconds` | integer | `60` | `10..600` (clamped) | How long a real `/trimmy trim` confirmation remains valid before `/trimmy confirm` rejects it as expired. |
| `deniedDimensions` | array of strings | `[]` | any dimension id | Dimensions that are **never** trimmed. A trim that targets one of these is refused before anything runs and nothing is deleted. |
| `allowedDimensions` | array of strings | `[]` | any dimension id | Dimensions explicitly permitted to be trimmed, even if Trimmy cannot recognise them as ordinary world dimensions. Personal/per-player dimensions are never trimmable, even when listed here. |
| `allowUnknownDimensions` | boolean | `false` | `true` / `false` | When `false` (the default) any dimension Trimmy cannot classify is skipped. When `true` unrecognised dimensions are trimmable — this is not recommended. |
| `backupCommand` | string | `""` | shell command | Command run on the server host before every real trim and by `/trimmy backup`. Empty disables the hook. A configured hook that fails, times out or cannot start **aborts the trim before anything is deleted**. |
| `backupTimeoutSeconds` | integer | `600` | `10..3600` (clamped) | Wall-clock budget for one backup hook run; a hook that exceeds it is killed and counts as a failure. |
| `exportReports` | boolean | `true` | `true` / `false` | Write a timestamped JSON report after every dry-run and real trim. |

Ticks conversion used by command suffixes: 20 ticks/second, 1200 ticks/minute,
72,000 ticks/hour, 1,728,000 ticks/day.

## `[schedule]` — automatic trims

| Field | Type | Default | Meaning |
| --- | --- | --- | --- |
| `enabled` | boolean | `false` | Turns scheduled runs on. |
| `intervalMinutes` | integer | `1440` | Minutes between runs (clamped to `>= 15`). The first run happens one full interval after the schedule is armed (server start), never immediately. |
| `warningMinutes` | integer | `5` | How long before the run a `WARN` announcement goes out (`0` disables it, clamped `0..60`). |
| `mode` | string | `inhabited` | `inhabited` applies `inhabitedTimeTicks` as a maximum; `unclaimed` deletes every unclaimed chunk in the selection (no inhabited bound). |
| `inhabitedTimeTicks` | integer | `6000` | Inhabited bound for `inhabited` mode. |
| `shape` | string | `square` | `square` or `circle`. |
| `centerX` / `centerZ` | number | `0` | Selection centre in block coordinates. |
| `radiusX` / `radiusZ` | number | `0` | Selection radius (negative clamps to 0). |
| `side` | string | `outside` | `outside` trims chunks outside the shape, `inside` inside it. |
| `dryRun` | boolean | `true` | Scheduled runs scan but never delete unless set to `false`. **A real scheduled trim is refused unless `backupCommand` is set.** |
| `maxOnlinePlayers` | integer | `0` | The run only starts when at most this many players are online. When more are, the run is postponed and re-checked every 5 minutes. |
| `dimensions` | array of strings | `[]` | Dimension ids the run targets; empty means every dimension the policy permits. The dimension denylist and personal-dimension skipping still apply. |

Behaviour notes:

- A scheduled run never overlaps another Trimmy job; a busy worker holds the run.
- Scheduled runs respect the dimension policy exactly like manual runs: denied and
  personal dimensions are skipped and reported, and a broken config refuses
  everything.
- An unrecognised `mode`, `shape` or `side` disables the schedule (fail closed for the
  automated path) without affecting manual trims.
- Scheduled runs write the same JSON report as manual runs (`triggered_by=scheduled`).

## Trim reports

With `exportReports = true` (the default) every dry-run and real trim writes one JSON
file per run:

```text
<config>/trimmy-reports/trim-<UTC yyyyMMdd-HHmmss>.json   (mod lanes)
<plugins>/Trimmy/reports/trim-<UTC yyyyMMdd-HHmmss>.json   (Paper plugin)
```

The document contains `trimmy` (version), `timestamp`, `triggered_by`
(`command` / `confirm` / `scheduled`), `dry_run`, `cancelled`, `backup` (outcome),
totals (`chunks_deleted`, `estimated_bytes`, `reclaimable_bytes`, `kept_inhabited`,
`skipped_claimed`, `unclaimed_eligible`, `skipped_regions`, `regions_scanned`,
`whole_regions`), a `dimensions` array with those counters per dimension plus
`mode`, `threshold_ticks`, `elapsed_seconds`, `cancelled` and the aggregated
`warnings`, and a `skipped_dimensions` array with `id` and `reason`
(`denied_by_config`, `personal_dimension`, `unknown_dimension`, `config_error`).
Each run prints `TRIMMY_REPORT path=<file>`.

## Backup hook

`backupCommand` runs through the system shell (`/bin/sh -c` on Linux/macOS,
`cmd.exe /c` on Windows) on the Trimmy worker thread, with the server's working
directory. Its output is captured into the server log. The trim only starts after the
hook exits with code 0; any other outcome aborts the run **before anything is
deleted** and writes a report with `"cancelled": true`. `/trimmy backup` runs the hook
manually without starting a trim.

Example:

```toml
backupCommand = "tar czf /srv/backups/world-$(date +%s).tgz /srv/mc/world"
backupTimeoutSeconds = 1200
```

## Dimension exclusion

Trimmy refuses to trim a dimension unless it is confident the dimension is an
ordinary world dimension. The check runs **before** the claim data is read, before
any region file is scanned and before a confirmation is created.

The rules, in order:

1. **Denied by config** — the dimension is listed in `deniedDimensions`. The trim
   is refused with a message and nothing is deleted.
2. **Personal dimension** — the dimension id or path looks like a personal or
   per-player dimension (compact machines, pocket dimensions, per-player worlds,
   or anything containing a player UUID). It is skipped even when it is not in
   the denylist, and even when it is listed in `allowedDimensions`.
3. **Allowed by config** — the dimension is listed in `allowedDimensions`. It is
   trimmable.
4. **Vanilla** — `minecraft:overworld`, `minecraft:the_nether` and
   `minecraft:the_end` are always trimmable.
5. **Unknown** — anything else is skipped. Set `allowUnknownDimensions = true`
   to trim unrecognised dimensions, or add the dimension to `allowedDimensions`.

Matching ignores the namespace and treats dashes and underscores as the same, so
`minecraft:the-nether`, `the_nether` and `THE_NETHER` all refer to the same
dimension.

If the config file cannot be parsed, Trimmy uses safe defaults **and refuses
every dimension** until the file is fixed (fail closed). `/trimmy reload` prints
a warning when this happens.

### Skipped dimension output

`/trimmy status` and `/trimmy trim` list every dimension that was skipped and
why:

```text
TRIMMY_STATUS worlds=4 threshold_ticks=6000 trimmable=2 skipped=2
TRIMMY_SKIPPED_DIMENSION world=compactmachines:player_machine reason=personal_dimension
TRIMMY_SKIPPED_DIMENSION world=minecraft:the_end reason=denied_by_config
TRIMMY_SKIPPED_DIMENSIONS count=2 skipped=2 skipped (denied_by_config, personal_dimension)
```

The `reason` values are `denied_by_config`, `personal_dimension`,
`unknown_dimension` and `config_error`. Each skip is also reported in plain
language, e.g. `Dimension 'minecraft:the_end' is listed in deniedDimensions and
is never trimmed.`

## Loading and reload behavior

1. **Startup** — `TrimmyConfig.load(configDirectory)` reads `config/trimmy.toml`.
   - If the file does not exist, defaults are written to disk.
   - If the file cannot be read or is malformed TOML, Trimmy logs a warning, falls
     back to defaults (`6000` / `60`), refuses every dimension and rewrites the
     file with defaults.
2. **Server starting** — config is reloaded once more when the server finishes
   loading.
3. **`/trimmy reload`** — rereads the file and prints:
   `Configuration reloaded: inhabitedTimeTicks=<n> confirmTimeoutSeconds=<n> deniedDimensions=<n> allowedDimensions=<n> allowUnknownDimensions=<bool>`.
4. Changes apply to subsequent commands. A pending confirmation created before a
   reload keeps the options captured when it was created; a new command uses the
   new config threshold. A confirmation is also re-checked against the dimension
   policy at `/trimmy confirm` time, so denying a dimension after the request was
   created stops the trim.

## Migrating from the 1.4.0 JSON config

Trimmy 1.5.0 uses TOML. If a legacy `trimmy.json` is found next to the new
`trimmy.toml`, its `inhabitedTimeTicks` and `confirmTimeoutSeconds` are migrated
once into the TOML file. The JSON file is never written again and can be deleted
once the migration has happened.

## Validation and edge cases

- Out-of-range values are clamped: negative `inhabitedTimeTicks` → `0`;
  `confirmTimeoutSeconds` below 10 → `10`, above 600 → `600`.
- Extra/unknown keys are ignored.
- Missing keys use the defaults (`6000`, `60`, empty denylist).
- A config file that is valid TOML but wrong types (e.g. a string where a number
  is expected) is reported as a read failure, falls back to defaults, refuses
  every dimension and rewrites the file.
- Config is global (all dimensions/worlds of the server process); there are no
  per-world config sections.
- Trimmy never edits the world save or claim files while loading config.

## Safe tuning guidance

- **Threshold:** `6000` ticks (5 minutes) is the default and matches the Vonix
  trim policy. Lower values trim more aggressively (chunks players only briefly
  visited); higher values preserve more recently/lightly used chunks.
- **Confirmation timeout:** keep enough time to review the prompt; 60 seconds is
  appropriate for a single operator. Large value only reduces the safety window.
- **Dry-run first:** config changes do not bypass the dry-run/confirm workflow.
  Run a dry-run after changing the threshold and compare `chunks`,
  `kept_inhabited`, and claim counts before any real trim.
- **Per-command override:** prefer passing the threshold explicitly in scheduled
  procedures (e.g. `outside 6000`) so a config edit cannot silently change a trim
  policy; the config default is used when no explicit token is supplied.
- **Denylist:** add every dimension that must never be trimmed, including ones
  added by mods later. Personal dimensions are skipped automatically, but the
  denylist is the guarantee that survives a rename or a new mod.
