package com.gathin.remote;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Now Playing: what the TV plays, as a strip of the same glass as the buttons. The cover (rounded), the title
 * (running along when long), the artist or channel, a thin line that fills as it plays and can be dragged to go
 * elsewhere in it, and play/pause with 10 s back and forward beside it (only where the app lets the phone seek, or
 * where its rewind and fast-forward keys skip instead).
 * Opens out (the controls under it make room as it grows) when something plays, folds away when nothing does. A
 * new cover fades in over the old one; a new title slides in; the 10 s buttons grow in and out beside play/pause.
 *
 * Times here are SystemClock.elapsedRealtime(), which goes on while the phone sleeps, as the TV goes on playing.
 */
final class Playing extends FrameLayout {
    interface Controls {
        void toggle();

        void seek(long ms);

        /** 10 s back (negative) or forward; taps in a row add up. The place it will go to, or -1 for none. */
        long skip(long by);
    }

    /** What the Shield said plays ("np", see the helper's NowPlaying), with when it was heard here. */
    static final class Track {
        /** seekable: "seek" works; keySkips: it does not, but the TV's app skips on its rewind and forward keys. */
        final boolean playing, seekable, keySkips;
        final long position, at, duration;
        final float speed;
        final String pkg, title, artist, art;

        Track(boolean playing, long position, long at, long duration, float speed, String pkg, String title,
              String artist, String art, boolean seekable, boolean keySkips) {
            this.playing = playing;
            this.position = position;
            this.at = at;
            this.duration = duration;
            this.speed = speed;
            this.pkg = pkg;
            this.title = title;
            this.artist = artist;
            this.art = art;
            this.seekable = seekable;
            this.keySkips = keySkips;
        }

        /** "np play|pause POS DUR SPEED PACKAGE TITLE ARTIST [ART [SEEK]]"; null for "np none" or a state not known. */
        static Track parse(String line, long now) {
            String[] w = line.split(" ");
            if (w.length < 8 || !(w[1].equals("play") || w[1].equals("pause"))) return null;
            return new Track(w[1].equals("play"), Long.parseLong(w[2]), now, Long.parseLong(w[3]), Float.parseFloat(w[4]),
                    w[5], text(w[6]), text(w[7]), w.length > 8 ? w[8] : "-", w.length > 9 && w[9].equals("1"),
                    w.length > 9 && w[9].equals("2"));
        }

        private static String text(String b64) {
            return b64.equals("-") ? "" : new String(Base64.decode(b64, Base64.NO_WRAP), StandardCharsets.UTF_8).trim();
        }

        /** Where it is now: the Shield's position moved on by the time since, at its speed. */
        long position(long now) {
            long p = position;
            if (playing && speed != 0f) p += (long) ((now - at) * speed);
            if (duration > 0) p = Math.min(p, duration);
            return Math.max(0, p);
        }

        /** The same, at another place (a seek asked from here, before the Shield confirms). */
        Track at(long ms, long now) {
            return new Track(playing, ms, now, duration, speed, pkg, title, artist, art, seekable, keySkips);
        }

        /** Stopped where it is now: what the lock screen keeps showing for a while after the TV stopped. */
        Track stopped(long now) {
            return new Track(false, position(now), now, duration, 0f, pkg, title, artist, art, seekable, keySkips);
        }

        /** Whether the phone may move it: the line to drag, the lock screen's seek bar, 10 s taps as seeks. */
        boolean canSeek() {
            return seekable && duration > 0;
        }

        /** Whether the 10 s buttons are shown: as seeks, or as the rewind and forward keys (see keySkips). */
        boolean canSkip() {
            return canSeek() || keySkips;
        }

        /** Play/pause pressed here: shown at once, until the Shield's next word. */
        Track toggled(long now) {
            return new Track(!playing, position(now), now, duration, playing ? speed : (speed != 0f ? speed : 1f),
                    pkg, title, artist, art, seekable, keySkips);
        }
    }

