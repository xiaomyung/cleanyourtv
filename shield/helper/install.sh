#!/usr/bin/env bash
# Build the Shield helper (com.gathin.boothelper) and install it on the Shield: the stock volume slider fix after
# every start (what shield/hide-stock-volume.sh does once from a computer) and the phone remote's end.
#   TV_HOST=<shield ip> shield/helper/install.sh
# Needs Network debugging left on: the helper reaches the Shield's own ADB port (127.0.0.1:5555). The first time,
# the TV shows "Allow debugging?" for the helper's own key: tick "Always allow" and choose OK.
# Remove: tools/tv.py 'pm uninstall com.gathin.boothelper' and restart the Shield; then Developer options > Revoke
# USB debugging authorisations if its key should go too (that also forgets this computer's, which asks again once).
set -euo pipefail
: "${TV_HOST:?set TV_HOST to the TV IP address}"
cd "$(dirname "$0")"
TOOLS="$(cd ../../tools && pwd)"
PY=$TOOLS/venv/bin/python
[ -x "$PY" ] || PY=$TOOLS/venv/Scripts/python.exe
[ -x "$PY" ] || { echo "run: python3 -m venv tools/venv && tools/venv/bin/pip install -r tools/requirements.txt" >&2; exit 1; }
export MSYS_NO_PATHCONV=1
# Script paths stay relative: with MSYS_NO_PATHCONV, Git Bash would hand Windows Python a /c/... path.
tv() { "$PY" -I ../../tools/tv.py "$@"; }

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
[ -f local.properties ] || echo "sdk.dir=${ANDROID_HOME//\\//}" > local.properties
if [ -n "${JAVA_HOME:-}" ]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
./gradlew assembleRelease -q --console=plain

"$PY" -I ../../tools/b64push.py app/build/outputs/apk/release/app-release.apk /data/local/tmp/shield-helper.apk
OUT=$(tv 'pm install -r /data/local/tmp/shield-helper.apk; rm -f /data/local/tmp/shield-helper.apk')
echo "$OUT"
case "$OUT" in *Success*) ;; *) echo "ERROR: pm install failed" >&2; exit 1 ;; esac
# A newly installed app receives nothing until it has been started once: this is that start.
tv 'am broadcast --include-stopped-packages -n com.gathin.boothelper/.Boot -a com.gathin.boothelper.APPLY >/dev/null; echo asked'
