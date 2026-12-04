#!/usr/bin/env bash
# Build the Aura Clock screensaver, install it on the TV and make it the screensaver.
#   TV_HOST=<tv ip> shield/aura-clock/install.sh
# The weather place comes from weather.city / weather.latitude / weather.longitude in
# shield/aura-clock/local.properties (see shield/README.md); without them there is no weather line.
# Remove: tools/tv.py 'pm uninstall com.gathin.auraclock', then pick another screensaver in Settings.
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

"$PY" -I ../../tools/b64push.py app/build/outputs/apk/release/app-release.apk /data/local/tmp/aura-clock.apk
OUT=$(tv 'pm install -r /data/local/tmp/aura-clock.apk; rm -f /data/local/tmp/aura-clock.apk')
echo "$OUT"
case "$OUT" in *Success*) ;; *) echo "ERROR: pm install failed" >&2; exit 1 ;; esac
tv 'settings put secure screensaver_components com.gathin.auraclock/.AuraDream; settings get secure screensaver_components'
