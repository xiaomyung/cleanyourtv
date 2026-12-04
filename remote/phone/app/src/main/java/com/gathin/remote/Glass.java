package com.gathin.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * The launcher's glass, for the phone: a faint white sheet, lighter at the top, with a thin light rim. Pressed, it
 * brightens and sinks a little. One class draws every control so that all of them are the same glass:
 * round buttons with a drawn sign, the swipe pad and the volume capsule.
 */
class Glass extends View {
    interface Keys {
        void down();

        void again(int count);

        void up();
    }

    static final int BACK = 1, HOME = 2, MENU = 3, PLAY = 4, REWIND = 5, FORWARD = 6, POWER = 7, KEYBOARD = 8, MUTE = 9, SETTINGS = 10, RECENTS = 11,
            RESUME = 12, PAUSE = 13, NOTE = 14, BACK10 = 15, FORWARD10 = 16;

    final float dp;
    final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF box = new RectF();
    final Path path = new Path();
    final Handler main = new Handler(Looper.getMainLooper());
    float corner = -1;   // -1: fully round
    /** Drawn this far inside its bounds (px), which all take touches: a smaller button with a full-size target. */
    float inset;
    float pressed;       // 0..1, eased
    private boolean held;
    private int sign;
    private Keys keys;
    private Runnable tap;
    private int repeats;
    private Drawable gear;
    private final Runnable repeat = new Runnable() {
        @Override
        public void run() {
            if (!held || keys == null) return;
            keys.again(++repeats);
            main.postDelayed(this, 90);
        }
    };

    Glass(Context context) {
        super(context);
        dp = getResources().getDisplayMetrics().density;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(dp);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(2.2f * dp);
        ink.setStrokeCap(Paint.Cap.ROUND);
        ink.setStrokeJoin(Paint.Join.ROUND);
        ink.setColor(0xF2FFFFFF);
    }

    Glass sign(int sign, Keys keys) {
        this.sign = sign;
        this.keys = keys;
        return this;
    }

    /** Another sign on the same button (Now Playing's play and pause). */
    void showSign(int sign) {
        if (this.sign == sign) return;
        this.sign = sign;
        invalidate();
    }

