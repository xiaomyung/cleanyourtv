package com.gathin.btconnect;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A dropdown under the launcher's Bluetooth button: every paired device with its state, OK connects it or, when
 * it is connected, disconnects it, and holding OK on one that is not connected forgets it. The last row searches
 * for new devices and lists them underneath; OK on one pairs it.
 */
public class MainActivity extends Activity {
    private static final int PANEL_WIDTH_DP = 340, PANEL_TOP_DP = 110, PANEL_END_DP = 160, MAX_FOUND = 6;
    private static final String HID_STATE_CHANGED = "android.bluetooth.input.profile.action.CONNECTION_STATE_CHANGED";
    private static final String TV_PAIRING_SCREEN = "com.google.android.intent.action.CONNECT_INPUT";

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private LinearLayout panel;
    private Typeface font;
    private boolean closing;
    private boolean registered;
    private BluetoothAdapter adapter;
    private final List<BluetoothProfile> profiles = new ArrayList<>();
    private final Map<Integer, BluetoothProfile> proxies = new HashMap<>();
    /** What a row says while a request is on its way ("Connecting…"), or after one failed, by address. */
    private final Map<String, String> notes = new HashMap<>();
    /** Unpaired devices the search has found so far, in the order they answered. */
    private final Map<String, BluetoothDevice> found = new LinkedHashMap<>();
    private boolean searching;
    /** The row to focus after the next rebuild: an address, or SEARCH. */
    private String focusKey;
    private static final String SEARCH = "search";