    private static final int GAP = 10, STRIP = 70, COVER = 54;
    /**
     * The 10 s buttons: the room each takes beside play/pause (all of it takes touches), and the glass drawn in it.
     */
    private static final int SKIP_ROOM = 44, SKIP = 40;
    /**
     * The least room for the words with the 10 s buttons in (dp). A strip narrower than that (a narrow screen) is
     * laid out tight: a smaller cover, smaller margins and shorter fading edges on the title.
     */
    private static final int WORDS_MIN = 120, COVER_TIGHT = 40;
    /** The strip's fixed parts beside the words, the 10 s buttons in (dp): padding, cover, margins, three buttons. */
    private static final int FIXED = 8 + 10 + COVER + 12 + 10 + 44 + 2 * SKIP_ROOM;
    /** Laid out tight (see WORDS_MIN), and for what strip width (px; 0: not yet). */
    private boolean tight;
    private int fittedTo;
    static final long SKIP_MS = 10000;
    /** How long the place a 10 s tap goes to stays in the artist's line. */
    private static final long PEEK_MS = 1400;
    private final float dp;
    private final Controls controls;
    private final LinearLayout strip;
    private final FrameLayout coverBox;
    private final ImageView[] covers = new ImageView[2];
    private int frontCover;
    private Bitmap coverShown;
    private final LinearLayout words;
    private final TextView title, artist;
    private final Bar bar;
    private final Glass button;
    private final FrameLayout back, forward;
    private Track track;
    private boolean open;
    private ValueAnimator growing;
    /** How far the 10 s buttons are in, 0 to 1, and their motion. */
    private float skipShown;
    private boolean skipWanted;
    private ValueAnimator skipMove;
    /** The artist's line shows the place a 10 s tap goes to (until then). */
    private long peekUntil;
    private final Runnable unpeek = () -> {
        peekUntil = 0;
        words(track);
    };

