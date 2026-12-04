package com.gathin.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.SystemClock;
import android.view.MotionEvent;

/**
 * The volume capsule, lying down: glass that fills with white up to the Shield's real level, which the Shield
 * reports whenever it changes (from here, from the remote in the hand, from anywhere). Dragging along it moves the
 * level from where it was, a step per stretch of the way; a touch alone changes nothing.
 */
final class Volume extends Glass {
    interface Set {
        void level(int level);
    }

    /** After the finger lifts (or a volume key), the Shield's reports are still the steps of its walk: wait this long. */
    private static final long SETTLE = 1000;
    private final Set set;
    private final Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int level, max = 15;
    private boolean muted;
    private float shown;
    private boolean touching, dragging;
    private float startX;
    private int startLevel;
    /** Until then the level set here wins over the Shield's reports; the latest report is applied after it. */
    private long settleUntil;
    private int[] pending;
    private final Runnable settle = () -> {
        int[] p = pending;
        pending = null;
        if (p != null) show(p[0], p[1], p[2] == 1);
    };

    Volume(Context context, Set set) {
        super(context);
        this.set = set;
        white.setColor(0xF2FFFFFF);
    }

    /** The Shield's level. Held back while the finger is on the capsule and for a moment after, then shown. */
    void report(int level, int max, boolean muted) {
        if (touching || SystemClock.uptimeMillis() < settleUntil) {
            pending = new int[]{level, max, muted ? 1 : 0};
            this.max = Math.max(1, max);
            return;
        }
        show(level, max, muted);
    }

    /** As it was before the screen was rebuilt (a fold or unfold): no waiting. */
    void restore(int level, int max, boolean muted) {
        show(level, max, muted);
    }

    private void show(int level, int max, boolean muted) {
        this.level = level;
        this.max = Math.max(1, max);
        this.muted = muted;
        invalidate();
    }

    /** One step up or down from the phone's volume keys: the level to ask the Shield for. */
    int nudge(int by) {
        level = Math.max(0, Math.min(max, level + by));
        hold();
        invalidate();
        return level;
    }

    int level() {
        return level;
    }

    int max() {
        return max;
    }

    boolean muted() {
        return muted;
    }

    private void hold() {
        settleUntil = SystemClock.uptimeMillis() + SETTLE;
        main.removeCallbacks(settle);
        main.postDelayed(settle, SETTLE);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                dragging = false;
                startX = e.getX();
                startLevel = level;
                main.removeCallbacks(settle);
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!touching) break;
                float dx = e.getX() - startX;
                // A little travel first, so a tap with a rolling finger changes nothing.
                if (!dragging && Math.abs(dx) < 8 * dp) break;
                dragging = true;
                int want = Math.max(0, Math.min(max, startLevel + Math.round(dx / Math.max(1, getWidth() - getHeight()) * max)));
                if (want != level) {
                    level = want;
                    // The Shield walks there with its volume keys, which unmute it; its report confirms after.
                    muted = false;
                    set.level(want);
                    tick();
                    invalidate();
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (touching) {
                    touching = false;
                    hold();
                }
                break;
            default:
                break;
        }
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        float target = muted ? 0f : level / (float) max;
        shown += (target - shown) * 0.3f;
        if (Math.abs(target - shown) > 0.002f) postInvalidateOnAnimation();
        else shown = target;
        // The fill is the capsule's own shape, slid left by the missing part and cut to the capsule.
        float r = box.height() / 2;
        c.save();
        path.rewind();
        path.addRoundRect(box, r, r, Path.Direction.CW);
        c.clipPath(path);
        float edge = box.left + box.width() * shown;
        c.drawRoundRect(edge - box.width(), box.top, edge, box.bottom, r, r, white);
        c.restore();
    }
}
