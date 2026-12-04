package com.gathin.netmenu;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * One menu row in the launcher's dropdown style: an icon, a name, then a green dot and a short state on the
 * right; OK runs it. Focused, the row takes the glass highlight (drawable/row_background.xml).
 *
 * The same class as addons/bluetooth-connect's Row: each app is its own Gradle project, so it is copied, not shared.
 */
final class Row extends LinearLayout {
    Row(Context context, Typeface font, int icon, String name, boolean dot, String state, Runnable onClick,
        Runnable onHold) {
        super(context);
        float dp = context.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding(Math.round(12 * dp), 0, Math.round(12 * dp), 0);
        setMinimumHeight(Math.round((onClick != null ? 42 : 30) * dp));
        setBackgroundResource(R.drawable.row_background);
        setFocusable(onClick != null);
        setClickable(onClick != null);
        if (onClick != null) setOnClickListener(v -> onClick.run());
        if (onHold != null) setOnLongClickListener(v -> {
            onHold.run();
            return true;
        });

        if (icon != 0) {
            ImageView image = new ImageView(context);
            image.setImageResource(icon);
            image.setDuplicateParentStateEnabled(true);
            int size = Math.round(20 * dp);
            addView(image, new LayoutParams(size, size));
        }
        TextView label = new TextView(context);
        label.setText(name);
        label.setTextSize(onClick != null ? 15 : 11);
        label.setTypeface(font);
        label.setSingleLine(onClick != null);
        if (onClick != null) label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        label.setTextColor(context.getColorStateList(onClick != null ? R.color.pill_text : R.color.pill_text_mid));
        label.setDuplicateParentStateEnabled(true);
        LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        lp.setMarginStart(icon != 0 ? Math.round(10 * dp) : 0);
        lp.setMarginEnd(Math.round(12 * dp));
        addView(label, lp);

        if (dot) {
            View mark = new View(context);
            GradientDrawable oval = new GradientDrawable();
            oval.setShape(GradientDrawable.OVAL);
            oval.setColor(0xFF34C759);
            mark.setBackground(oval);
            LayoutParams dl = new LayoutParams(Math.round(7 * dp), Math.round(7 * dp));
            dl.setMarginEnd(Math.round(8 * dp));
            addView(mark, dl);
        }
        if (state != null && !state.isEmpty()) {
            TextView value = new TextView(context);
            value.setText(state);
            value.setTextSize(11);
            value.setTypeface(font);
            value.setLetterSpacing(0.04f);
            value.setTextColor(context.getColorStateList(R.color.pill_text_mid));
            value.setDuplicateParentStateEnabled(true);
            addView(value, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }
    }
}
