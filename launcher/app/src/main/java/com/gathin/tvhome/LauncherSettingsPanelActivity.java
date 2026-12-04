package com.gathin.tvhome;

/**
 * Launcher settings as one glass panel floating over Home (glass_controls): the same screen as
 * LauncherSettingsActivity in a see-through window (Theme.TvHome.Panel in the manifest, which a running activity
 * cannot switch to), laid out as activity_launcher_settings_panel.
 */
public final class LauncherSettingsPanelActivity extends LauncherSettingsActivity {
    @Override
    int layout() {
        return R.layout.activity_launcher_settings_panel;
    }
}
