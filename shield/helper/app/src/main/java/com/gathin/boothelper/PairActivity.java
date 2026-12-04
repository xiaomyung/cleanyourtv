package com.gathin.boothelper;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Shows the pairing code for the phone remote, for one minute. Opening this screen on the TV is the only way to
 * let a new phone in, so it takes someone in the room.
 */
public class PairActivity extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    /** What this screen opened, so that closing it never closes a newer one's window. */
    private String code;
    private Runnable whenPaired;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        startForegroundService(new Intent(this, RemoteService.class));
        code = RemoteService.openPairing();
        // A moment for the service to be there on a first start, then wake the screen from its screensaver.
        main.postDelayed(RemoteService::wake, 400);
        float dp = getResources().getDisplayMetrics().density;

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (36 * dp);
        panel.setPadding(pad * 2, pad, pad * 2, pad);
        // The launcher's glass: a faint white sheet with a thin light rim.
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2BFFFFFF, 0x12FFFFFF});
        glass.setCornerRadius(28 * dp);
        glass.setStroke(Math.max(1, (int) dp), 0x38FFFFFF);
        panel.setBackground(glass);

        panel.addView(text("Pair phone remote", 20, 0xCCFFFFFF, false));
        TextView digits = text(code.substring(0, 3) + " " + code.substring(3), 64, Color.WHITE, true);
        digits.setLetterSpacing(0.08f);
        digits.setPadding(0, (int) (10 * dp), 0, (int) (10 * dp));
        panel.addView(digits);
        panel.addView(text("Enter this code in the remote app. Closes in one minute.", 15, 0x99FFFFFF, false));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xB3000000);
        root.addView(panel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        setContentView(root);

        whenPaired = () -> main.post(this::finish);
        RemoteService.onPaired = whenPaired;
        main.postDelayed(this::finish, 60000);
    }

    private TextView text(String s, int sp, int colour, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(colour);
        v.setGravity(Gravity.CENTER);
        if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return v;
    }

    @Override
    protected void onDestroy() {
        // Android may run this only after a newer pairing screen has opened its own window (Back, then the row
        // again): that one is left alone.
        RemoteService.closePairing(code, whenPaired);
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