    void tick() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING);
    }

    void press(boolean on) {
        held = on;
        animate().scaleX(on ? 0.94f : 1f).scaleY(on ? 0.94f : 1f).setDuration(on ? 60 : 180).start();
        pressed = on ? 1f : 0f;
        invalidate();
    }

    /** A button that acts once, on lifting the finger over it: power, settings, the keyboard. */
    Glass tap(int sign, Runnable tap) {
        this.sign = sign;
        this.tap = tap;
        return this;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (keys == null && tap == null) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                press(true);
                tick();
                if (keys != null) {
                    repeats = 0;
                    keys.down();
                    main.postDelayed(repeat, 420);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                // A tap button lets go when the finger slides off it, and takes it back when it returns.
                if (tap != null && inside(e) != held) press(!held);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                // Only a lift over the button counts: sliding off, a cancelled touch (the screen rebuilt on a fold,
                // a system gesture) or a released key never fires it. A key goes up once for its one down.
                boolean was = held;
                press(false);
                main.removeCallbacks(repeat);
                if (keys != null && was) keys.up();
                if (tap != null && was && e.getActionMasked() == MotionEvent.ACTION_UP && inside(e)) tap.run();
                return true;
            }
            default:
                return true;
        }
    }

    private boolean inside(MotionEvent e) {
        return e.getX() >= 0 && e.getX() < getWidth() && e.getY() >= 0 && e.getY() < getHeight();
    }

    void sheet(Canvas c, RectF r, float radius, float bright) {
        int top = (int) (0x2B + 0x30 * bright), bottom = (int) (0x12 + 0x24 * bright);
        fill.setShader(new LinearGradient(0, r.top, 0, r.bottom, top << 24 | 0xFFFFFF, bottom << 24 | 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, radius, radius, fill);
        rim.setColor(((int) (0x38 + 0x60 * bright)) << 24 | 0xFFFFFF);
        c.drawRoundRect(r, radius, radius, rim);
    }

    @Override
    protected void onDraw(Canvas c) {
        float half = dp / 2 + inset;
        box.set(half, half, getWidth() - half, getHeight() - half);
        sheet(c, box, corner < 0 ? box.height() / 2 : corner, pressed);
        if (sign != 0) sign(c, sign, getWidth() / 2f, getHeight() / 2f, Math.min(getWidth(), getHeight()) * 0.17f - inset * 0.34f);
    }

    /** The signs are drawn, not pictures: thin round-ended lines, the same weight everywhere. */
    void sign(Canvas c, int which, float x, float y, float s) {
        path.rewind();
        ink.setStyle(Paint.Style.STROKE);
        switch (which) {
            case BACK:
                path.moveTo(x + s * 0.5f, y - s);
                path.lineTo(x - s * 0.5f, y);
                path.lineTo(x + s * 0.5f, y + s);
                break;
            case HOME:
                path.moveTo(x - s, y - s * 0.1f);
                path.lineTo(x, y - s);
                path.lineTo(x + s, y - s * 0.1f);
                path.moveTo(x - s * 0.7f, y - s * 0.1f);
                path.lineTo(x - s * 0.7f, y + s);
                path.lineTo(x + s * 0.7f, y + s);
                path.lineTo(x + s * 0.7f, y - s * 0.1f);
                break;
            case MENU:
                for (int i = -1; i <= 1; i++) {
                    path.moveTo(x - s, y + i * s * 0.7f);
                    path.lineTo(x + s, y + i * s * 0.7f);
                }
                break;
            case PLAY:
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                path.moveTo(x - s * 1.1f, y - s * 0.8f);
                path.lineTo(x - s * 0.1f, y);
                path.lineTo(x - s * 1.1f, y + s * 0.8f);
                path.close();
                path.addRect(x + s * 0.35f, y - s * 0.8f, x + s * 0.5f, y + s * 0.8f, Path.Direction.CW);
                path.addRect(x + s * 0.95f, y - s * 0.8f, x + s * 1.1f, y + s * 0.8f, Path.Direction.CW);
                break;
            case RESUME:
                // Play alone, a little right of the middle so that it looks centred.
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                path.moveTo(x - s * 0.55f, y - s * 0.9f);
                path.lineTo(x + s * 0.95f, y);
                path.lineTo(x - s * 0.55f, y + s * 0.9f);
                path.close();
                break;
            case PAUSE:
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                path.addRect(x - s * 0.6f, y - s * 0.85f, x - s * 0.25f, y + s * 0.85f, Path.Direction.CW);
                path.addRect(x + s * 0.25f, y - s * 0.85f, x + s * 0.6f, y + s * 0.85f, Path.Direction.CW);
                break;
            case NOTE: {
                // A quaver, for a cover not (yet) there: stem and flag drawn, the head filled.
                path.moveTo(x + s * 0.2f, y + s * 0.75f);
                path.lineTo(x + s * 0.2f, y - s * 1.05f);
                path.quadTo(x + s * 0.35f, y - s * 0.45f, x + s * 1.0f, y - s * 0.3f);
                c.drawPath(path, ink);
                path.rewind();
                path.addOval(x - s * 0.62f, y + s * 0.4f, x + s * 0.22f, y + s * 1.05f, Path.Direction.CW);
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                c.drawPath(path, ink);
                ink.setStyle(Paint.Style.STROKE);
                return;
            }
            case BACK10:
            case FORWARD10: {
                // 10 s back or forward: a ring open beside the top, its arrow turning that way, and "10" inside,
                // drawn a little finer. The same marks as the lock screen's icons (drawable/ic_back10).
                float d = which == FORWARD10 ? 1 : -1, r = s * 1.35f, a = s * 0.42f;
                path.addArc(x - r, y - r, x + r, y + r, -90, d < 0 ? 300 : -300);
                path.moveTo(x - d * a, y - r - a);
                path.lineTo(x, y - r);
                path.lineTo(x - d * a, y - r + a);
                c.drawPath(path, ink);
                path.rewind();
                float h = r * 0.4f;
                path.moveTo(x - r * 0.52f, y - h + r * 0.15f);
                path.lineTo(x - r * 0.33f, y - h);
                path.lineTo(x - r * 0.33f, y + h);
                path.addOval(x + r * 0.02f, y - h, x + r * 0.46f, y + h, Path.Direction.CW);
                float width = ink.getStrokeWidth();
                ink.setStrokeWidth(width * 0.72f);
                c.drawPath(path, ink);
                ink.setStrokeWidth(width);
                return;
            }
            case REWIND:
            case FORWARD: {
                float d = which == FORWARD ? 1 : -1;
                ink.setStyle(Paint.Style.FILL_AND_STROKE);
                for (int i = 0; i < 2; i++) {
                    float ox = x + d * (i * s - s * 0.9f);
                    path.moveTo(ox, y - s * 0.7f);
                    path.lineTo(ox + d * s * 0.85f, y);
                    path.lineTo(ox, y + s * 0.7f);
                    path.close();
                }
                break;
            }
            case POWER:
                path.addArc(x - s, y - s * 0.9f, x + s, y + s * 1.1f, -60, 300);
                path.moveTo(x, y - s * 1.2f);
                path.lineTo(x, y - s * 0.1f);
                break;
            case KEYBOARD:
                path.addRoundRect(x - s * 1.4f, y - s * 0.9f, x + s * 1.4f, y + s * 0.9f, s * 0.3f, s * 0.3f, Path.Direction.CW);
                for (int i = -1; i <= 1; i++) {
                    path.moveTo(x + i * s * 0.7f, y - s * 0.3f);
                    path.lineTo(x + i * s * 0.7f, y - s * 0.3f);
                }
                path.moveTo(x - s * 0.6f, y + s * 0.4f);
                path.lineTo(x + s * 0.6f, y + s * 0.4f);
                break;
            case RECENTS:
                // Two cards, one behind the other: the app switcher.
                path.addRoundRect(x - s * 1.05f, y - s * 0.45f, x + s * 0.55f, y + s * 0.95f, s * 0.25f, s * 0.25f, Path.Direction.CW);
                path.moveTo(x - s * 0.5f, y - s * 0.95f);
                path.lineTo(x + s * 0.8f, y - s * 0.95f);
                path.quadTo(x + s * 1.05f, y - s * 0.95f, x + s * 1.05f, y - s * 0.7f);
                path.lineTo(x + s * 1.05f, y + s * 0.45f);
                break;
            case SETTINGS: {
                // The same gear as the Settings button in Home's top bar.
                if (gear == null) gear = getContext().getDrawable(R.drawable.ic_settings);
                int half = Math.round(s * 1.45f);
                gear.setBounds((int) x - half, (int) y - half, (int) x + half, (int) y + half);
                gear.draw(c);
                return;
            }
            default:
                break;
        }
        c.drawPath(path, ink);
    }
}
