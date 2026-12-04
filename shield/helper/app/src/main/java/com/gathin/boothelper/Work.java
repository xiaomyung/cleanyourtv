package com.gathin.boothelper;

import android.content.Context;
import android.os.Build;
import android.provider.Settings;
import android.util.Log;

/**
 * Takes the Shield's own volume slider out of the way after every start, so that the launcher's glass capsule is
 * the only one. The command is the one shield/hide-stock-volume.sh runs from a computer; here it is run from the
 * Shield itself, through its own ADB port, because only the ADB shell holds the right to make that call.
 *
 * Needs Network debugging left on, and this helper's key allowed once on the TV ("Always allow"). With either
 * missing it tries a few times and gives up; the launcher then shows its larger capsule over the slider, as
 * before, and asks again each time the volume is changed.
 */
final class Work {
    private static final String TAG = "BootHelper";
    /** The launcher reads this (VolumeHud): the boot count at which the slider was taken away. */
    private static final String HIDDEN_AT_BOOT = "cleanyourtv_stock_volume_hidden";

    private Work() {
    }

    /** @return whether to try once more a little later. */
    static boolean run(Context context) {
        int boot = Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, 0);
        if (Settings.Global.getInt(context.getContentResolver(), HIDDEN_AT_BOOT, -1) == boot) return false;   // done already
        String checked = context.getString(R.string.checked_build);
        if (!checked.equals(Build.FINGERPRINT)) {
            Log.w(TAG, "another firmware than the call number was read from (" + Build.FINGERPRINT + "): nothing done");
            return false;
        }
        // The shell checks the firmware once more itself, then makes the call and leaves the note for the launcher.
        String command = "[ \"$(getprop ro.build.fingerprint)\" = '" + checked + "' ]"
                + " && service call audio " + context.getResources().getInteger(R.integer.set_volume_controller_call) + " null >/dev/null"
                + " && settings put global " + HIDDEN_AT_BOOT + " $(settings get global boot_count) && echo done";
        try {
            // Until the TV knows this helper's key it shows "Allow debugging?" and this waits for the answer.
            String said = Adb.shell(context, command, 60000);
            Log.i(TAG, "shell said: " + said.trim());
            return !said.contains("done");
        } catch (Exception failed) {
            Log.w(TAG, "no shell (" + failed + "): Network debugging off, or this helper's key not allowed", failed);
            return true;
        }
    }
}
