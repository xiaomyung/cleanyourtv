#!/usr/bin/env bash
# Build and install the whole Shield setup from the repo: the launcher with the remote's key helper, the
# xiaomiao theme, Bluetooth Connect, the network menu, the Aura Clock screensaver and the Shield helper.
#   TV_HOST=<shield ip> shield/build-and-install.sh
#   THEME_DIR=<folder> picks another theme folder than themes/xiaomiao (a copy with your own dock_apps, say);
#   a relative path is read from the directory you run the script in.
# Needs JDK 17, the Android SDK (platform 34, build-tools 34.0.0; ANDROID_HOME, default ~/Android/Sdk), the repo's
# tools/venv, and Network debugging ON on the Shield. Debloating is a separate step: shield/README.md.
# INPUT_KEY_SERVICE=1 keeps the launcher's key helper on (remapped remote buttons, the volume capsule): Android
# switches it off on every reinstall. RESTORE_KEY_SERVICES=1 grants WRITE_SECURE_SETTINGS, so the launcher can
# switch it back on after a force stop and its Sleep and Screensaver rows can change the TV's settings.
set -euo pipefail
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
: "${TV_HOST:?set TV_HOST to the Shield IP}"
if [ -n "${THEME_DIR:-}" ]; then
    [ -d "$THEME_DIR" ] || { echo "THEME_DIR: no such folder: $THEME_DIR" >&2; exit 2; }
    THEME_DIR="$(cd "$THEME_DIR" && pwd)"
fi
cd "$(dirname "$0")/.."
PY=tools/venv/bin/python
[ -x "$PY" ] || PY=tools/venv/Scripts/python.exe
INPUT_KEY_SERVICE=1 RESTORE_KEY_SERVICES=1 launcher/build-and-install.sh
# The menu behind the top bar's Bluetooth button (top_bar_apps in the theme) is its own small app.
addons/bluetooth-connect/install.sh
# The menu behind the network button.
shield/network-menu/install.sh
# The screensaver; it also fetches the weather Home shows after the date.
shield/aura-clock/install.sh
tools/theme.sh "${THEME_DIR:-themes/xiaomiao}"
# The Shield's own volume slider off, so only the launcher's capsule shows (until the next restart).
# It refuses on a firmware it was not checked on (after a SHIELD Experience update); that must not stop the
# helper below from being installed, nor the HOME key.
shield/hide-stock-volume.sh || echo "Stock volume slider not hidden (see above); the rest of the install goes on." >&2
# The helper that does the same on the Shield itself after every restart, and the phone remote's end.
shield/helper/install.sh
"$PY" -I tools/tv.py 'input keyevent HOME'
