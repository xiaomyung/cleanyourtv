package com.gathin.tvhome;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

/**
 * volume_capsule: the launcher's volume indicator, a small glass capsule near the right edge that fills from the
 * bottom as on Apple TV, with the level at the top and an icon for where the sound goes at the bottom. It is a
 * window of the key helper (InputKeyService attaches it only with the key on), so it shows over every app; it
 * takes no key and changes no volume itself, it only shows what Android does.
 *
 * Some firmware (an NVIDIA Shield's) brings its own grey slider up on every volume change, whatever flag the
 * change carries. A shell with ADB rights can tell the audio service it has no volume panel, which lasts until the
 * device restarts; whatever does that leaves a note in the settings (HIDDEN_AT_BOOT, the boot count it ran at),
 * read here:
 * - slider gone: the capsule is clear glass, 40 x 150dp, with room to the edge, and what is behind it shows
 *   through live;
 * - no note for this boot (a restart not yet handled): a larger frosted capsule, drawn where the Shield's slider
 *   sits and kept up as long as it stays, since nothing else can hide it.
 * The frosted cover is only drawn with phone_remote on and the phone-remote helper app (PhoneRemote), which takes
 * the slider away, installed: on any other TV the capsule is the clear one, and the TV's own volume bar shows as it
 * always does.
 */
final class VolumeHud {
    /** With the system slider gone. With it there: it stays 3.2 s and then fades (measured), and the cover must outlast both. */
    private static final long STAY_MS = 1500, COVER_STAY_MS = 3700;
    /** Set by whatever took the slider away (a shell script, or the boot helper app) to the boot count it ran at. */
    private static final String HIDDEN_AT_BOOT = "cleanyourtv_stock_volume_hidden";
    private static final String VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION";
    private static final String MUTE_CHANGED = "android.media.STREAM_MUTE_CHANGED_ACTION";
    private static final String MASTER_MUTE_CHANGED = "android.media.MASTER_MUTE_CHANGED_ACTION";

    private static Handler handler;
    private static VolumeHud shown;
    private static BroadcastReceiver receiver;
    private static Context owner;
    /** phone_remote, from the key helper's config: without it the helper app is never asked and no cover is drawn. */
    private static boolean phoneRemote;

    private final Context context;
    private final AudioManager audio;
    private final WindowManager windows;
    private final Stage stage;
    private final int max;
    private final Runnable leave = this::hide;
    private boolean attached;

