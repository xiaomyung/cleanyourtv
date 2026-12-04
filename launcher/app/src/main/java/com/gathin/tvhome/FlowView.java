package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AnimationUtils;

/**
 * flow_backdrop: Home's backdrop as slow light in the focused app's colours. A deep shade of the
 * app's main colour fills the screen (no black), and a few large soft clouds of its main and second colour drift,
 * stretch and pass through each other on top. A new app's colours flow in over
 * about a second rather than switching.
 *
 * Cost: four blended quads 30 times a second (every second frame of the display), on the GPU; nothing is
 * allocated per frame, and it stops whenever Home is not on screen. With motion off it is one still picture.
 */
public class FlowView extends View {
    private static final int CLOUDS = 4;
    /**
     * The drift's frame spacing: more than one 60 Hz frame and less than two, so it draws on every second vsync
     * (30 a second). A plain 33 ms delay fired just after the second vsync and drew on the third: 20 a second.
     */
    private static final long FRAME_NS = 25_000_000L;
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
    private long lastFrame, lastTick;
    private boolean ticking;
    private final Choreographer.FrameCallback tick = this::frame;
    /** For the volume capsule: Home's backdrop is on screen. */
    private static volatile boolean onScreen;

    static boolean shownOnScreen() {
        return onScreen;
    }

    /** Puts a FlowView in the place of Home's plain glow view: the same id, index, size and opacity. */
    static FlowView replace(View glow) {
        ViewGroup parent = (ViewGroup) glow.getParent();
        int at = parent.indexOfChild(glow);
        FlowView flow = new FlowView(glow.getContext(), null);
        flow.setId(glow.getId());
        flow.setAlpha(glow.getAlpha());
        parent.removeViewAt(at);
        parent.addView(flow, at, glow.getLayoutParams());
        return flow;
    }

    public FlowView(Context context, AttributeSet attrs) {
        super(context, attrs);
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
            // Warmed here, not as it is drawn: the flow between two palettes then stays smooth, where warming
            // the blend made it jump as its hue crossed the yellow band.
            Color.colorToHSV(palette[i], hsv);
            hsv[0] = warm(hsv[0]);
            int c = Color.HSVToColor(hsv);
            target[i * 3] = Color.red(c);
            target[i * 3 + 1] = Color.green(c);
            target[i * 3 + 2] = Color.blue(c);
        }
        if (!hasColour || still) System.arraycopy(target, 0, shown, 0, 6);
        hasColour = true;
        onScreen = getWindowVisibility() == VISIBLE;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (!hasColour) return;
        // The frame's own time, on the vsync: steps in time match steps on screen.
        long now = AnimationUtils.currentAnimationTimeMillis();
        float dt = lastFrame == 0 ? 0f : Math.min(0.1f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float step = Math.min(1f, FOLLOW * dt);
        for (int i = 0; i < 6; i++) shown[i] += (target[i] - shown[i]) * step;
        paint(canvas, now);

        // Not the opacity: the first fade-in starts at 0, and a fade only moves the view's layer, with no new
        // draw to start the drift later.
        if (isShown() && (!still || changing())) schedule();
        else stop();
    }

    private boolean changing() {
        return Math.abs(target[0] - shown[0]) + Math.abs(target[1] - shown[1]) + Math.abs(target[2] - shown[2])
                + Math.abs(target[3] - shown[3]) + Math.abs(target[4] - shown[4]) + Math.abs(target[5] - shown[5]) > 1.5f;
    }

    /** On a vsync: a new picture every frame while colours flow, every second frame while it only drifts. */
    private void frame(long frameNanos) {
        ticking = false;
        if (!isShown()) return;
        if (changing() || frameNanos - lastTick >= FRAME_NS) {
            lastTick = frameNanos;
            invalidate();
        } else {
            schedule();
        }
    }

    private void schedule() {
        if (ticking) return;
        ticking = true;
        Choreographer.getInstance().postFrameCallback(tick);
    }

    private void stop() {
        if (!ticking) return;
        ticking = false;
        Choreographer.getInstance().removeFrameCallback(tick);
    }

    private void paint(Canvas canvas, long now) {
        double t = still ? 40.0 : (now - start) / 1000.0;
        int w = getWidth(), h = getHeight();

        // The floor: the main colour, deep. Yellow that dark reads as olive, so it leans to amber first (setPalette).
        Color.RGBToHSV((int) shown[0], (int) shown[1], (int) shown[2], hsv);
        float mainHue = hsv[0], mainSat = hsv[1];
        hsv[0] = mainHue;
        hsv[1] = Math.min(1f, mainSat * 1.05f);
        hsv[2] = 0.11f;
        canvas.drawColor(Color.HSVToColor(hsv));
        Color.RGBToHSV((int) shown[3], (int) shown[4], (int) shown[5], hsv);
        float secondHue = hsv[0], secondSat = hsv[1];

        for (int i = 0; i < CLOUDS; i++) {
            // Long ovals that swing, stretch and slide through each other; where they overlap the light adds up.
            double px = 0.5 + 0.34 * Math.sin(t / (29 + i * 6.1) + i * 1.9) + 0.12 * Math.sin(t / (11 + i * 2.3) + i);
            double py = 0.5 + 0.30 * Math.sin(t / (37 + i * 5.3) + i * 2.6) + 0.10 * Math.cos(t / (13 + i * 3.1));
            double r = h * (0.66 + 0.16 * Math.sin(t / (19 + i * 4.3) + i));
            double stretch = 1.5 + 0.5 * Math.sin(t / (27 + i * 3.7) + i * 0.8);
            place.setScale((float) (r * stretch), (float) (r / Math.sqrt(stretch)));
            place.postRotate((float) (t * (1.3 + i * 0.35) * (i % 2 == 0 ? 1 : -1) + i * 40));
            place.postTranslate((float) (px * w), (float) (py * h));
            // Clouds 0 and 2 carry the main colour, 1 and 3 the second; the first is the bright heart.
            boolean main = i % 2 == 0;
            // The hue in whole degrees and at full brightness: the filter (an object) is then remade only every
            // few seconds while it drifts, and the brightness goes in the paint's opacity, which costs nothing.
            hsv[0] = Math.round((main ? mainHue : secondHue) + 6f * (float) Math.sin(t / (31 + i * 9)) + 360f) % 360;
            hsv[1] = main ? mainSat : secondSat;
            hsv[2] = 1f;
            double value = (i == 0 ? 0.31 : main ? 0.17 : 0.21) + 0.04 * Math.sin(t / (23 + i * 7) + i);
            // The gradient is white; the filter gives it the cloud's colour (remade only when that has moved).
            cloud.setColorFilter(tints[i].set(Color.HSVToColor(hsv)));
            cloud.setAlpha((int) Math.round(255 * value));
            // The unit ball placed by the canvas, not by the shader's own matrix: a new shader matrix makes the
            // shader anew on each draw.
            canvas.save();
            canvas.concat(place);
            canvas.drawRect(-1f, -1f, 1f, 1f, cloud);
            canvas.restore();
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
        private android.graphics.PorterDuffColorFilter filter;

        android.graphics.PorterDuffColorFilter set(int c) {
            if (filter == null || c != colour) {
                colour = c;
                filter = new android.graphics.PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN);
            }
            return filter;
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        lastFrame = 0;
        onScreen = visibility == VISIBLE && hasColour;
        if (visibility == VISIBLE) invalidate();
        else stop();
    }

    /** Hidden in the layout, or shown again: stop, or start again with a fresh draw. */
    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (isShown()) invalidate();
        else stop();
    }

    @Override
    protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }
}
