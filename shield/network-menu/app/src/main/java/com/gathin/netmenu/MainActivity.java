package com.gathin.netmenu;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.net.Inet4Address;

/**
 * A dropdown under the launcher's network button, in the launcher's own menu style: the state of Ethernet, Wi-Fi
 * and the VPN, each row opening the screen that changes it, and the TV's network settings last.
 */
public class MainActivity extends Activity {
    /** Where the panel hangs: under the network button of the xiaomiao theme's top bar (Bluetooth and network apps). */
    private static final int PANEL_WIDTH_DP = 320, PANEL_TOP_DP = 110, PANEL_END_DP = 108;
    /** The VPN row opens this app when it is installed, else Android's VPN settings. */
    private static final String VPN_APP = "com.tailscale.ipn";

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout list;
    private LinearLayout panel;
    private Typeface font;
    private boolean closing;
    private ConnectivityManager cm;
    private final ConnectivityManager.NetworkCallback changed = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network network) { later(); }
        @Override public void onLost(Network network) { later(); }
        @Override public void onLinkPropertiesChanged(Network network, LinkProperties properties) { later(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        float dp = getResources().getDisplayMetrics().density;
        font = getResources().getFont(R.font.outfit_medium);
        cm = getSystemService(ConnectivityManager.class);
        // The whole screen is the window, see-through; Home shows behind and a click beside the menu closes it.
        FrameLayout scrim = new FrameLayout(this);
        scrim.setOnClickListener(v -> close());
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.glass_panel);
        int pad = Math.round(6 * dp);
        panel.setPadding(pad, pad, pad, pad);
        panel.setClickable(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        panel.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        // Hangs under the launcher's top bar, its right edge under the network button. The launcher sends no
        // source bounds, so the place is fixed.
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(PANEL_WIDTH_DP * dp),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.topMargin = Math.round(PANEL_TOP_DP * dp);
        lp.setMarginEnd(Math.round(PANEL_END_DP * dp));
        scrim.addView(panel, lp);
        setContentView(scrim);
        refresh();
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
                .setInterpolator(new AccelerateInterpolator()).withEndAction(this::leave).start();
    }

    private void leave() {
        finish();
        overridePendingTransition(0, 0);
    }

    @Override
    public void onBackPressed() {
        close();
    }

    @Override
    protected void onResume() {
        super.onResume();
        cm.registerNetworkCallback(new NetworkRequest.Builder()
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), changed);
        refresh();
    }

    @Override
    protected void onPause() {
        cm.unregisterNetworkCallback(changed);
        main.removeCallbacksAndMessages(null);
        super.onPause();
    }

    /** A menu does not wait in the background: Home or another app over it ends it, so the next open drops in again. */
    @Override
    protected void onStop() {
        super.onStop();
        if (!isFinishing()) finish();
    }

    /** Network callbacks arrive on another thread and in bursts: one rebuild, on the main thread, a moment later. */
    private void later() {
        main.removeCallbacksAndMessages(null);
        main.postDelayed(this::refresh, 150);
    }

    private void refresh() {
        if (closing) return;
        int focus = 0;
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i).isFocused()) focus = i;
        list.removeAllViews();
        String ethernet = null, wifi = null;
        boolean vpn = false;
        for (Network network : cm.getAllNetworks()) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(network);
            if (caps == null) continue;
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) vpn = true;
            else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) ethernet = address(network);
            else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) wifi = address(network);
        }
        // Android TV has no Ethernet screen of its own: its network screen (ACTION_WIFI_SETTINGS) shows Ethernet too.
        list.addView(new Row(this, font, R.drawable.ic_ethernet, "Ethernet", ethernet != null,
                ethernet != null ? ethernet : "Not connected", () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)), null));
        list.addView(new Row(this, font, R.drawable.ic_wifi, "Wi-Fi", wifi != null,
                wifi != null ? wifi : "Not connected", () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)), null));
        Intent vpnApp = getPackageManager().getLeanbackLaunchIntentForPackage(VPN_APP);
        list.addView(new Row(this, font, R.drawable.ic_lock, vpnApp != null ? "Tailscale" : "VPN", vpn, vpn ? "On" : "Off",
                () -> open(vpnApp != null ? vpnApp : new Intent(Settings.ACTION_VPN_SETTINGS)), null));
        float dp = getResources().getDisplayMetrics().density;
        View line = new View(this);
        line.setBackgroundColor(0x1FFFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(dp));
        lp.setMargins(Math.round(12 * dp), Math.round(6 * dp), Math.round(12 * dp), Math.round(6 * dp));
        list.addView(line, lp);
        list.addView(new Row(this, font, R.drawable.ic_settings, "Network settings", false, null,
                () -> open(new Intent(Settings.ACTION_WIFI_SETTINGS)), null));
        View target = list.getChildAt(Math.min(focus, list.getChildCount() - 1));
        if (target == null || !target.isFocusable()) target = list.getChildAt(0);
        target.requestFocus();
    }

    /** The link's IPv4 address, or "Connected" when it has none to show. */
    private String address(Network network) {
        LinkProperties properties = cm.getLinkProperties(network);
        if (properties != null) {
            for (LinkAddress a : properties.getLinkAddresses()) {
                if (a.getAddress() instanceof Inet4Address) return a.getAddress().getHostAddress();
            }
        }
        return "Connected";
    }

    private void open(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException nothingAnswers) {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException noSettings) {
                return;
            }
        }
        leave();
    }
}
