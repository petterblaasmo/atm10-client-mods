# AGENTS.md

Instructions for AI agents working on this repo. Read fully before changing anything.

## What this is

Players use the **CurseForge app** with the official **All the Mods 10** pack. Our server runs extra mods on top of it. This repo ships those extra client mods:

| Part | Runs on | Role |
|---|---|---|
| `updater/ATM10-Updater.cmd` | Players' Windows PCs | One double-click: finds the ATM10 instance, syncs extra mods from the latest release manifest |
| `updater/atm10-updater.sh` | Players' Macs | Same behaviour, run once with `bash <(curl -fsSL .../atm10-updater.sh)` in Terminal |
| `publisher/publish.py` | The game server | Builds `manifest.json` from server jars and creates a GitHub release |
| `publisher/client-mods.json` | The game server | Which server jars players need, and where each is downloaded from |
| `mods/` | Source | Our own mods: `atm10-ae2-tweaks` (client + server, shipped to players), `atm10-update-check` (client only, shipped to players) and `atm10-perf` (server only). Jars are built outside git and installed on the server by hand: `mods/`, or `client-only-mods/` for client-only mods |

Players fetch `https://github.com/petterblaasmo/atm10-client-mods/releases/latest/download/manifest.json`. The release marked **Latest** is what every player gets, so a release is a production deploy: players with automatic updates install it within 30 minutes, without any action.

Automatic updates: on the first interactive run the updater copies itself to `%LOCALAPPDATA%\ATM10-Updater\ATM10-Updater.ps1` and registers the per-user scheduled task `ATM10 Updater` (at logon + every 30 min, `conhost.exe --headless ... -Background`). Background runs never prompt, log to `updater.log` there, show Windows toast notifications, and self-update by comparing the installed script with `manifest.updater.sha256`. Player settings live in `%APPDATA%\ATM10-Updater\settings.json` (`instance`, `autoUpdate`, `notifiedVersion`, `trayInstalled`).

Taskbar icon (Windows only): the same script with `-Tray` runs a WinForms `NotifyIcon` (single instance via the `Local\ATM10-Updater-Tray` mutex). Every run writes its outcome to `status.json` in the install folder (`up-to-date`, `updated`, `waiting`, `failed`); the icon colour and menu follow that file. **Check for updates now** starts the `ATM10 Updater` task. The first run that sees the scheduled task installed adds the HKCU `Run` value `ATM10 Updater` once (`trayInstalled`), so a player who removes it keeps it off, and starts the icon through `Win32_Process.Create` so it outlives the task. A tray process keeps running the code it started with; a self-update reaches it at the next sign-in.

In-game prompt: when the game starts, the `atm10-update-check` mod compares the instance with the latest manifest, using the same rules as the updater, and shows the result on the title screen. If anything is pending and the installed background updater manages this instance (its saved `instance` setting), it offers **Quit & update**: it writes the game's process id to `update-requested` in the updater's install folder (`%LOCALAPPDATA%\ATM10-Updater`, or `~/Library/Application Support/ATM10-Updater` on Mac), starts the scheduled task (`schtasks /Run`) or LaunchAgent (`launchctl kickstart`), and quits. A background run that finds a request less than 10 minutes old waits up to 5 minutes for that process to exit, instead of postponing the update to its next scheduled run. Otherwise the screen tells the player to run the updater and links to the release page. Keep the mod's pending-change rules in sync with `Get-PendingChanges`, or players get a prompt the updater never clears.

The Mac updater mirrors this: it installs itself to `~/Library/Application Support/ATM10-Updater/atm10-updater.sh` with settings in `settings` next to it, registers the LaunchAgent `com.github.petterblaasmo.atm10-updater` (at login + every 30 min, `--background`). launchd starts it through `ATM10 Updater.app` next to the script, a generated AppleScript applet: macOS privacy protection blocks `~/Documents` for a bare background bash, and only an app can ask the player for access. Rebuilding that app resets the player's grant, so the self-update only replaces the script. It logs to `~/Library/Logs/ATM10-Updater.log`, and self-updates from `manifest.macUpdater`. Instances are found in `~/Documents/curseforge/minecraft/Instances`.

## Server facts

- SSH host alias `atm10` (Ubuntu, Tailscale). Agents in T3 Code may have it as a linked environment.
- Minecraft server: `/opt/minecraft/atm10` (NeoForge 1.21.1), jars in `mods/`, owned by user `minecraft`. User `petter` can read them, no sudo needed.
- This repo is cloned at `~/atm10-client-updater` on the server. `gh` there is authenticated with a fine-grained token limited to this repo (Contents: read/write). Never print, copy or replace that token; if it expired, ask the owner for a new one.

## Publishing an update (the common task)

```bash
ssh atm10
cd ~/atm10-client-updater && git pull -q && cd publisher
python3 publish.py --dry-run                                  # review the manifest first
python3 publish.py --updater ../updater/ATM10-Updater.cmd --mac-updater ../updater/atm10-updater.sh   # publish
```

- The script exits without publishing when nothing changed; `--force` overrides that.
- Always attach `--updater` and `--mac-updater` so the latest release keeps both player download links working.
- Tell the owner the new tag. Players must close the game and run the updater.

## Adding or removing a client mod