    /** From the key helper once it runs: from here on every volume change brings the capsule up. */
    static void attach(AccessibilityService service, boolean withPhoneRemote) {
        release();
        handler = new Handler(Looper.getMainLooper());
        owner = service;
        phoneRemote = withPhoneRemote;
        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent intent) {
                if (hud() != null) shown.show(false);
            }
        };
        IntentFilter filter = new IntentFilter(VOLUME_CHANGED);
        filter.addAction(MUTE_CHANGED);
        filter.addAction(MASTER_MUTE_CHANGED);
        service.registerReceiver(receiver, filter);
        // The key helper is one of the first things Android starts, well before the boot helper hears of the
        // start by itself: ask it now, so the slider is gone before the volume is first touched, not after.
        if (hud() != null && !shown.sliderGone()) shown.askHelper();
    }

    /**
     * A volume key going down, on its way to Android: the capsule comes up at once, at the level as it is. The
     * level itself only ever follows what Android reports; the key says which way it is being moved.
     */
    static void onKey(KeyEvent event) {
        if (event.getAction() != KeyEvent.ACTION_DOWN) return;
        int code = event.getKeyCode();
        int direction = VolumeKeys.direction(code);
        if (direction == 0 && code != KeyEvent.KEYCODE_VOLUME_MUTE || hud() == null) return;
        shown.keyWay = direction == AudioManager.ADJUST_RAISE ? 1 : direction == AudioManager.ADJUST_LOWER ? -1 : 0;
        shown.keyAt = SystemClock.uptimeMillis();
        shown.show(false);
    }

    private static VolumeHud hud() {
        if (owner == null) return null;
        if (shown == null) shown = new VolumeHud(owner);
        return shown;
    }

    /** The service is going away: its receiver and window go with it. */
    static void release() {
        if (owner != null && receiver != null) {
            try {
                owner.unregisterReceiver(receiver);
            } catch (RuntimeException gone) {
                // not registered any more
            }
        }
        receiver = null;
        if (shown != null) shown.remove();
        shown = null;
        owner = null;
    }

    private VolumeHud(Context service) {
        context = service;
        audio = service.getSystemService(AudioManager.class);
        windows = (WindowManager) service.getSystemService(Context.WINDOW_SERVICE);
        stage = new Stage(service);
        helper = phoneRemote && PhoneRemote.installed(service);
        max = Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    /** Which way a volume key is moving the level (1, -1, 0 for none or mute), and when one last went down. */
    private int keyWay;
    private long keyAt;
    /** The level shown, in Android's steps. */
    private int step;
    /** The output of the last appearance, and whether its level has been seen below max since it was chosen. */
    private int output;
    private boolean belowMaxSeen;
    private final Runnable settle = () -> show(true);

    /**
     * While a volume key is held, Android's reports do not arrive in a clean row: a Bluetooth speaker answers each
     * change with the level it has reached, a step or two behind, and Android takes that answer as a change of its
     * own. Followed blindly the fill ran up, fell back and ran up again. So while a key is moving the level one
     * way, a report that goes the other way is left out; half a second after the last key the true level is read
     * once more, whatever it is.
     *
     * @param exact take Android's level as it is, with no such filter.
     */
    private void show(boolean exact) {
        long now = SystemClock.uptimeMillis();
        boolean moving = keyWay != 0 && now - keyAt < 500;
        if (exact && moving) {
            handler.removeCallbacks(settle);
            handler.postDelayed(settle, 300);
            return;
        }
        boolean muted = audio.isStreamMute(AudioManager.STREAM_MUSIC);
        int volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (!exact && attached && moving && (volume - step) * keyWay < 0) volume = step;
        step = volume;
        if (!exact) {
            handler.removeCallbacks(settle);
            handler.postDelayed(settle, 600);
        }
        if (!attached) {
            // Looked up once per appearance, not per step: which output, and whether the system slider is out of the way.
            int out = output(audio);
            if (out != output) belowMaxSeen = false;
            output = out;
            boolean clear = sliderGone();
            stage.setUp(output, clear, !FlowView.shownOnScreen());
            if (!clear) askHelper();
        }
        // Sound to the TV over HDMI at a fixed level: the TV keeps the volume, and Android has no number for it.
        // Worked out on every step: a level that leaves max shows the output's level is Android's after all, and
        // from then on max on it is a true 100.
        if (!muted && volume < max) belowMaxSeen = true;   // muted can read as 0
        boolean unknown = audio.isVolumeFixed() || output == R.drawable.ic_out_tv && volume == max && !belowMaxSeen;
        stage.setLevel(muted ? 0f : volume / (float) max, muted, unknown);
        if (!attached) {
            float dp = context.getResources().getDisplayMetrics().density;
            WindowManager.LayoutParams at = new WindowManager.LayoutParams(
                    Math.round(Stage.WIDTH_DP * dp), Math.round(Stage.HEIGHT_DP * dp),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            at.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            at.windowAnimations = 0;
            try {
                windows.addView(stage, at);
            } catch (RuntimeException noWindow) {
                return;   // the service lost its window token
            }
            attached = true;
            stage.enter();
        } else {
            stage.stay();
        }
        if (exact) return;   // a correction is not a reason to stay longer
        handler.removeCallbacks(leave);
        handler.postDelayed(leave, stage.clear ? STAY_MS : COVER_STAY_MS);
    }

    private long askedAt;
    /**
     * phone_remote is on and the helper app that takes the slider away is installed (looked up once per start of the
     * key helper).
     */
    private final boolean helper;

    /** The note left by whatever took the slider away: it was taken away since this start. */
    private boolean sliderGone() {
        if (!helper) return true;   // no cover without it (see the class comment)
        return Settings.Global.getInt(context.getContentResolver(), HIDDEN_AT_BOOT, -1)
                == Settings.Global.getInt(context.getContentResolver(), Settings.Global.BOOT_COUNT, -2);
    }

    /**
     * The slider is back (the device restarted): the phone-remote helper app (PhoneRemote), which takes it away
     * again, normally has by now; if it could not then, this asks it once more, at most twice a minute. Nothing
     * happens with phone_remote off or the helper not installed.
     */
    private void askHelper() {
        long now = SystemClock.uptimeMillis();
        if (askedAt != 0 && now - askedAt < 30000) return;
        askedAt = now;
        try {
            // Ahead of the queue: after a start, ordinary broadcasts wait behind the start signal going round
            // every app, which takes a minute or more.
            context.sendBroadcast(new Intent(PhoneRemote.PACKAGE + ".APPLY")
                    .setClassName(PhoneRemote.PACKAGE, PhoneRemote.PACKAGE + ".Boot")
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND));
        } catch (RuntimeException refused) {
            // no helper
        }
    }

    private void hide() {
        if (attached) stage.exit(this::remove);
    }

    private void remove() {
        handler.removeCallbacks(leave);
        handler.removeCallbacks(settle);
        if (!attached) return;
        attached = false;
        try {
            windows.removeView(stage);
        } catch (RuntimeException gone) {
            // already removed with the service
        }
    }

    /** The icon for where the sound goes: Bluetooth, headphones, the TV over HDMI, or a plain speaker. */
    private static int output(AudioManager audio) {
        boolean bluetooth = false, headphones = false, hdmi = false;
        for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (device.getType()) {
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                    bluetooth = true;
                    break;
                case AudioDeviceInfo.TYPE_WIRED_HEADSET:
                case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_USB_HEADSET:
                    headphones = true;
                    break;
                case AudioDeviceInfo.TYPE_HDMI:
                case AudioDeviceInfo.TYPE_HDMI_ARC:
                    hdmi = true;
                    break;
                default:
            }
        }
        // Android plays to the most personal one connected, in this order.
        if (bluetooth && audio.isBluetoothA2dpOn()) return R.drawable.ic_out_bt;
        if (headphones) return R.drawable.ic_out_headphones;
        if (hdmi) return R.drawable.ic_out_tv;
        return R.drawable.ic_volume;
    }

    /**
     * The window, one view: 100 x 240dp against the right edge, centred on the screen's height, which is where the
     * system slider is (52 x 172dp, 4dp from the edge).
     *
     * Kept to what the graphics chip draws by itself, with nothing worked out on the processor per frame: every
     * shape is a rounded rectangle, the only cut-outs are along rounded rectangles, and coming and going are the
     * view's own position and opacity, which Android animates without redrawing it.
     */
    private static final class Stage extends View {
        static final int WIDTH_DP = 100, HEIGHT_DP = 240;
        /** The clear capsule: 40 x 150dp, 14dp from the edge. The frosted cover: 60 x 210dp, 1dp from the edge. */
        private static final float CLEAR_W = 40, CLEAR_H = 150, CLEAR_END = 14, FROST_W = 60, FROST_H = 210, FROST_END = 1;
        /** The fill's top speed, in capsules a second, and how eagerly it closes the last of the distance. */
        private static final float TOP_SPEED = 1.1f, EAGER = 13f;

        private final Paint glass = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint under = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final Path capsule = new Path(), slid = new Path();
        private final RectF rect = new RectF();
        private final float dp;
        private float level, levelTo;
        boolean clear;
        private boolean unknown, overApp, muted, shaped, leaving;
        private int iconId;
        /** Each icon twice, tinted once: white for the glass and dark for over the fill, so no frame retints. */
        private Drawable icon, iconDark, mutedIcon, mutedIconDark;
        private long last;

        Stage(Context context) {
            super(context);
            dp = context.getResources().getDisplayMetrics().density;
            fill.setColor(0xF0FFFFFF);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(dp);
            text.setTypeface(context.getResources().getFont(R.font.outfit_medium));
            text.setTextAlign(Paint.Align.CENTER);
            text.setFontFeatureSettings("tnum");
            mutedIcon = tinted(context, R.drawable.ic_volume_off, 0xFFFFFFFF);
            mutedIconDark = tinted(context, R.drawable.ic_volume_off, 0xFF111111);
            // Opacity is applied to each shape as it is drawn, not by drawing the view into a buffer first.
            forceHasOverlappingRendering(false);
        }

        private static Drawable tinted(Context context, int id, int colour) {
            Drawable d = context.getDrawable(id).mutate();
            d.setTint(colour);
            return d;
        }

        /** What stays the same for one appearance. */
        void setUp(int iconId, boolean clear, boolean overApp) {
            if (iconId != this.iconId) {
                this.iconId = iconId;
                icon = tinted(getContext(), iconId, 0xFFFFFFFF);
                iconDark = tinted(getContext(), iconId, 0xFF111111);
            }
            if (clear != this.clear || overApp != this.overApp || !shaped) {
                this.clear = clear;
                this.overApp = overApp;
                shape();
            }
        }

        void setLevel(float to, boolean muted, boolean unknown) {
            boolean found = this.unknown && !unknown;
            this.unknown = unknown;
            levelTo = unknown ? 0f : to;
            // A level that turns known mid-appearance appears in place, rather than sweeping up from empty.
            if (found) level = levelTo;
            this.muted = muted;
            invalidate();
        }

        private float width() {
            return (clear ? CLEAR_W : FROST_W) * dp;
        }

        private float height() {
            return (clear ? CLEAR_H : FROST_H) * dp;
        }

        /** In from the edge. The clear capsule also fades in; the frosted one is whole from the start, as it is what hides the slider. */
        void enter() {
            level = levelTo;
            last = 0;
            leaving = false;
            animate().cancel();
            setPivotX(WIDTH_DP * dp - (clear ? CLEAR_END : FROST_END) * dp - width() / 2f);
            setPivotY(HEIGHT_DP * dp / 2f);
            setAlpha(clear ? 0f : 1f);
            setTranslationX((clear ? 22 : 66) * dp);
            setScaleX(clear ? 0.94f : 1f);
            setScaleY(clear ? 0.94f : 1f);
            animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(200)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).withEndAction(null).start();
        }

        /** A change while it is up, or on its way out: back to rest. */
        void stay() {
            if (!leaving) return;
            leaving = false;
            animate().cancel();
            animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(120)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).withEndAction(null).start();
        }

        void exit(Runnable then) {
            leaving = true;
            animate().cancel();
            animate().alpha(clear ? 0f : 1f).translationX((clear ? 18 : 66) * dp).setDuration(200)
                    .setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f)).withEndAction(() -> {
                        if (leaving) then.run();
                    }).start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            // The frame's own time, the same clock Android's animations run on: steps in time match steps on screen.
            long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
            float dt = last == 0 || now - last > 100 ? 0.016f : (now - last) / 1000f;
            last = now;
            // Towards the level at a speed in proportion to the distance left, up to a top speed. A held key sends
            // its steps in uneven bursts; the top speed turns them into one even run, and the proportion lands a
            // single step softly.
            float gap = levelTo - level;
            float move = Math.max(-TOP_SPEED * dt, Math.min(TOP_SPEED * dt, gap * Math.min(1f, EAGER * dt)));
            level = Math.abs(gap) < 0.002f ? levelTo : level + move;

            float cw = width(), ch = height(), r = cw / 2f;
            float left = getWidth() - (clear ? CLEAR_END : FROST_END) * dp - cw, top = (getHeight() - ch) / 2f;
            canvas.save();
            canvas.translate(left, top);
            rect.set(0, 0, cw, ch);
            if (!clear || overApp) canvas.drawRoundRect(rect, r, r, under);
            canvas.drawRoundRect(rect, r, r, glass);
            // The fill is the capsule's own shape, slid down by what is missing and kept inside the capsule: its
            // top has the capsule's curve at every level. Full is the whole capsule, empty is nothing, and the
            // last of it is a lens that closes at the bottom.
            float shown = Math.max(0f, Math.min(1f, level));
            float line = ch * (1f - shown);
            boolean some = shown > 0.001f;
            if (some) {
                rect.set(0, line, cw, line + ch);
                slid.rewind();
                slid.addRoundRect(rect, r, r, Path.Direction.CW);
                canvas.save();
                canvas.clipPath(capsule);
                canvas.drawRoundRect(rect, r, r, fill);
                canvas.restore();
            }
            // No number: the fill says it. The icon is white on the glass and dark where the fill has risen behind
            // it, so it is drawn twice, cut along the fill's edge.
            Drawable mark = muted ? mutedIcon : icon, markDark = muted ? mutedIconDark : iconDark;
            int size = Math.round((clear ? 18 : 22) * dp), il = Math.round((cw - size) / 2f);
            int it = Math.round(ch - (clear ? 21 : 28) * dp - size / 2f);
            if (mark != null) {
                mark.setBounds(il, it, il + size, it + size);
                markDark.setBounds(il, it, il + size, it + size);
            }
            for (int pass = some ? 0 : 1; pass < 2; pass++) {
                boolean onFill = pass == 0;
                canvas.save();
                if (onFill) canvas.clipPath(slid);
                else if (some) canvas.clipOutPath(slid);
                if (mark != null) (onFill ? markDark : mark).draw(canvas);
                canvas.restore();
            }
            rect.set(dp / 2f, dp / 2f, cw - dp / 2f, ch - dp / 2f);
            canvas.drawRoundRect(rect, r, r, rim);
            canvas.restore();

            if (level != levelTo) postInvalidateOnAnimation();
        }

        /** The capsule's outline and glass for the kind now shown. */
        private void shape() {
            shaped = true;
            float cw = width(), ch = height();
            capsule.rewind();
            rect.set(0, 0, cw, ch);
            capsule.addRoundRect(rect, cw / 2f, cw / 2f, Path.Direction.CW);
            // The panels' and the dock's glass: white, fading downwards, with their rim.
            glass.setShader(new LinearGradient(0, 0, 0, ch, clear ? 0x33FFFFFF : 0x2BFFFFFF, clear ? 0x14FFFFFF : 0x0DFFFFFF,
                    Shader.TileMode.CLAMP));
            // Under the glass: nothing on Home, whose backdrop is dark already; a smoke over an app, so the figure
            // can be read on a bright picture; solid for the cover.
            under.setShader(clear ? null
                    : new LinearGradient(0, 0, 0, ch, 0xFF303034, 0xFF1A1A1D, Shader.TileMode.CLAMP));
            // With a shader the colour's alpha still applies: whole for the cover, or the slider shows through.
            under.setColor(clear ? 0x52000000 : 0xFF000000);
            rim.setColor(clear ? 0x52FFFFFF : 0x47FFFFFF);
        }
    }
}
