package com.gathin.boothelper;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The Shield has started, the helper was reinstalled, or the launcher asks (APPLY: the slider fix again; DOCK:
 * Home's app order). The work runs on a thread of this receiver right away: a scheduled job would be the tidier
 * way, but Android puts off the jobs of an app nobody opens (this one has no screen), by hours, and this is wanted
 * in the first seconds after a start.
 *
 * The broadcast is not held while the thread works (no goAsync): a try can wait up to a minute for "Allow
 * debugging?", far past what Android allows a receiver, and it would then kill the whole process, phone remote
 * included. The foreground service started first keeps the process, and so the thread, alive.
 */
public class Boot extends BroadcastReceiver {
    /** One run at a time: a second request while one is trying is already served by it. */
    private static final AtomicBoolean running = new AtomicBoolean();

    @Override
    public void onReceive(Context context, Intent intent) {
        if ("com.gathin.boothelper.FOCUS".equals(intent.getAction())) {
            // The app Home's focus is on, for the remote's backdrop. Nothing is started for it.
            String app = intent.getStringExtra("app");
            if (app != null) RemoteService.focused(app);
            return;
        }
        // The phone remote's listener: started with the Shield, after a reinstall, and whenever the launcher asks.
        context.startForegroundService(new Intent(context, RemoteService.class));
        if ("com.gathin.boothelper.DOCK".equals(intent.getAction())) {
            // Home's app order, for the remote's row of apps. It only sorts what the remote lists anyway.
            String apps = intent.getStringExtra("apps");
            if (apps != null && apps.length() < 8000) {
                SharedPreferences remote = context.getSharedPreferences("remote", Context.MODE_PRIVATE);
                if (!apps.equals(remote.getString("dock", null))) {
                    remote.edit().putString("dock", apps).apply();
                    // Connected phones ask for the row again; apply() has already changed what they will read.
                    RemoteService.appsChanged();
                }
            }
            return;
        }
        if (!running.compareAndSet(false, true)) return;
        Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                // ADB may come up a little after the start signal: a few tries, further and further apart.
                long[] waits = {0, 2000, 4000, 8000, 15000, 30000};
                for (long wait : waits) {
                    if (wait > 0) Thread.sleep(wait);
                    if (!Work.run(app)) break;
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                running.set(false);
            }
        }, "boot-helper").start();
    }
}
