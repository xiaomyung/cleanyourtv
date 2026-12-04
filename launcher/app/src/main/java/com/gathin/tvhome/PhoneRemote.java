package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.PackageManager;

/**
 * phone_remote: the phone-remote helper app (shield/helper, a separate install). Home tells it the
 * apps in Home's order (AppAdapter.tellRemote), Launcher settings' glass panel offers its pairing screen, and the
 * volume capsule (VolumeHud) asks it to take the Shield's slider away. With the key off, or without the app, nothing
 * is sent and nothing is shown.
 */
final class PhoneRemote {
    /** Also in the manifest's {@code <queries>}, so Android 11+ lets the launcher see it. */
    static final String PACKAGE = "com.gathin.boothelper";

    private PhoneRemote() {
    }

    static boolean installed(Context context) {
        try {
            context.getPackageManager().getPackageInfo(PACKAGE, 0);
            return true;
        } catch (PackageManager.NameNotFoundException absent) {
            return false;
        }
    }
}
