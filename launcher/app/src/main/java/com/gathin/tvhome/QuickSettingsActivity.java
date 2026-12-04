package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The panel the remote's Settings button opens when {@code settings_key_panel} is on (HomeKeyService):
 * a few glass rows under the Settings pill, over Home or whatever app is playing (with phone_remote, the phone
 * remote's gear opens it too, in the corner when over an app: EXTRA_CORNER). Translucent and in a
 * task of its own, so the app behind keeps running and Back returns to it. Pressing Settings again
 * closes the panel.
 */
public final class QuickSettingsActivity extends Activity {
    /**
     * phone_remote: the phone remote's gear opens this panel through its helper's shell
     * ({@code am start -n com.gathin.tvhome/.PhoneRemotePanel --ez corner true}), the exported alias MainActivity
     * switches on only with the key (AndroidManifest.xml). Over another app there is no Settings pill to hang
     * under, so the panel sits in the screen's top corner instead; over Home it stays under the pill. Without the
     * key the extra is ignored, and whoever starts the panel can only make it appear as the Settings key does.
     */
    static final String EXTRA_CORNER = "corner";
    private static final int CORNER_TOP_DP = 32, CORNER_END_DP = 48;

    /** Opened in the corner over another app, not over Home. */
    private boolean overApp;
    /** glass_controls: clear glass rows and panel, dropping in from under the Settings button and folding back. */
    private boolean glass;
    /** Launcher settings as this TV opens it: the full page, or the glass panel (LauncherSettingsActivity.page). */
    private Class<?> settingsPage;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));   // locale
    }


    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Config config = Config.load(this);
        glass = config.glassControls;
        settingsPage = LauncherSettingsActivity.page(glass);
        // Before the layout, whose panel and rows take their look from these (styles.xml, Controls).
        getTheme().applyStyle(glass ? R.style.Controls_Glass : R.style.Controls, true);
        setContentView(R.layout.activity_quick_settings);
        // Home still started under this see-through window means Home is behind it, whatever the sender thought.
        overApp = config.phoneRemote && getIntent().getBooleanExtra(EXTRA_CORNER, false) && !MainActivity.homeVisible;
        View panel = findViewById(R.id.panel);
        android.widget.FrameLayout.LayoutParams position =
                (android.widget.FrameLayout.LayoutParams) panel.getLayoutParams();
        if (glass) {
            // Clear glass casts no shadow box: no elevation, and 5dp lower, level with the dropdowns under the pills.
            panel.setElevation(0f);
            position.topMargin = Math.round(110 * getResources().getDisplayMetrics().density);
            panel.setLayoutParams(position);
        }
        if (overApp) {
            // Over an app's picture clear glass cannot be read: a dark, nearly opaque glass instead.
            panel.setBackgroundResource(R.drawable.glass_panel_over);
            // The TV's safe margins (about 5% of the screen): clear of the edge, as near the corner as is comfortable.
            float dp = getResources().getDisplayMetrics().density;
            position.topMargin = Math.round(CORNER_TOP_DP * dp);
            position.setMarginEnd(Math.round(CORNER_END_DP * dp));
            panel.setLayoutParams(position);
        }
        if (getResources().getBoolean(R.bool.rtl_menu_bar)) {
            position.gravity = android.view.Gravity.TOP | android.view.Gravity.LEFT;
            int inset = position.getMarginEnd();
            position.setMarginEnd(0);
            position.setMargins(inset, position.topMargin, 0, position.bottomMargin);
            panel.setLayoutParams(position);
        }
        findViewById(R.id.scrim).setOnClickListener(v -> close());
        // glass_controls: drop in from the corner under the Settings button and fold back into it (close), as the
        // dropdowns beside it do.
        if (glass) dropIn(panel);
        LinearLayout rows = findViewById(R.id.rows);
        addRow(rows, R.drawable.ic_settings, R.string.tv_settings, 0, SystemSettings.intent(this, Settings.ACTION_SETTINGS));
        addRow(rows, R.drawable.ic_picture, R.string.quick_picture, 0, SystemSettings.displayIntent(this));
        addRow(rows, R.drawable.ic_wifi, R.string.quick_network, 0, SystemSettings.intent(this, Settings.ACTION_WIFI_SETTINGS));
        if (config.sleepIdleRow) addSleepRow(rows);
        addRow(rows, R.drawable.ic_apps, R.string.quick_apps, R.string.quick_apps_hint,
                SystemSettings.intent(this, Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS));
        // Through Home, so it rebuilds with the new choices when Launcher settings closes. Over another app it opens
        // here instead, in this panel's own task, so Back returns to that app rather than to Home; Home picks the
        // choices up when it next comes back (its settings change count).
        addRow(rows, R.drawable.ic_home_settings, R.string.launcher_settings, 0, overApp
                ? new Intent(this, settingsPage).putExtra(LauncherSettingsActivity.EXTRA_OVER_APP, true)
                : new Intent(this, MainActivity.class).setAction(MainActivity.ACTION_LAUNCHER_SETTINGS));
        rows.getChildAt(0).requestFocus();
    }

    /** Settings pressed again while the panel is up. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        close();
    }

    @Override
    public void onBackPressed() {
        if (glass) close();
        else super.onBackPressed();
    }

    private void dropIn(View drop) {
        overridePendingTransition(0, 0);
        float dp = getResources().getDisplayMetrics().density;
        drop.setAlpha(0f);
        drop.setScaleX(0.86f);
        drop.setScaleY(0.6f);
        drop.setTranslationY(-10 * dp);
        drop.post(() -> {
            drop.setPivotX(drop.getWidth() - 21 * dp);
            drop.setPivotY(0f);
            drop.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
        });
    }

    private boolean closing;

    /** Leave; with glass_controls, fold back up into the button first. */
    private void close() {
        if (!glass) {
            finish();
            return;
        }
        if (closing) return;
        closing = true;
        View drop = findViewById(R.id.panel);
        drop.animate().cancel();
        drop.animate().alpha(0f).scaleX(0.9f).scaleY(0.7f)
                .translationY(-8 * getResources().getDisplayMetrics().density).setDuration(140)
                .setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(this::finish).start();
    }

    /** Anything else taking the screen (Home, an app, a screensaver) closes the panel. */
    @Override
    @SuppressWarnings("deprecation")
    protected void onPause() {
        super.onPause();
        finish();
        overridePendingTransition(0, 0);
    }

    /**
     * sleep_idle_row: the TV's own "Put device to sleep" (Settings.Secure "sleep_timeout", hidden in
     * the SDK): milliseconds without a key press before the device sleeps, 0 or less for never. Android's power
     * manager holds off while a player keeps the screen on, so it never fires during playback. TV Settings writes -1
     * for Never.
     */
    private static final String SLEEP_TIMEOUT = "sleep_timeout";
    private static final int SLEEP_NEVER = -1;
    /** The timed choices OK walks, shortest first; after the last comes Never, and after Never the first again. */
    private static final int[] SLEEP_STEPS_MS = {15 * 60_000, 30 * 60_000, 60 * 60_000, 120 * 60_000};

    private TextView sleepValue;
    private ContentObserver sleepObserver;

    /**
     * The row mirrors the setting: OK steps to the next choice and writes it, and the panel stays open. Without
     * WRITE_SECURE_SETTINGS (build-and-install grants it with RESTORE_KEY_SERVICES=1) the value is only shown and OK
     * opens the TV's own screen for it, where one answers.
     */
    private void addSleepRow(LinearLayout rows) {
        int current;
        try {
            current = Settings.Secure.getInt(getContentResolver(), SLEEP_TIMEOUT, SLEEP_NEVER);
        } catch (SecurityException e) {
            return;   // a firmware that hides the key from apps: no row rather than a wrong value
        }
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(R.drawable.ic_sleep);
        ((TextView) row.findViewById(R.id.title)).setText(R.string.sleep_idle);
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        sleepValue = row.findViewById(R.id.status);
        // As wide as the widest choice, so the panel keeps its width while OK walks them.
        float widest = sleepValue.getPaint().measureText(sleepLabel(current));
        widest = Math.max(widest, sleepValue.getPaint().measureText(sleepLabel(SLEEP_NEVER)));
        for (int step : SLEEP_STEPS_MS) widest = Math.max(widest, sleepValue.getPaint().measureText(sleepLabel(step)));
        sleepValue.setMinWidth((int) Math.ceil(widest));
        sleepValue.setGravity(android.view.Gravity.END);
        sleepValue.setText(sleepLabel(current));
        row.setOnClickListener(v -> {
            if (!writeSleep(nextSleep(readSleep()))) openSleepSettings();
        });
        rows.addView(row);
        // A change from TV Settings or adb while the panel is up shows too.
        sleepObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
            @Override
            public void onChange(boolean selfChange) {
                showSleep();
            }
        };
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (sleepObserver == null) return;
        getContentResolver().registerContentObserver(Settings.Secure.getUriFor(SLEEP_TIMEOUT), false, sleepObserver);
        showSleep();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (sleepObserver != null) getContentResolver().unregisterContentObserver(sleepObserver);
    }

    private int readSleep() {
        try {
            return Settings.Secure.getInt(getContentResolver(), SLEEP_TIMEOUT, SLEEP_NEVER);
        } catch (SecurityException e) {
            return SLEEP_NEVER;
        }
    }

    /** The next larger choice; a value between two choices moves to the larger one, one above them all to Never. */
    static int nextSleep(int current) {
        if (current <= 0) return SLEEP_STEPS_MS[0];
        for (int step : SLEEP_STEPS_MS) {
            if (step > current) return step;
        }
        return SLEEP_NEVER;
    }

    /** Written and shown, or false when the launcher may not write it. */
    private boolean writeSleep(int ms) {
        if (checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        try {
            if (!Settings.Secure.putInt(getContentResolver(), SLEEP_TIMEOUT, ms)) return false;
        } catch (SecurityException e) {
            return false;
        }
        showSleep();
        return true;
    }

    /** Read-only: the TV's screen that holds "Put device to sleep" (Screen saver on Android TV), else nothing. */
    private void openSleepSettings() {
        for (String action : new String[] {Settings.ACTION_DREAM_SETTINGS, Settings.ACTION_DISPLAY_SETTINGS}) {
            Intent target = new Intent(action);
            if (getPackageManager().resolveActivity(target, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY) == null) {
                continue;
            }
            try {
                startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
                return;
            } catch (ActivityNotFoundException | SecurityException e) {
                // the next one
            }
        }
    }

    /** The label for the current value; changed, the old one fades out and the new one in. */
    private void showSleep() {
        if (sleepValue == null) return;
        String text = sleepLabel(readSleep());
        if (text.equals(sleepShown)) return;
        boolean first = sleepShown == null;
        sleepShown = text;
        sleepValue.animate().cancel();
        if (first) {
            sleepValue.setText(text);
            sleepValue.setAlpha(1f);
            return;
        }
        sleepValue.animate().alpha(0f).setDuration(120).withEndAction(() -> {
            sleepValue.setText(text);
            sleepValue.animate().alpha(1f).setDuration(200).start();
        }).start();
    }

    private String sleepShown;

    /** "15 min", "1 hour", "2 hours", "Never"; any other value as it is, in whole hours or else in minutes. */
    private String sleepLabel(int ms) {
        if (ms <= 0) return getString(R.string.sleep_idle_never);
        int minutes = Math.max(1, Math.round(ms / 60_000f));
        if (minutes % 60 != 0) return getString(R.string.sleep_idle_minutes, minutes);
        int hours = minutes / 60;
        return getResources().getQuantityString(R.plurals.sleep_idle_hours, hours, hours);
    }

    private void addRow(LinearLayout rows, int icon, int title, int status, Intent target) {
        View row = getLayoutInflater().inflate(R.layout.item_input, rows, false);
        ((ImageView) row.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.title)).setText(title);
        row.findViewById(R.id.dot).setVisibility(View.GONE);
        TextView hint = row.findViewById(R.id.status);
        if (status != 0) hint.setText(status);
        else hint.setVisibility(View.GONE);
        // Launcher settings over an app stays in this task (above that app); everything else in its own.
        boolean ownTask = target.getComponent() == null
                || !settingsPage.getName().equals(target.getComponent().getClassName());
        row.setOnClickListener(v -> {
            try {
                startActivity(ownTask ? target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) : target);
            } catch (ActivityNotFoundException | SecurityException e) {
                Toast.makeText(this, R.string.not_available, Toast.LENGTH_SHORT).show();
            }
            finish();
        });
        rows.addView(row);
    }
}
