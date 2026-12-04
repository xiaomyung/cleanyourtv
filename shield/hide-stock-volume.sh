#!/usr/bin/env bash
# Take the Shield's own grey volume slider out of the way, so only the launcher's glass capsule shows.
#   TV_HOST=<shield ip> shield/hide-stock-volume.sh
# How: the audio service is told it has no volume panel (IAudioService.setVolumeController(null)), which the ADB
# shell may do (it holds STATUS_BAR_SERVICE). Nothing is disabled or changed on disk. It lasts until the Shield
# restarts (sleep is not a restart); then the slider is back, the capsule turns into its larger frosted form that
# covers it, and this script has to run once more. shield/helper does that by itself after every start.
# Undo: restart the Shield.
#
# The call is made by its number in this firmware's audio service, 69, read from the Shield's own
# /system/framework/framework.jar (IAudioService$Stub.TRANSACTION_setVolumeController). Another firmware may number
# it differently, and a wrong number calls some other function, so this refuses on any build but the one checked.
# After a SHIELD Experience update: pull framework.jar, unzip its classes*.dex, look the constant up with
# build-tools' dexdump, and put the number and the new fingerprint below and in
# shield/helper/app/src/main/res/values/options.xml.
set -euo pipefail
: "${TV_HOST:?set TV_HOST to the Shield IP}"
cd "$(dirname "$0")/.."
PY=tools/venv/bin/python
[ -x "$PY" ] || PY=tools/venv/Scripts/python.exe
CHECKED_BUILD='NVIDIA/mdarcy/mdarcy:11/RQ1A.210105.003/7825230_4387.0822:user/release-keys'
CALL=69
BUILD=$("$PY" -I tools/tv.py 'getprop ro.build.fingerprint' | tr -d '\r' | tail -1)
if [ "$BUILD" != "$CHECKED_BUILD" ]; then
    echo "This Shield runs $BUILD; the call number was checked for $CHECKED_BUILD. Not doing anything: see the comment in this script." >&2
    exit 1
fi
"$PY" -I tools/tv.py "service call audio $CALL null >/dev/null; settings put global cleanyourtv_stock_volume_hidden \$(settings get global boot_count); dumpsys audio 2>/dev/null | grep -m1 mVolumeController"
echo "Expected above: mVolumeController=VolumeController(null,...). The system slider is off until the next restart."
