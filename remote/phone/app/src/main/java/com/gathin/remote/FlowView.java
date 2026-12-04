package com.gathin.remote;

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
import android.view.View;

/**
 * The remote's backdrop, a trimmed copy of the launcher's (launcher/.../tvhome/FlowView.java, the theme key
 * flow_backdrop): slow light in the colours of the app in front. A deep shade of the
 * app's main colour fills the screen (no black), and a few large soft clouds of its main and second colour drift,
 * stretch and pass through each other on top, as the Aura Clock screensaver's do. A new app's colours flow in over
 * about a second rather than switching.
 *
 * Cost: four blended full-screen quads 30 times a second, on the GPU; nothing is allocated while it runs, and it
 * stops whenever it is not on screen. With motion off it is one still picture.
 */
public class FlowView extends View {
    private static final int CLOUDS = 4;
    private static final long FRAME_MS = 33;
    /** How fast the shown colours follow a new palette: the share of the remaining way covered each second. */
    private static final float FOLLOW = 3.2f;

    private final Paint cloud = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Matrix place = new Matrix();
    private final RadialGradient ball = new RadialGradient(0, 0, 1,
            new int[]{0xFFFFFFFF, 0xB8FFFFFF, 0x66FFFFFF, 0x29FFFFFF, 0x0AFFFFFF, 0x00FFFFFF},
            new float[]{0f, 0.2f, 0.45f, 0.7f, 0.88f, 1f}, Shader.TileMode.CLAMP);
    private final float[] hsv = new float[3];
    /** The palette being shown and the one it is moving to, as linear r, g, b of the main and second colour. */
    private final float[] shown = new float[6], target = new float[6];
    private boolean hasColour;
    private boolean still;
    private final long start = SystemClock.uptimeMillis();
    private long lastFrame;
    private final Runnable tick = this::invalidate;

    public FlowView(Context context) {
        super(context);
        cloud.setShader(ball);
        cloud.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.ADD));
    }

    /** No drifting (animations off, reduced motion): one still picture, and colours change at once. */
    void setStill(boolean still) {
        this.still = still;
    }

    /** The app's main and second colour (AppAdapter.paletteAt); the picture flows to them. */
    void setPalette(int[] palette) {
        for (int i = 0; i < 2; i++) {
            int c = palette[i];
            target[i * 3] = Color.red(c);
            target[i * 3 + 1] = Color.green(c);
            target[i * 3 + 2] = Color.blue(c);
        }
        if (!hasColour || still) System.arraycopy(target, 0, shown, 0, 6);
        hasColour = true;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!hasColour) return;
        long now = SystemClock.uptimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float step = Math.min(1f, FOLLOW * dt);
        for (int i = 0; i < 6; i++) shown[i] += (target[i] - shown[i]) * step;
        paint(canvas, now);

        removeCallbacks(tick);
        boolean moving = !still && (isShown() && getAlpha() > 0f);
        boolean changing = Math.abs(target[0] - shown[0]) + Math.abs(target[1] - shown[1]) + Math.abs(target[2] - shown[2])
                + Math.abs(target[3] - shown[3]) + Math.abs(target[4] - shown[4]) + Math.abs(target[5] - shown[5]) > 1.5f;
        if (changing) postOnAnimation(tick);
        else if (moving) postDelayed(tick, FRAME_MS);
    }

    private void paint(Canvas canvas, long now) {
        double t = still ? 40.0 : (now - start) / 1000.0;
        int w = getWidth(), h = getHeight();

        // The floor: the main colour, deep. Yellow that dark reads as olive, so it leans to amber first.
        Color.RGBToHSV((int) shown[0], (int) shown[1], (int) shown[2], hsv);
        float mainHue = warm(hsv[0]), mainSat = hsv[1];
        hsv[0] = mainHue;
        hsv[1] = Math.min(1f, mainSat * 1.05f);
        hsv[2] = 0.11f;
        canvas.drawColor(Color.HSVToColor(hsv));
        Color.RGBToHSV((int) shown[3], (int) shown[4], (int) shown[5], hsv);
        float secondHue = warm(hsv[0]), secondSat = hsv[1];

        for (int i = 0; i < CLOUDS; i++) {
            // Long ovals that swing, stretch and slide through each other; where they overlap the light adds up.
            double px = 0.5 + 0.34 * Math.sin(t / (29 + i * 6.1) + i * 1.9) + 0.12 * Math.sin(t / (11 + i * 2.3) + i);
            double py = 0.5 + 0.30 * Math.sin(t / (37 + i * 5.3) + i * 2.6) + 0.10 * Math.cos(t / (13 + i * 3.1));
            double r = Math.max(w, h) * 0.62 * (0.66 + 0.16 * Math.sin(t / (19 + i * 4.3) + i));
            double stretch = 1.5 + 0.5 * Math.sin(t / (27 + i * 3.7) + i * 0.8);
            place.setScale((float) (r * stretch), (float) (r / Math.sqrt(stretch)));
            place.postRotate((float) (t * (1.3 + i * 0.35) * (i % 2 == 0 ? 1 : -1) + i * 40));
            place.postTranslate((float) (px * w), (float) (py * h));
            ball.setLocalMatrix(place);
            cloud.setShader(ball);
            // Clouds 0 and 2 carry the main colour, 1 and 3 the second; the first is the bright heart.
            boolean main = i % 2 == 0;
            hsv[0] = ((main ? mainHue : secondHue) + 6f * (float) Math.sin(t / (31 + i * 9)) + 360f) % 360f;
            hsv[1] = main ? mainSat : secondSat;
            hsv[2] = (float) ((i == 0 ? 0.31 : main ? 0.17 : 0.21) + 0.04 * Math.sin(t / (23 + i * 7) + i));
            // The gradient is white; the filter gives it the cloud's colour (remade only when that has moved).
            cloud.setColorFilter(tints[i].set(Color.HSVToColor(hsv)));
            canvas.drawPaint(cloud);
        }
    }

    /** Yellow and yellow-green go to amber: as dim light those hues turn to olive and mud. */
    private static float warm(float hue) {
        return hue > 42f && hue < 75f ? 38f : hue;
    }

    private final Tint[] tints = {new Tint(), new Tint(), new Tint(), new Tint()};

    /** One cloud's colour filter, remade only when its colour has moved (a few times a second while drifting). */
    private static final class Tint {
        private int colour;
        private PorterDuffColorFilter filter;

        PorterDuffColorFilter set(int c) {
            if (filter == null || c != colour) {
                colour = c;
                filter = new PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN);
            }
            return filter;
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        lastFrame = 0;
        if (visibility == VISIBLE) invalidate();
        else removeCallbacks(tick);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
}
