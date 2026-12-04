#!/usr/bin/env bash
# Undo the Shield setup: re-enable everything shield/debloat.txt disabled, hand Home back to the stock
# launcher, put the stock screensaver back and uninstall the Shield helper.
#   TV_HOST=<shield ip> shield/restore.sh
#   SCREEN_OFF_MS=<ms> sets the screensaver delay it puts back (default 300000, five minutes).
# Needs Network debugging ON on the Shield (Settings > Device Preferences > Developer options).
# Packages that were already disabled before the list was applied stay disabled (tools/restore.sh reads the
# record tools/disable.sh wrote).
set -euo pipefail
: "${TV_HOST:?set TV_HOST to the Shield IP}"
cd "$(dirname "$0")/.."
PY=tools/venv/bin/python
[ -x "$PY" ] || PY=tools/venv/Scripts/python.exe
tools/restore.sh shield/debloat.txt com.google.android.tvlauncher
"$PY" -I tools/tv.py 'settings put secure screensaver_components com.google.android.backdrop/.Backdrop'
SCREEN_OFF_MS="${SCREEN_OFF_MS:-300000}"
case "$SCREEN_OFF_MS" in '' | *[!0-9]*) echo "SCREEN_OFF_MS must be a number of milliseconds" >&2; exit 2 ;; esac
"$PY" -I tools/tv.py "settings put system screen_off_timeout $SCREEN_OFF_MS"
# The helper would otherwise keep detaching the Shield's own volume slider after every start and keep listening
# for the phone remote on TCP 7373. Its slider change lasts until the Shield restarts.
"$PY" -I tools/tv.py 'pm uninstall com.gathin.boothelper; true'
echo "Restored. The screensaver is Google Backdrop again, after ${SCREEN_OFF_MS} ms, and the helper is uninstalled:"
echo "restart the Shield so its own volume slider comes back."
echo "Optional: tools/tv.py 'pm uninstall com.gathin.btconnect; pm uninstall com.gathin.netmenu; pm uninstall com.gathin.auraclock'"
echo "Optional: remove the launcher with  tools/tv.py 'pm uninstall com.gathin.tvhome'"
