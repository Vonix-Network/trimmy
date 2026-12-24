# Configuration

Trimmy uses a single JSON config file in the server’s config directory:

```text
<server>/config/trimmy.json          (mod lanes)
<server>/plugins/Trimmy/trimmy.json  (Paper/Spigot plugin)
```

The file is created with defaults on first startup (mod construction / server
start). It is reloaded when the server starts and whenever `/trimmy reload` is run.

## Default file

```json
{
  "inhabitedTimeTicks": 6000,
  "confirmTimeoutSeconds": 60
}
```

## Fields

| Field | Type | Default | Valid range | Meaning |
| --- | --- | --- | --- | --- |
| `inhabitedTimeTicks` | integer | `6000` | `>= 0` (negative clamped to `0`) | Default inclusive maximum `InhabitedTime` in ticks used when a `trimmy trim` command omits an explicit filter token. `6000` ticks = 5 minutes of player proximity. A command token (`6000`, `inhabited=...`) overrides this for that command. |
| `confirmTimeoutSeconds` | integer | `60` | `10..600` (clamped) | How long a real `/trimmy trim` confirmation remains valid before `/trimmy confirm` rejects it as expired. |

Ticks conversion used by command suffixes: 20 ticks/second, 1200 ticks/minute,
72,000 ticks/hour, 1,728,000 ticks/day.

## Loading and reload behavior

1. **Startup** — `TrimmyConfig.load(configDirectory)` reads `config/trimmy.json`.
   - If the file does not exist, defaults are written to disk.
   - If the file cannot be read or is malformed JSON, Trimmy logs a warning, falls
     back to defaults (`6000` / `60`), and rewrites the file with defaults.
2. **Server starting** — config is reloaded once more when the server finishes
   loading.
3. **`/trimmy reload`** — rereads the file and prints:
   `Configuration reloaded: inhabitedTimeTicks=<n> confirmTimeoutSeconds=<n>`.
4. Changes apply to subsequent commands. A pending confirmation created before a
   reload keeps the options captured when it was created; a new command uses the
   new config threshold.

## Validation and edge cases

- Out-of-range values are clamped: negative `inhabitedTimeTicks` → `0`;
  `confirmTimeoutSeconds` below 10 → `10`, above 600 → `600`.
- Extra/unknown JSON fields are ignored by Gson.
- Missing fields use Java defaults (`6000`, `60`) when deserializing a partial file.
- A config file that is valid JSON but wrong types (e.g. a string where a number is
  expected) is reported as a read failure, falls back to defaults and rewrites.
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
