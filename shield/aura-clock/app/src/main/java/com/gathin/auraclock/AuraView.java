package com.gathin.auraclock;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Made for an OLED panel: the screen is black, a few dim colour clouds wander across it and change hue, and the
 * clock rides a slow closed curve, so no pixel shows the same thing for long and nothing ever jumps. Everything
 * moves continuously; the picture is redrawn on every second vsync (30 times a second at 60 Hz), which at these
 * speeds is smooth, and on every vsync while it fades in or out.
 */
final class AuraView extends View {
    private static final int CLOUDS = 5;
    /**
     * Least time between two drawn frames, counted in vsync times. Just under two 60 Hz frames, so every second vsync
     * draws: a steady 30 a second. A delay posted from onDraw starts late and so missed the vsync it aimed at.
     */
    private static final long FRAME_NS = 25_000_000L;
    private static final double FADE_IN_S = 1.4;
    /** Seconds for one trip of the clock along each axis; unequal, so the path takes a long time to repeat. */
    private static final double CLOCK_X_S = 173, CLOCK_Y_S = 127;

    private final Paint cloud = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint time = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Matrix place = new Matrix();
    /** A soft falloff with no visible edge: most of the light sits in the inner third. */
    private final RadialGradient ball = new RadialGradient(0, 0, 1,
            new int[]{0xFFFFFFFF, 0xB8FFFFFF, 0x66FFFFFF, 0x29FFFFFF, 0x0AFFFFFF, 0x00FFFFFF},
            new float[]{0f, 0.2f, 0.45f, 0.7f, 0.88f, 1f}, Shader.TileMode.CLAMP);
    private final PorterDuffColorFilter[] tint = new PorterDuffColorFilter[CLOUDS];
    private long tintedAt = -10000;
    private final float[] hsv = new float[3];
    private final long start = SystemClock.elapsedRealtime();
    private final SimpleDateFormat clockFormat, dateFormat = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault());
    private final Date now = new Date();
    private String timeText = "", dateText = "", weatherText = "";
    private long textAt;
    /** True while it fades in or out: then every vsync draws, so the fades are smooth. */
    private boolean fading;
    private long drawnAtNs;
    private final Choreographer choreographer = Choreographer.getInstance();
    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (fading || frameTimeNanos - drawnAtNs >= FRAME_NS) {
                drawnAtNs = frameTimeNanos;
                invalidate();
            } else {
                choreographer.postFrameCallback(this);
            }
        }
    };

    AuraView(Context context) {
        super(context);
        clockFormat = new SimpleDateFormat(context.getResources().getBoolean(R.bool.clock_24h) ? "HH:mm" : "h:mm",
                Locale.getDefault());
        time.setTypeface(context.getResources().getFont(R.font.outfit_200));
        line.setTypeface(context.getResources().getFont(R.font.outfit_400));
        time.setColor(0xE6FFFFFF);
        time.setTextAlign(Paint.Align.CENTER);
        line.setColor(0xA6FFFFFF);
        line.setTextAlign(Paint.Align.CENTER);
        line.setLetterSpacing(0.16f);
        cloud.setShader(ball);
        cloud.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    /** Fades the picture to black, then runs done. */
    void fadeOut(Runnable done) {
        leftAt = SystemClock.elapsedRealtime();
        afterFade = done;
        invalidate();
    }

    private static final double FADE_OUT_S = 0.35;
    private long leftAt;
    private Runnable afterFade;

    void setWeather(String text) {
        post(() -> weatherText = text == null ? "" : text);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        double t = (SystemClock.elapsedRealtime() - start) / 1000.0;
        canvas.drawColor(Color.BLACK);

        // Home's look: one deep colour at a time, glowing out of black. The whole picture's hue turns round the
        // wheel in about 25 minutes, and the clouds stay close neighbours of it, so they read as one body of
        // light with warmer and cooler currents rather than as separate colours.
        long ms = (long) (t * 1000);
        if (ms - tintedAt > 200) {
            tintedAt = ms;
            double base = 355 + t * 0.24;
            for (int i = 0; i < CLOUDS; i++) {
                hsv[0] = (float) (((base + (i - 2) * 11 + 9 * Math.sin(t / (37 + i * 11))) % 360 + 360) % 360);
                hsv[1] = 0.88f;
                // The first cloud is the bright heart, as the glow behind Home's dock; the rest are dimmer currents.
                hsv[2] = (float) ((i == 0 ? 0.40 : 0.20) + 0.05 * Math.sin(t / (23 + i * 7) + i));
                tint[i] = new PorterDuffColorFilter(Color.HSVToColor(hsv), PorterDuff.Mode.SRC_IN);
            }
        }
        for (int i = 0; i < CLOUDS; i++) {
            // Long ovals that swing, stretch and slide through each other: where they overlap the light adds up, and
            // the bright region changes shape all the time, like dye moving in water.
            double px = 0.5 + 0.34 * Math.sin(t / (29 + i * 6.1) + i * 1.9) + 0.12 * Math.sin(t / (11 + i * 2.3) + i);
            double py = 0.5 + 0.30 * Math.sin(t / (37 + i * 5.3) + i * 2.6) + 0.10 * Math.cos(t / (13 + i * 3.1));
            double r = h * (0.62 + 0.16 * Math.sin(t / (19 + i * 4.3) + i));
            double stretch = 1.5 + 0.5 * Math.sin(t / (27 + i * 3.7) + i * 0.8);
            place.setScale((float) (r * stretch), (float) (r / Math.sqrt(stretch)));
            place.postRotate((float) (t * (1.3 + i * 0.35) * (i % 2 == 0 ? 1 : -1) + i * 40));
            place.postTranslate((float) (px * w), (float) (py * h));
            ball.setLocalMatrix(place);
            cloud.setShader(ball);
            cloud.setColorFilter(tint[i]);
            canvas.drawPaint(cloud);
        }

        if (ms - textAt > 1000 || timeText.isEmpty()) {
            textAt = ms;
            now.setTime(System.currentTimeMillis());
            timeText = clockFormat.format(now);
            dateText = dateFormat.format(now).toUpperCase(Locale.getDefault());
        }
        float size = h * 0.30f;
        time.setTextSize(size);
        line.setTextSize(h * 0.034f);
        float block = size * 0.78f + h * 0.034f * (weatherText.isEmpty() ? 2.2f : 4.2f);
        float halfW = Math.max(time.measureText("00:00"), line.measureText(dateText)) / 2f;
        // The clock's centre glides inside the room its own size leaves, never touching an edge.
        float roomX = Math.max(0, w / 2f - halfW - w * 0.04f), roomY = Math.max(0, h / 2f - block / 2f - h * 0.06f);
        float cx = w / 2f + roomX * (float) Math.sin(t * 2 * Math.PI / CLOCK_X_S);
        float cy = h / 2f + roomY * (float) Math.sin(t * 2 * Math.PI / CLOCK_Y_S + 1.1);
        float top = cy - block / 2f;
        float baseline = top + size * 0.74f;
        canvas.drawText(timeText, cx, baseline, time);
        float y = baseline + h * 0.034f * 2.1f;
        canvas.drawText(dateText, cx, y, line);
        if (!weatherText.isEmpty()) {
            // The drift room is set by the clock and the date only, so the clock never jumps when the weather arrives
            // or changes. A weather line too wide for that room (a long city) is narrowed instead, keeping half the
            // side margin, so its ends stay on screen at the far ends of the curve.
            float fits = Math.min(2 * halfW + w * 0.04f, w * 0.96f), wide = line.measureText(weatherText);
            if (wide > fits) line.setTextScaleX(fits / wide);
            canvas.drawText(weatherText, cx, y + h * 0.034f * 1.9f, line);
            line.setTextScaleX(1f);
        }

        // It opens out of black over the first second and a half (Home has faded to black just before), and goes back
        // to black on a key before it leaves.
        float dark = 0f;
        if (t < FADE_IN_S) {
            float f = (float) (t / FADE_IN_S);
            dark = (1 - f) * (1 - f);
        }
        fading = t < FADE_IN_S;
        if (leftAt != 0) {
            float f = (float) Math.min(1, (SystemClock.elapsedRealtime() - leftAt) / 1000.0 / FADE_OUT_S);
            dark = Math.max(dark, f);
            fading = true;
            if (f >= 1 && afterFade != null) {
                Runnable done = afterFade;
                afterFade = null;
                post(done);
            }
        }
        if (dark > 0) canvas.drawColor(Color.argb(Math.round(255 * dark), 0, 0, 0));

        // Asked from the next vsync, which decides whether that one draws or waits for the following one.
        choreographer.removeFrameCallback(tick);
        if (isAttachedToWindow()) choreographer.postFrameCallback(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        choreographer.removeFrameCallback(tick);
        super.onDetachedFromWindow();
    }
}