    Playing(Context context, Controls controls) {
        super(context);
        this.controls = controls;
        dp = getResources().getDisplayMetrics().density;
        setVisibility(GONE);

        strip = new LinearLayout(context);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.setPadding(px(8), px(8), px(10), px(8));
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2BFFFFFF, 0x12FFFFFF});
        glass.setCornerRadius(px(22));
        glass.setStroke(px(1), 0x38FFFFFF);
        strip.setBackground(glass);
        strip.setClipChildren(false);
        addView(strip, new FrameLayout.LayoutParams(-1, px(STRIP), Gravity.BOTTOM));

        // The cover: a glass square with a note until there is a picture, two pictures to fade one into the other.
        coverBox = new FrameLayout(context);
        coverBox.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 12 * dp);
            }
        });
        coverBox.setClipToOutline(true);
        Glass blank = new Glass(context).sign(Glass.NOTE, null);
        blank.corner = 12 * dp;
        coverBox.addView(blank, new FrameLayout.LayoutParams(-1, -1));
        for (int i = 0; i < 2; i++) {
            covers[i] = new ImageView(context);
            covers[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
            covers[i].setAlpha(0f);
            coverBox.addView(covers[i], new FrameLayout.LayoutParams(-1, -1));
        }
        strip.addView(coverBox, new LinearLayout.LayoutParams(px(COVER), px(COVER)));

        words = new LinearLayout(context);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setGravity(Gravity.CENTER_VERTICAL);
        title = new TextView(context);
        title.setTextSize(15);
        title.setTextColor(0xF2FFFFFF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setSingleLine(true);
        title.setIncludeFontPadding(false);
        // A long title runs along, softly cut at the ends, as the TV's own players show one.
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setHorizontalFadingEdgeEnabled(true);
        title.setFadingEdgeLength(px(14));
        title.setSelected(true);
        words.addView(title, new LinearLayout.LayoutParams(-1, -2));
        artist = new TextView(context);
        artist.setTextSize(12.5f);
        artist.setTextColor(0xA6FFFFFF);
        artist.setSingleLine(true);
        artist.setIncludeFontPadding(false);
        artist.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams artistAt = new LinearLayout.LayoutParams(-1, -2);
        artistAt.topMargin = px(3);
        words.addView(artist, artistAt);
        bar = new Bar(context);
        LinearLayout.LayoutParams barAt = new LinearLayout.LayoutParams(-1, px(16));
        barAt.topMargin = px(2);
        // The line starts and ends under the words; the room its knob needs at the ends lies outside them.
        barAt.leftMargin = barAt.rightMargin = -px(7);
        words.addView(bar, barAt);
        LinearLayout.LayoutParams wordsAt = new LinearLayout.LayoutParams(0, -2, 1);
        wordsAt.leftMargin = px(12);
        wordsAt.rightMargin = px(10);
        strip.addView(words, wordsAt);

        button = new Glass(context);
        button.tap(Glass.PAUSE, () -> {
            controls.toggle();
            pulse(button);
        });
        back = skipButton(context, Glass.BACK10, -SKIP_MS);
        forward = skipButton(context, Glass.FORWARD10, SKIP_MS);
        strip.addView(back, new LinearLayout.LayoutParams(0, px(SKIP_ROOM)));
        strip.addView(button, new LinearLayout.LayoutParams(px(44), px(44)));
        strip.addView(forward, new LinearLayout.LayoutParams(0, px(SKIP_ROOM)));
        skipAt(0f);
    }

    /**
     * A 10 s button: glass of a fixed size in a room that opens and closes, so the glass itself never squeezes
     * out of round while the words make way for it.
     */
    private FrameLayout skipButton(Context context, int sign, long by) {
        FrameLayout room = new FrameLayout(context);
        room.setClipChildren(false);
        Glass g = new Glass(context);
        g.tap(sign, () -> {
            pulse(g);
            long to = controls.skip(by);
            if (to >= 0) peek(to);
        });
        // The whole room takes the touch; the glass is drawn the size of a 10 s button inside it.
        g.inset = (SKIP_ROOM - SKIP) / 2f * dp;
        room.addView(g, new FrameLayout.LayoutParams(px(SKIP_ROOM), px(SKIP_ROOM), Gravity.CENTER));
        return room;
    }

    /** The place a 10 s tap goes to, for a moment in the artist's line, as a drag on the line shows it. */
    private void peek(long ms) {
        Track t = track;
        if (t == null || t.duration <= 0 || bar.dragging) return;
        peekUntil = SystemClock.uptimeMillis() + PEEK_MS;
        artist.setVisibility(VISIBLE);
        artist.setText(place(ms, t.duration));
        removeCallbacks(unpeek);
        postDelayed(unpeek, PEEK_MS);
    }

    /** The 10 s buttons this far in (0 to 1): their room opens first, then the glass grows and brightens in it. */
    private void skipAt(float f) {
        skipShown = f;
        int room = Math.round(px(SKIP_ROOM) * f);
        float in = Math.max(0f, (f - 0.35f) / 0.65f);
        for (FrameLayout r : new FrameLayout[]{back, forward}) {
            ViewGroup.LayoutParams p = r.getLayoutParams();
            if (p != null && p.width != room) {
                p.width = room;
                r.setLayoutParams(p);
            }
            View g = r.getChildAt(0);
            g.setAlpha(in);
            g.setScaleX(0.6f + 0.4f * in);
            g.setScaleY(0.6f + 0.4f * in);
            r.setVisibility(f > 0f ? VISIBLE : GONE);
        }
    }

    /** In or out; with motion only while the strip is open on screen (opening, it comes with the strip). */
    private void skipTo(boolean in, boolean animate) {
        if (in == skipWanted && (skipMove != null || skipShown == (in ? 1f : 0f))) return;
        skipWanted = in;
        if (skipMove != null) skipMove.cancel();
        skipMove = null;
        float to = in ? 1f : 0f;
        if (!animate) {
            skipAt(to);
            return;
        }
        ValueAnimator a = ValueAnimator.ofFloat(skipShown, to);
        a.setDuration(Math.max(140, Math.round((in ? 380 : 260) * Math.abs(to - skipShown))));
        a.setInterpolator(new DecelerateInterpolator(in ? 1.6f : 1.2f));
        a.addUpdateListener(v -> skipAt((float) v.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (skipMove == animation) skipMove = null;
            }
        });
        skipMove = a;
        a.start();
    }

    private int px(float d) {
        return Math.round(d * dp);
    }

    private int full() {
        return px(GAP + STRIP);
    }

    /** As before a rebuild (a fold or unfold): open or not, with no motion. */
    void restore(Track t, Bitmap cover) {
        show(t, false);
        cover(cover, false);
    }

    /** The Shield's latest word; null, or a track without a title, folds the strip away. */
    void show(Track t, boolean animate) {
        boolean has = t != null && !t.title.isEmpty();
        Track was = track;
        // A drag on the line belongs to the track it began on: one that ends, changes or can no longer be gone
        // through drops it, so the words and the line show the TV again.
        if (bar.dragging && (!has || !t.seekable || t.duration <= 0 || was == null || !was.title.equals(t.title))) {
            bar.dragging = false;
            if (has) {
                artist.setText(t.artist);
                artist.setVisibility(t.artist.isEmpty() ? GONE : VISIBLE);
            }
        }
        if (!has) {
            track = null;
            bar.invalidate();
            fold(false, animate);
            return;
        }
        // Opening (or folded meanwhile), the buttons are there from the first frame; open, they grow in or out.
        skipTo(t.canSkip(), animate && open && getVisibility() == VISIBLE);
        track = t;
        button.showSign(t.playing ? Glass.PAUSE : Glass.RESUME);
        // A live stream has no length: no line, and the words sit in the middle.
        bar.setVisibility(t.duration > 0 ? VISIBLE : GONE);
        bar.invalidate();
        boolean newWords = was == null || !was.title.equals(t.title) || !was.artist.equals(t.artist);
        if (newWords && open && animate && was != null && !was.title.equals(t.title)) {
            // A new track: the words slide out to the left and the new ones come in from the right.
            words.animate().cancel();
            words.animate().alpha(0f).translationX(-px(10)).setDuration(140).withEndAction(() -> {
                words(track);
                words.setTranslationX(px(12));
                words.animate().alpha(1f).translationX(0f).setDuration(280)
                        .setInterpolator(new DecelerateInterpolator(1.6f));
            });
        } else if (newWords) {
            // A slide cut short (folded away meanwhile) must not leave the words faded.
            words.animate().cancel();
            words.setAlpha(1f);
            words.setTranslationX(0f);
            words(t);
        }
        fold(true, animate);
    }

    private void words(Track t) {
        if (t == null) return;
        title.setText(t.title);
        title.setSelected(true);
        boolean held = bar.dragging || peekUntil > SystemClock.uptimeMillis();
        if (!held) artist.setText(t.artist);
        artist.setVisibility(t.artist.isEmpty() && !held ? GONE : VISIBLE);
    }

    /** The cover, faded in over the one before; null shows the glass note again. */
    void cover(Bitmap picture, boolean animate) {
        if (picture == coverShown) return;
        coverShown = picture;
        ImageView old = covers[frontCover];
        if (picture == null) {
            fade(old, 0f, 1f, animate, () -> old.setImageDrawable(null));
            return;
        }
        frontCover = 1 - frontCover;
        ImageView next = covers[frontCover];
        next.animate().cancel();
        next.setImageBitmap(picture);
        next.bringToFront();
        if (animate) {
            next.setAlpha(0f);
            next.setScaleX(1.08f);
            next.setScaleY(1.08f);
        }
        fade(next, 1f, 1f, animate, () -> {
            if (covers[frontCover] == next) {
                old.setAlpha(0f);
                old.setImageDrawable(null);
            }
        });
    }

    private static void fade(View v, float alpha, float scale, boolean animate, Runnable then) {
        v.animate().cancel();
        if (!animate) {
            v.setAlpha(alpha);
            v.setScaleX(scale);
            v.setScaleY(scale);
            then.run();
            return;
        }
        v.animate().alpha(alpha).scaleX(scale).scaleY(scale).setDuration(460)
                .setInterpolator(new DecelerateInterpolator(1.4f)).withEndAction(then);
    }

    private static void pulse(View v) {
        v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(80)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(220));
    }

    /**
     * Opens out or folds away. The height itself moves, so the pad under it gives way (or takes the room back)
     * smoothly rather than jumping; the glass rises and fades in as it opens.
     */
    private void fold(boolean out, boolean animate) {
        if (out == open) return;   // already there, or on its way
        open = out;
        if (growing != null) growing.cancel();
        growing = null;
        ViewGroup.LayoutParams p = getLayoutParams();
        int from = getVisibility() == VISIBLE && p != null ? Math.max(0, p.height) : 0, to = out ? full() : 0;
        strip.animate().cancel();
        if (!animate || p == null) {
            height(to);
            strip.setAlpha(out ? 1f : 0f);
            strip.setTranslationY(0f);
            setVisibility(out ? VISIBLE : GONE);
            return;
        }
        setVisibility(VISIBLE);
        if (out) {
            if (from == 0) {
                strip.setAlpha(0f);
                strip.setTranslationY(px(18));
            }
            strip.animate().alpha(1f).translationY(0f).setStartDelay(80).setDuration(420)
                    .setInterpolator(new DecelerateInterpolator(1.8f));
        } else {
            strip.animate().alpha(0f).translationY(px(10)).setStartDelay(0).setDuration(220)
                    .setInterpolator(new DecelerateInterpolator());
        }
        ValueAnimator a = ValueAnimator.ofInt(from, to);
        a.setDuration(out ? 420 : 340);
        a.setInterpolator(new DecelerateInterpolator(out ? 1.6f : 1.2f));
        a.addUpdateListener(v -> height((int) v.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override
            public void onAnimationCancel(Animator animation) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (cancelled) return;
                growing = null;
                if (!open) setVisibility(GONE);
            }
        });
        growing = a;
        a.start();
    }

    private void height(int h) {
        ViewGroup.LayoutParams p = getLayoutParams();
        if (p == null || p.height == h) return;
        p.height = h;
        setLayoutParams(p);
    }

    @Override
    protected void onDetachedFromWindow() {
        if (growing != null) growing.cancel();
        growing = null;
        if (skipMove != null) skipMove.cancel();
        skipMove = null;
        skipAt(skipWanted ? 1f : 0f);
        removeCallbacks(unpeek);
        peekUntil = 0;
        super.onDetachedFromWindow();
    }

    /** "where / length", or only where when the artist's line has no room for both (a narrow strip, a long film). */
    private String place(long ms, long duration) {
        String both = time(ms) + " / " + time(duration);
        // The words' width: the artist's line spans it, also while it is hidden (a track without an artist).
        int room = words.getWidth() - words.getPaddingLeft() - words.getPaddingRight();
        return room > 0 && artist.getPaint().measureText(both) > room ? time(ms) : both;
    }

    /**
     * Tight or not, for the width the strip is given, before it is measured: so it is laid out once, in the
     * right shape, from its first frame (the width changes only when the screen does, which rebuilds it).
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && width > 0 && width != fittedTo) {
            fittedTo = width;
            boolean narrow = width / dp - FIXED < WORDS_MIN;
            if (narrow != tight) fit(narrow);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /** The cover, the words' margins and the title's fading edges for a strip of this width (see WORDS_MIN). */
    private void fit(boolean narrow) {
        tight = narrow;
        LinearLayout.LayoutParams c = (LinearLayout.LayoutParams) coverBox.getLayoutParams();
        c.width = c.height = px(narrow ? COVER_TIGHT : COVER);
        LinearLayout.LayoutParams w = (LinearLayout.LayoutParams) words.getLayoutParams();
        w.leftMargin = px(narrow ? 9 : 12);
        w.rightMargin = px(narrow ? 6 : 10);
        title.setFadingEdgeLength(px(narrow ? 7 : 14));
        // Set while being measured: the children are measured after this with the new sizes.
    }

    private static String time(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    /**
     * The thin line of how far it has played. Redrawn only as often as the fill moves a pixel, so a long film
     * costs a frame now and then. Where the app allows going elsewhere in it, a drag along it shows a knob and the
     * time, and lifting the finger goes there.
     */
    private final class Bar extends View {
        private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        boolean dragging;
        private float dragAt;
        /** 0..1: thin at rest, thicker with a knob while held. */
        private float grab;

        Bar(Context context) {
            super(context);
            back.setColor(0x38FFFFFF);
            fill.setColor(0xE6FFFFFF);
        }

        private float inset() {
            return 7 * dp;
        }

        private float fraction(float x) {
            float w = getWidth() - 2 * inset();
            return w <= 0 ? 0f : Math.max(0f, Math.min(1f, (x - inset()) / w));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            Track t = track;
            boolean seekable = t != null && t.seekable && t.duration > 0;
            int action = e.getActionMasked();
            // Only a drag that began where seeking works is followed; its end is always taken, whatever plays by
            // then, so it never stays held (show() drops one whose track changed meanwhile).
            if (action == MotionEvent.ACTION_DOWN) {
                if (!seekable) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                // The drag's own time takes the line over from a 10 s tap's.
                removeCallbacks(unpeek);
                peekUntil = 0;
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            } else if (!dragging) {
                return false;
            }
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    if (!seekable) {
                        dragging = false;
                        words(track);
                        invalidate();
                        return false;
                    }
                    // the knob goes under the finger at once
                    dragAt = fraction(e.getX());
                    artist.setVisibility(VISIBLE);
                    artist.setText(place((long) (dragAt * t.duration), t.duration));
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean go = seekable && action == MotionEvent.ACTION_UP;
                    dragging = false;
                    words(track);
                    if (go) controls.seek((long) (dragAt * t.duration));
                    invalidate();
                    return true;
                }
                default:
                    return true;
            }
        }

        @Override
        protected void onDraw(Canvas c) {
            Track t = track;
            if (t == null || t.duration <= 0) return;
            long now = SystemClock.elapsedRealtime();
            float shown = dragging ? dragAt : t.position(now) / (float) t.duration;
            shown = Math.max(0f, Math.min(1f, shown));
            float target = dragging ? 1f : 0f;
            grab += (target - grab) * 0.35f;
            if (Math.abs(target - grab) < 0.01f) grab = target;
            float thick = (2.5f + 2f * grab) * dp, y = getHeight() / 2f, left = inset(), right = getWidth() - inset();
            float edge = left + (right - left) * shown;
            c.drawRoundRect(left, y - thick / 2, right, y + thick / 2, thick / 2, thick / 2, back);
            c.drawRoundRect(left, y - thick / 2, Math.max(left + thick, edge), y + thick / 2, thick / 2, thick / 2, fill);
            if (grab > 0f) c.drawCircle(edge, y, (2f + 4.5f * grab) * dp, fill);
            if (grab != target) {
                postInvalidateOnAnimation();
            } else if (!dragging && t.playing && t.speed > 0f && right > left) {
                // The next pixel's worth of play.
                long wait = (long) (t.duration / (right - left) / t.speed);
                postInvalidateDelayed(Math.max(16, Math.min(1000, wait)));
            }
        }
    }
}
