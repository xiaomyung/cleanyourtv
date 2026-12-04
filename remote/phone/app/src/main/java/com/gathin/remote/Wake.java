package com.gathin.remote;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Brings the link back without the remote being opened: at boot, after the app was updated, and when a Wi-Fi
 * network comes up (LinkService.armWifi asks the system for that while no Wi-Fi is up; the request outlives the
 * app's process and fires once). The service itself decides whether this is the Shield's Wi-Fi. Asking again here
 * would fire at once for the Wi-Fi now up, over and over: the service does it when that Wi-Fi goes.
 */
public class Wake extends BroadcastReceiver {
    static final String WIFI = "com.gathin.remote.WIFI";

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || WIFI.equals(action)) {
            LinkService.start(context);
        }
    }
}
