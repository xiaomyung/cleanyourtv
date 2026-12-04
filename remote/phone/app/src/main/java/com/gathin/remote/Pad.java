package com.gathin.remote;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.MotionEvent;

/**
 * The swipe pad. A flick moves the selection one step that way; dragging further gives another step for every
 * stretch of the way, so a long drag walks along a row. Nothing moves while the finger rests. A tap is OK, and a
 * long still press is a long OK.
 */
final class Pad extends Glass {
    interface Moves {
        void step(int key);

        void okDown();

        void okUp();
    }

    private static final int UP = 19, DOWN = 20, LEFT = 21, RIGHT = 22;
    private final Moves moves;
    private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float startX, startY, atX, atY, fingerX, fingerY;
    private boolean moved, longOk, touching;
    private int lastKey;
    /** The finger the gesture belongs to; another finger or the heel of the thumb on the pad is not followed. */
    private int finger = -1;
    private final Runnable longPress = () -> {
        if (touching && !moved) {
            longOk = true;
            tick();
            Pad.this.moves.okDown();
        }
    };

    Pad(Context context, Moves moves) {
        super(context);
        this.moves = moves;
        corner = 36 * dp;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        // The way the finger travels per step. 46 dp walked too far on a quick drag now and then.
        float step = 51 * dp;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) finger = e.getPointerId(0);
        // The gesture already ended (its finger lifted while another stayed, or it was cancelled): wait for a new one.
        if (finger < 0) return true;
        if (action != MotionEvent.ACTION_CANCEL) {
            int index = e.findPointerIndex(finger);
            if (index < 0) return true;
            fingerX = e.getX(index);
            fingerY = e.getY(index);
            // The followed finger lifting while another stays down ends the gesture like a cancel: no step, no OK.
            if (action == MotionEvent.ACTION_POINTER_UP && e.getActionIndex() == index) action = MotionEvent.ACTION_CANCEL;
        }
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                touching = true;
                moved = longOk = false;
                lastKey = 0;
                startX = atX = fingerX;
                startY = atY = fingerY;
                pressed = 0.25f;
                main.postDelayed(longPress, 450);
                break;
            case MotionEvent.ACTION_MOVE: {
                if (longOk) break;
                float dx = fingerX - atX, dy = fingerY - atY;
                // The first step comes after a short way, so a flick answers at once; each further step takes a
                // longer, even stretch, so a slow drag walks one item at a time.
                float need = moved ? step : step * 0.5f;
                boolean across = Math.abs(dx) > Math.abs(dy);
                // Keep to the line already being followed: turning the corner takes a clearer move than going on.
                if (moved && across != (lastKey == LEFT || lastKey == RIGHT)) need *= 1.5f;
                if (Math.max(Math.abs(dx), Math.abs(dy)) > need) {
                    int key = across ? (dx > 0 ? RIGHT : LEFT) : (dy > 0 ? DOWN : UP);
                    if (!moved) main.removeCallbacks(longPress);
                    moved = true;
                    lastKey = key;
                    // Measure the next step from here along the line, and forget the sideways drift.
                    if (across) atX += Math.signum(dx) * need;
                    else atY += Math.signum(dy) * need;
                    if (across) atY = fingerY;
                    else atX = fingerX;
                    moves.step(key);
                    tick();
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                touching = false;
                finger = -1;
                main.removeCallbacks(longPress);
                if (longOk) moves.okUp();
                else if (!moved && action == MotionEvent.ACTION_UP) {
                    tick();
                    moves.okDown();
                    moves.okUp();
                }
                longOk = false;
                pressed = 0f;
                break;
            default:
                break;
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (touching) {
            glow.setShader(new RadialGradient(fingerX, fingerY, 70 * dp, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
            c.save();
            path.rewind();
            path.addRoundRect(box, corner, corner, Path.Direction.CW);
            c.clipPath(path);
            c.drawCircle(fingerX, fingerY, 70 * dp, glow);
            c.restore();
        }
    }
}
