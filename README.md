# ATM10 client mods

Extra client mods for our All the Mods 10 server, on top of the CurseForge pack.

## Players

### Windows

1. Download **[ATM10-Updater.cmd](https://github.com/petterblaasmo/atm10-client-mods/releases/latest/download/ATM10-Updater.cmd)** once and double-click it.
2. Answer **Y** when it asks to keep the mods updated automatically. That's it.

From then on it runs invisibly at sign-in and every 30 minutes, updates itself, and shows a Windows notification when mods were updated.

An **ATM10 icon** in the taskbar (under the **^** arrow) shows the status: green is up to date, orange means an update is waiting for you to close Minecraft, red means the last check failed. Right-click it for **Check for updates now**, **Open mods folder** and **Open log**; double-click checks right away. To stop it starting with Windows, turn off **ATM10 Updater** in Task Manager → Startup apps.

When you start the game while an update is waiting, the title screen says so. Click **Quit & update**: the game closes, the mods install within a minute, and you get a notification. Then start the game again. (Without automatic updates, the screen asks you to run the updater yourself.)

The updater finds your ATM10 instance, verifies every download, and removes old versions it installed. It never touches the rest of your pack. If Windows SmartScreen warns about the file, choose **More info → Run anyway**.

To turn automatic updates off: `schtasks /Delete /TN "ATM10 Updater" /F`. Logs: `%LOCALAPPDATA%\ATM10-Updater\updater.log`.

### Mac

1. Open **Terminal**, paste this and press Return:
   ```bash
   bash <(curl -fsSL https://github.com/petterblaasmo/atm10-client-mods/releases/latest/download/atm10-updater.sh)
   ```
2. Answer **Y** when it asks to keep the mods updated automatically.

It works the same as on Windows: checks at login and every 30 minutes, a macOS notification when mods were updated, and **Quit & update** on the title screen when an update is waiting.

To turn automatic updates off: `launchctl bootout gui/$(id -u)/com.github.petterblaasmo.atm10-updater; rm ~/Library/LaunchAgents/com.github.petterblaasmo.atm10-updater.plist`. Logs: `~/Library/Logs/ATM10-Updater.log`.

## Admins

On the server, after changing mods:

```bash
cd ~/atm10-client-updater && git pull -q && cd publisher
python3 publish.py --updater ../updater/ATM10-Updater.cmd --mac-updater ../updater/atm10-updater.sh
```

`client-mods.json` lists which server jars players need. Use `{"pattern": "...", "curseforge": "<slug>"}` for third-party mods that must not be re-hosted; mods found on Modrinth are linked automatically. `--dry-run` prints the manifest without publishing.