1. Decide if players need it. Content mods (new blocks, items, entities, registries) and client tweaks: yes. Server-only mods (Chunky, BlueMap, `atm10-blocklog`, `atm10-perf`): no.
2. Edit `include` in `publisher/client-mods.json`. Use a version wildcard (`name-*.jar`) so updates are picked up; the pattern must match exactly one jar. It also becomes the updater's `replaces` pattern, which deletes old versions on players' PCs, so keep it specific to that mod.
3. Pick the download source, in this order:
   - On Modrinth: nothing to do, matched automatically by SHA-1.
   - Third-party on CurseForge: `{ "pattern": "x-*.jar", "curseforge": "<slug>" }`.
   - Our own mods, or licenses that allow redistribution (MIT, Apache, LGPL...): uploaded to the release automatically.
   - Client-only mods (they would crash a dedicated server, e.g. `side="CLIENT"` on every dependency): put the jar in `clientDir` (`/opt/minecraft/atm10/client-only-mods`, not loaded by the server) and add `"clientOnly": true`. Rename jars whose names the updater would refuse; Modrinth still matches them by SHA-1.
4. **Licensing rule:** never re-host a third-party jar marked "All Rights Reserved" or without a license. Check `license` in its `META-INF/neoforge.mods.toml`. If it is not on Modrinth or CurseForge, stop and ask the owner.
5. Commit, push, `git pull` on the server, dry-run, publish.

## Changing the updater

Keep these invariants; each one prevents breaking players' installs:

- Only delete files the updater installed (tracked in `mods/.atm10-updater-state.json`) or files matching an entry's `replaces` pattern. Never touch the rest of the pack.
- Validate every manifest field before use: paths must match `^mods/<safe name>.jar$`, URLs must be HTTPS, `replaces` must be a safe single-wildcard pattern.
- Download to a temp file, verify sha256, then move into place. A failed download must leave no partial jar.
- Refuse to run while Minecraft runs from that instance.
- Must work on stock **Windows PowerShell 5.1**: no `??`, `?.`, ternaries or `&&`; use `-UseBasicParsing`.
- The Mac updater must keep these invariants too, and run on stock macOS: **bash 3.2** (no associative arrays, `mapfile`, or `set -u` with empty arrays) and only built-in tools (`curl`, `shasum`, `osascript`, `launchctl`; JSON is parsed with JavaScript for Automation). It keeps **LF** line endings.
- The `.cmd` file must keep **CRLF** line endings (`.gitattributes` enforces it); the first lines are a batch/PowerShell polyglot.
- A broken updater release reaches every background install automatically. Test background mode (`-File <copy>.ps1 -Background`) before publishing, and remember that only a working updater can fix itself.
- Background mode must never prompt or block; interactive-only steps go through `Initialize-AutoUpdate`.
- Changing the manifest format means bumping `schema` in both files. Old updaters then tell players to download the new one, so publish with `--updater` and `--mac-updater` in the same release.

## Testing the updater

Test against a fake instance; never against a real player install:

```powershell
$T = "$env:TEMP\atm10-test"
New-Item -ItemType Directory "$T\inst\mods" -Force | Out-Null
'{}' | Set-Content "$T\inst\minecraftinstance.json"
$env:ATM10_INSTANCE = "$T\inst"
$env:ATM10_MANIFEST_URL = "file:///$($T -replace '\\','/')/manifest.json"   # omit to use the live release
"`n" | cmd /c updater\ATM10-Updater.cmd; "exit=$LASTEXITCODE"
```

On a Mac, isolate `HOME` so nothing touches the real install or LaunchAgents:

```bash
T=$(mktemp -d); mkdir -p "$T/home" "$T/inst/mods"; echo '{}' > "$T/inst/minecraftinstance.json"
echo n | HOME="$T/home" ATM10_INSTANCE="$T/inst" bash updater/atm10-updater.sh; echo "exit=$?"
HOME="$T/home" ATM10_INSTANCE="$T/inst" bash updater/atm10-updater.sh --background; cat "$T/home/Library/Logs/ATM10-Updater.log"
```

Also test auto-discovery without `ATM10_INSTANCE`: point `$env:USERPROFILE` and `$env:APPDATA` at a temp folder containing `curseforge\minecraft\Instances\All the Mods 10\` with exactly one instance, then with two. PowerShell unrolls one-element arrays returned from functions; wrap such calls in `@(...)`.

Cover at least: fresh install, a second run that changes nothing, an old version replaced, a stale managed file removed, an unrelated jar kept, a checksum mismatch (exit 1, no file left), an unsafe path refused (exit 1).

## Building our own mods

`mods/atm10-ae2-tweaks/build.ps1` compiles on a Windows PC against the CurseForge install. Server-side changes can also be compiled on the server with its JDK: classpath `/opt/minecraft/atm10/libraries` (NeoForge server + universal, `server-1.21.1-*-srg.jar`, sponge-mixin) plus the AE2 jar from `mods/`. Bump `version` in `neoforge.mods.toml`, keep the previous jar in `/opt/minecraft/mod-backups/`, restart the server and check the log for mixin errors before publishing.

## Conventions

- Conventional commits: `<type>(<scope>): <subject>`, imperative, ≤ 50 chars, no AI attribution lines.
- English only. Keep the code minimal and self-documenting.
- Ask the owner before deleting releases or making the repo private; players depend on the `latest` links.
