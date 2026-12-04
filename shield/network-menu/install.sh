#!/usr/bin/env bash
# Build the network menu (the dropdown behind the launcher's network button) and install it on the TV.
#   TV_HOST=<tv ip> shield/network-menu/install.sh
# The launcher shows its button when com.gathin.netmenu is in the theme's top_bar_apps (themes/xiaomiao has it).
# Remove: tools/tv.py 'pm uninstall com.gathin.netmenu'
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

"$PY" -I ../../tools/b64push.py app/build/outputs/apk/release/app-release.apk /data/local/tmp/network-menu.apk
OUT=$(tv 'pm install -r /data/local/tmp/network-menu.apk; rm -f /data/local/tmp/network-menu.apk')
echo "$OUT"
case "$OUT" in *Success*) ;; *) echo "ERROR: pm install failed" >&2; exit 1 ;; esac