    private final BroadcastReceiver changed = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (BluetoothDevice.ACTION_FOUND.equals(action)) {
                if (device != null && device.getBondState() == BluetoothDevice.BOND_NONE && named(device) != null
                        && found.size() < MAX_FOUND) found.put(device.getAddress(), device);
            } else if (BluetoothAdapter.ACTION_DISCOVERY_FINISHED.equals(action)) {
                searching = false;
            } else if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action) && device != null) {
                int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE);
                if (state == BluetoothDevice.BOND_BONDED) {
                    found.remove(device.getAddress());
                    notes.remove(device.getAddress());
                    Link.set(profiles, device, true);   // most devices connect by themselves after pairing; ask anyway
                } else if (state == BluetoothDevice.BOND_NONE) {
                    if (found.containsKey(device.getAddress())) notes.put(device.getAddress(), "Failed");
                    else notes.remove(device.getAddress());
                }
            } else if (device != null) {
                notes.remove(device.getAddress());
            }
            refresh();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float dp = getResources().getDisplayMetrics().density;
        font = getResources().getFont(R.font.outfit_medium);
        // The whole screen is the window, see-through; Home shows behind and a click beside the menu closes it.
        FrameLayout scrim = new FrameLayout(this);
        scrim.setOnClickListener(v -> close());
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.glass_panel);
        int pad = Math.round(6 * dp);
        panel.setPadding(pad, pad, pad, pad);
        panel.setClickable(true);
        panel.setClipToOutline(true);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        panel.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // Hangs under the launcher's top bar, its right edge under the Bluetooth button: 10dp below the pills,
        // as the launcher's own dropdowns hang. The launcher sends no source bounds, so the place is fixed.
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(PANEL_WIDTH_DP * dp),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.topMargin = Math.round(PANEL_TOP_DP * dp);
        lp.setMarginEnd(Math.round(PANEL_END_DP * dp));
        lp.bottomMargin = Math.round(40 * dp);
        scrim.addView(panel, lp);
        setContentView(scrim);
        adapter = getSystemService(BluetoothManager.class).getAdapter();
        note("Looking for devices…");
        // Drop in: fade and unfold from the corner under the button, as the launcher's Inputs menu does.
        panel.setAlpha(0f);
        panel.setScaleX(0.86f);
        panel.setScaleY(0.6f);
        panel.setTranslationY(-10 * dp);
        panel.post(() -> {
            panel.setPivotX(panel.getWidth() - 21 * dp);
            panel.setPivotY(0f);
            panel.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f).setDuration(240)
                    .setInterpolator(new OvershootInterpolator(0.9f)).start();
        });
    }

    /** Fold back up into the button, then leave without a window animation. */
    private void close() {
        if (closing) return;
        closing = true;
        float dp = getResources().getDisplayMetrics().density;
        panel.animate().cancel();
        panel.animate().alpha(0f).scaleX(0.9f).scaleY(0.7f).translationY(-8 * dp).setDuration(140)
                .setInterpolator(new AccelerateInterpolator()).withEndAction(() -> {
                    finish();
                    overridePendingTransition(0, 0);
                }).start();
    }

    @Override
    public void onBackPressed() {
        close();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 1);
            return;
        }
        start();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) start();
        else note("Needs the Nearby devices permission");
    }

    private void start() {
        if (adapter == null || !adapter.isEnabled()) {
            note("Bluetooth is off");
            return;
        }
        IntentFilter filter = new IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
        filter.addAction(HID_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        filter.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        filter.addAction(BluetoothDevice.ACTION_FOUND);
        filter.addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED);
        registerReceiver(changed, filter);
        registered = true;
        for (int profile : new int[]{BluetoothProfile.A2DP, Link.HID_HOST}) {
            if (proxies.containsKey(profile)) continue;
            adapter.getProfileProxy(this, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int id, BluetoothProfile proxy) {
                    proxies.put(id, proxy);
                    profiles.add(proxy);
                }
                @Override public void onServiceDisconnected(int id) {
                    profiles.remove(proxies.remove(id));
                }
            }, profile);
        }
        refresh();
    }

    @SuppressLint("MissingPermission")
    @Override
    protected void onPause() {
        if (registered) unregisterReceiver(changed);
        registered = false;
        if (searching) adapter.cancelDiscovery();
        searching = false;
        main.removeCallbacksAndMessages(null);
        notes.clear();   // The expiries just dropped would have cleared these; onResume shows the real state.
        super.onPause();
    }

    /** A menu does not wait in the background: Home or another app over it ends it, so the next open drops in again. */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isFinishing()) finish();
    }

    @Override
    protected void onDestroy() {
        for (Map.Entry<Integer, BluetoothProfile> proxy : proxies.entrySet()) {
            adapter.closeProfileProxy(proxy.getKey(), proxy.getValue());
        }
        super.onDestroy();
    }

    /** One dim, unfocusable line in place of the rows. */
    private void note(String text) {
        list.removeAllViews();
        list.addView(new Row(this, font, 0, text, false, null, null, null));
    }

    @SuppressLint("MissingPermission")
    private static String named(BluetoothDevice device) {
        String name = device.getName();
        return name == null || name.trim().isEmpty() ? null : name;
    }

    /** Only runs after onResume has checked Nearby devices on Android 12+. */
    @SuppressLint("MissingPermission")
    private void refresh() {
        if (closing) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.isFocused() && row.getTag() != null) focusKey = (String) row.getTag();
        }
        list.removeAllViews();
        List<BluetoothDevice> paired = new ArrayList<>(adapter.getBondedDevices());
        paired.sort((a, b) -> {
            int byState = Boolean.compare(Link.isConnected(b), Link.isConnected(a));
            String an = named(a), bn = named(b);
            return byState != 0 ? byState : (an == null ? a.getAddress() : an).compareToIgnoreCase(bn == null ? b.getAddress() : bn);
        });
        for (BluetoothDevice device : paired) {
            String address = device.getAddress(), name = named(device);
            boolean connected = Link.isConnected(device);
            String note = notes.get(address);
            add(address, new Row(this, font, R.drawable.ic_bt, name == null ? address : name, connected && note == null,
                    note != null ? note : connected ? "Connected" : null,
                    () -> toggle(device, connected), connected ? null : () -> forget(device)));
        }
        if (paired.isEmpty()) list.addView(new Row(this, font, 0, "No paired devices", false, null, null, null));
        separator();
        add(SEARCH, new Row(this, font, R.drawable.ic_search, "Search for devices", false,
                searching ? "Searching…" : null, this::search, null));
        for (BluetoothDevice device : found.values()) {
            String note = notes.get(device.getAddress());
            add(device.getAddress(), new Row(this, font, R.drawable.ic_bt, named(device), false,
                    note != null ? note : "Pair", () -> pair(device), null));
        }
        if (!paired.isEmpty()) {
            separator();
            list.addView(new Row(this, font, 0, "Hold OK to forget a device that is not connected", false, null, null, null));
        }
        View target = focusKey == null ? null : list.findViewWithTag(focusKey);
        if (target == null) {
            for (int i = 0; i < list.getChildCount() && target == null; i++) {
                if (list.getChildAt(i).isFocusable()) target = list.getChildAt(i);
            }
        }
        if (target != null) target.requestFocus();
    }

    private void add(String key, Row row) {
        row.setTag(key);
        list.addView(row);
    }

    private void separator() {
        float dp = getResources().getDisplayMetrics().density;
        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp));
        lp.setMargins(Math.round(12 * dp), Math.round(6 * dp), Math.round(12 * dp), Math.round(6 * dp));
        list.addView(line, lp);
    }

    /** Shows a note on a device's row, and takes it back if no state change has cleared it by then. */
    private void working(BluetoothDevice device, String note, String ifNothingHappens, long ms) {
        String address = device.getAddress();
        notes.put(address, note);
        refresh();
        main.postDelayed(() -> {
            if (!note.equals(notes.get(address))) return;
            if (ifNothingHappens == null) notes.remove(address);
            else notes.put(address, ifNothingHappens);
            refresh();
        }, ms);
    }

    private void toggle(BluetoothDevice device, boolean connected) {
        String now = notes.get(device.getAddress());
        if (now != null && now.endsWith("…")) return;
        if (!Link.set(profiles, device, !connected)) {
            working(device, "Refused", null, 4000);
            return;
        }
        // A device that is switched off never answers: stop saying Connecting after a while.
        working(device, connected ? "Disconnecting…" : "Connecting…", connected ? null : "Not reachable", 12000);
        if (!connected) main.postDelayed(() -> {
            if ("Not reachable".equals(notes.get(device.getAddress()))) {
                notes.remove(device.getAddress());
                refresh();
            }
        }, 16000);
    }

    private void forget(BluetoothDevice device) {
        if (Link.forget(device)) working(device, "Forgetting…", null, 6000);
        else working(device, "Refused", null, 4000);
    }

    /**
     * Searches for 12 seconds. Android hands search results only to an app that holds the location permission
     * (Nearby devices from Android 12); without it, the TV's own pairing screen does the search instead.
     */
    @SuppressLint("MissingPermission")
    private void search() {
        String permission = Build.VERSION.SDK_INT >= 31 ? "android.permission.BLUETOOTH_SCAN"
                : Manifest.permission.ACCESS_FINE_LOCATION;
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            Intent screen = new Intent(TV_PAIRING_SCREEN);
            if (getPackageManager().resolveActivity(screen, 0) != null) {
                startActivity(screen);
                finish();
                overridePendingTransition(0, 0);
            } else {
                requestPermissions(new String[]{permission}, 2);
            }
            return;
        }
        if (searching) return;
        found.clear();
        focusKey = SEARCH;
        searching = adapter.startDiscovery();
        refresh();
        main.postDelayed(() -> {
            if (searching) adapter.cancelDiscovery();
        }, 12000);
    }

    @SuppressLint("MissingPermission")
    private void pair(BluetoothDevice device) {
        String now = notes.get(device.getAddress());
        if (now != null && now.endsWith("…")) return;
        if (searching) adapter.cancelDiscovery();   // pairing while the radio is searching often fails
        if (device.createBond()) working(device, "Pairing…", "Failed", 30000);
        else working(device, "Refused", null, 4000);
    }
}
