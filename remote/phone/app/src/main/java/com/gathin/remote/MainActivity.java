package com.gathin.remote;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The remote: the Shield's buttons as glass on the launcher's flowing backdrop. Top to bottom: state, keyboard
 * and power; the Shield's apps; the swipe pad; Now Playing (only while something plays; under the apps on a wide
 * screen); back, home, app switcher; rewind, play, forward; the volume capsule. The phone's own volume keys change
 * the Shield's volume while this is open. While something plays the backdrop takes the colours of its cover.
 *
 * The connection belongs to LinkService, which keeps it while the remote is closed; this screen binds to it while
 * it is visible, and the link then runs at full pace. It also opens over the lock screen (from the media card, or
 * when the phone locks with it open); only typing asks to unlock.
 */
public class MainActivity extends Activity implements LinkService.Watcher {
    /** When this screen last came up (uptime), and whether it is up now: the remote tile checks its launch by it. */
    static long startedAt;
    static boolean started;

    /** The service holding the link, while bound (from onStart to onStop). */
    private LinkService remote;
    private boolean binding;
    private final ServiceConnection bound = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            attach(((LinkService.Local) binder).service());
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            remote = null;
            state("off");
        }
    };
    private float dp;
    private TextView state;
    private View dot;
    private LinearLayout setup, controls;
    private ViewGroup apps;
    private boolean wideTiles;
    private float tileWidth;
    private TextView setupText;
    private EditText codeField, typeField;
    /**
     * Holds the typing field and opens out around it (the field keeps its full height inside, as Android lets no
     * view without a size take the focus the keyboard needs); the field comes in from under the top row.
     */
    private FrameLayout typeBox;
    private Volume volume;
    private String typed = "";
    private boolean typingReset;
    /** The Shield's apps as shown (name, picture, banner?), kept so the row can be built again. */
    private final List<Object[]> tiles = new ArrayList<>();
    private String lastState = "off";
    private static final int[] HOME_COLOURS = {0xFF3A5BFF, 0xFFB14CFF};
    private FlowView flow;
    private int[] palette = HOME_COLOURS;
    private String front = "";
    /** The app Home's focus is on, as the Shield last said; it colours the backdrop while Home is in front. */
    private String focus = "";
    private boolean entered;
    private FrameLayout root;
    /** The controls the phone's keyboard lies over while typing: dimmed then, so the screen reads as typing. */
    private View[] covered = new View[0];
    /** The Shield answered "no injector": connected, but its keys do not reach the TV until it says "ready". */
    private boolean notReady;
    /** A new code is being typed: the refusal of the last one is not shown any more. */
    private boolean codeStarted;
    private boolean imeShown;
    private long typingSince;
    /** A word in the state line (hint) until then (uptime), and what tapping the line does meanwhile (or null). */
    private String hintText;
    private long hintUntil;
    private Runnable hintTap;
    /** Typing: the field is open (or opening) and what is typed in it goes to the TV. */
    private boolean typingOn;
    /**
     * How far the typing field is open, 0 to 1: its height and gap and its fade go by this, so the rows below it
     * glide down (and back) as one with the keyboard. The dimming of the controls it covers has its own motion.
     */
    private float typingShown, typingTarget;
    /** Our own motion, where the keyboard gives none to follow (before Android 11, or one that does not move). */
    private ValueAnimator typingMove;
    /** Android 11 on: the keyboard's motion running now, and the one the field follows (WindowInsetsAnimation). */
    private Object imeMoving, following;
    private float followFrom, followBase;
    /** Waiting for the keyboard's motion to begin; if it does not within a moment, the field moves by itself. */
    private boolean waitingIme;
    private static final int FIELD = 50, FIELD_GAP = 8;
    private Playing playing;
    /** What plays on the TV, as the Shield said last ("np"), kept across a rebuild. Null: nothing. */
    private Playing.Track track;
    /** Its cover (LinkService fetches it) and the cover's colours (null: grey). */
    private Bitmap cover;
    private int[] coverColours;
    private static final String PAIR_HOW = "On the TV: Home → Launcher settings → Pair phone remote.\nEnter the code it shows.";
    private static final String PAIR_WRONG = "That code was not accepted.\nOpen pairing on the TV again and enter the new code.";

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        dp = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        // Over the lock screen without unlocking it: the remote is a remote, not a way into the phone.
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        LinkService.start(this);
        // The lock screen's media card is a notification: Android 13 on asks once for leave to show it.
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        build();
    }

    /** Folding or unfolding the phone, or turning it: the same remote, laid out for the screen now in use. */
    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // A finger still on a key lets go of it first, so its "u" goes out once from the old screen.
        release();
        int level = volume.level(), max = volume.max();
        boolean muted = volume.muted();
        boolean typing = typingOn;
        String text = typeField.getText().toString();
        build();
        volume.restore(level, max, muted);
        for (Object[] t : tiles) tile((String) t[0], (Bitmap) t[1], (Boolean) t[2]);
        state(lastState);
        if (typing) {
            // The same typing field, with what was typed, so the TV's text can still be corrected from here.
            typingReset = true;
            typeField.setText(text);
            typeField.setSelection(text.length());
            typingReset = false;
            typed = text;
            // Open at once, with no motion: the new screen's first frame already has the field and the dimming.
            openTyping(false);
        }
    }

    /**
     * Narrow (the cover screen, any phone): one column, the pad in the middle. Wide (the unfolded screen): the pad
     * fills the right half under the right thumb, the buttons stack on the left.
     */
    private void build() {
        boolean wide = getResources().getConfiguration().screenWidthDp >= 600;
        typed = "";
        imeShown = false;
        // A motion of the screen being replaced stops here; the new one starts closed (or open, see
        // onConfigurationChanged) without one.
        if (typingMove != null) typingMove.cancel();
        typingMove = null;
        main.removeCallbacks(imeLate);
        waitingIme = false;
        imeMoving = following = null;
        typingOn = false;
        typingShown = typingTarget = 0f;
        FrameLayout root = new FrameLayout(this);
        this.root = root;
        flow = new FlowView(this);
        flow.setPalette(palette);
        root.addView(flow, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            int side = px(20);
            column.setPadding(side, insets.getSystemWindowInsetTop() + px(10), side, insets.getSystemWindowInsetBottom() + px(18));
            if (Build.VERSION.SDK_INT >= 30) {
                // The keyboard closed by its own button or a swipe: close the typing field with it. A moment after
                // opening is left alone, as the keyboard may still be on its way (or coming back after a fold).
                boolean ime = insets.isVisible(WindowInsets.Type.ime());
                if (ime) imeShown = true;
                else if (imeShown) {
                    imeShown = false;
                    if (typingOn && SystemClock.uptimeMillis() - typingSince > 800) {
                        v.post(() -> closeTyping(true));
                    }
                }
            }
            return insets;
        });
        if (Build.VERSION.SDK_INT >= 30) followKeyboard(root);

        // State, keyboard, power.
        LinearLayout head = row();
        dot = new View(this);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(0x66FFFFFF);
        dot.setBackground(round);
        head.addView(dot, new LinearLayout.LayoutParams(px(8), px(8)));
        state = label("Shield", 17, 0xE6FFFFFF);
        state.setOnClickListener(v -> {
            Runnable tap = hintTap;
            if (tap != null && SystemClock.uptimeMillis() < hintUntil) tap.run();
        });
        LinearLayout.LayoutParams stretch = new LinearLayout.LayoutParams(0, -2, 1);
        stretch.leftMargin = px(10);
        head.addView(state, stretch);
        head.addView(button(Glass.SETTINGS, 46, () -> send("settings")));
        View keys = button(Glass.KEYBOARD, 46, this::toggleTyping);
        ((LinearLayout.LayoutParams) keys.getLayoutParams()).leftMargin = px(12);
        head.addView(keys);
        View power = button(Glass.POWER, 46, () -> send("p 26"));
        ((LinearLayout.LayoutParams) power.getLayoutParams()).leftMargin = px(12);
        head.addView(power);
        column.addView(head, new LinearLayout.LayoutParams(-1, px(52)));

        typeField = field("Type on the TV", true);
        typeField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        typeField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        typeField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String now = s.toString();
                if (typingReset) {
                    typed = now;
                    return;
                }
                if (searchByLink || (inYouTube() && !typable(now))) {
                    // Letters no key can type (YouTube takes only English keys): the whole text goes by the app's
                    // search link, a moment after the last letter. Once begun, the field stays in this way, as
                    // the TV's own field no longer holds what the keys typed.
                    searchByLink = true;
                    typed = now;
                    main.removeCallbacks(findLater);
                    main.postDelayed(findLater, 400);
                    return;
                }
                // Elsewhere such letters cannot reach the TV at all: they are left out on both sides, and said so.
                String plain = plain(now);
                if (plain.length() != now.length()) hint("English letters only in this app");
                sendTyped(typed, plain);
                typed = plain;
            }
        });
        typeField.setOnEditorActionListener((v, action, event) -> {
            String text = typeField.getText().toString();
            main.removeCallbacks(findLater);
            // In YouTube, Enter would press whatever key of its own keyboard is lit (the microphone, often):
            // the search itself is asked for instead.
            if (inYouTube() && !text.trim().isEmpty()) find(text);
            else send("p 66");
            closeTyping(false);
            return true;
        });
        // Closed: no height and no gap (typingAt opens it).
        typeBox = new FrameLayout(this);
        typeBox.setVisibility(View.GONE);
        typeBox.addView(typeField, new FrameLayout.LayoutParams(-1, px(FIELD), Gravity.BOTTOM));
        column.addView(typeBox, margin(new LinearLayout.LayoutParams(-1, 0), 0));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        if (wide) {
            controls = new LinearLayout(this);
            controls.addView(side, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            controls = side;
        }
        column.addView(controls, new LinearLayout.LayoutParams(-1, 0, 1));

        // The Shield's apps: a row to swipe through on the narrow screen, a grid beside the pad on the wide one.
        wideTiles = wide;
        if (wide) {
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(2);
            apps = grid;
            float sideWidth = (getResources().getConfiguration().screenWidthDp - 40 - 22) / 2.1f;
            tileWidth = (sideWidth - 10) / 2f;
            ScrollView down = new ScrollView(this);
            down.setVerticalScrollBarEnabled(false);
            down.setFocusable(false);
            down.setDefaultFocusHighlightEnabled(false);
            down.setOverScrollMode(View.OVER_SCROLL_NEVER);
            softEdges(down, false);
            down.addView(apps);
            side.addView(down, margin(new LinearLayout.LayoutParams(-1, 0, 1), 10));
            side.addView(nowPlaying(), new LinearLayout.LayoutParams(-1, 0));
        } else {
            HorizontalScrollView scroll = new HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            scroll.setFocusable(false);
            scroll.setDefaultFocusHighlightEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
            softEdges(scroll, true);
            apps = new LinearLayout(this);
            scroll.addView(apps);
            // Three banners fill the row exactly; the rest are a swipe away.
            tileWidth = (getResources().getConfiguration().screenWidthDp - 40 - 20) / 3f;
            side.addView(scroll, margin(new LinearLayout.LayoutParams(-1, px(tileWidth * 9 / 16)), 10));
        }

        Pad pad = new Pad(this, new Pad.Moves() {
            @Override
            public void step(int key) {
                send("p " + key);
            }

            @Override
            public void okDown() {
                send("d 23");
            }

            @Override
            public void okUp() {
                send("u 23");
            }
        });
        if (wide) {
            LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 1.1f);
            right.leftMargin = px(22);
            right.topMargin = px(10);
            controls.addView(pad, right);
        } else {
            side.addView(pad, margin(new LinearLayout.LayoutParams(-1, 0, 1), 16));
            // Under the pad, over the buttons: as it opens the pad gives up the room, the buttons stay put.
            side.addView(nowPlaying(), new LinearLayout.LayoutParams(-1, 0));
        }

        LinearLayout nav = row();
        nav.addView(key(Glass.BACK, 4), even());
        nav.addView(key(Glass.HOME, 3), even());
        nav.addView(key(Glass.RECENTS, 187), even());
        side.addView(nav, margin(new LinearLayout.LayoutParams(-1, px(wide ? 76 : 66)), 16));

        LinearLayout media = row();
        media.addView(key(Glass.REWIND, 89), even());
        media.addView(key(Glass.PLAY, 85), even());
        media.addView(key(Glass.FORWARD, 90), even());
        side.addView(media, margin(new LinearLayout.LayoutParams(-1, px(wide ? 76 : 66)), 12));

        volume = new Volume(this, level -> send("vol " + level));
        side.addView(volume, margin(new LinearLayout.LayoutParams(-1, px(40)), 20));
        // The typing field and the apps stay clear above the keyboard; everything from the pad down is under it.
        covered = wide ? new View[]{playing, nav, media, volume} : new View[]{pad, playing, nav, media, volume};

        // Finding the Shield, and the pairing code.
        setup = new LinearLayout(this);
        setup.setOrientation(LinearLayout.VERTICAL);
        // High on the screen, not in the middle: the keyboard for the code covers up to half of it, and the
        // layout is not pushed up for it (adjustNothing).
        setup.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        setup.setPadding(0, px(40), 0, 0);
        setup.setVisibility(View.GONE);
        setupText = label("", 17, 0xE6FFFFFF);
        setupText.setGravity(Gravity.CENTER);
        setup.addView(setupText, new LinearLayout.LayoutParams(-1, -2));
        codeField = field("Code", false);
        codeField.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeField.setGravity(Gravity.CENTER);
        codeField.setTextSize(30);
        codeField.setLetterSpacing(0.2f);
        codeField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.length() > 0 && !codeStarted) {
                    // A new code is on its way: the refusal of the last one has been read.
                    codeStarted = true;
                    if (lastState.startsWith("pair")) setupText.setText(PAIR_HOW);
                }
                if (s.length() == 6) {
                    codeStarted = false;
                    if (remote != null) remote.pair(s.toString());
                    s.clear();
                    setupText.setText("Pairing…");
                }
            }
        });
        // Over the lock screen the keyboard may be held back: a tap on the field then asks to unlock first.
        codeField.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && locked()) {
                unlocked(() -> {
                    codeField.requestFocus();
                    getSystemService(InputMethodManager.class).showSoftInput(codeField, 0);
                });
            }
            return false;
        });
        setup.addView(codeField, margin(new LinearLayout.LayoutParams(px(220), px(64)), 22));
        column.addView(setup, new LinearLayout.LayoutParams(-1, 0, 1));

        setContentView(root);
        root.requestApplyInsets();
        playing.restore(track, cover);
        if (!entered) {
            // Opening the app: the top slides down and the controls rise, fading in, as Home's bars do.
            entered = true;
            head.setAlpha(0f);
            head.setTranslationY(-px(40));
            head.animate().alpha(1f).translationY(0f).setDuration(520).setInterpolator(new DecelerateInterpolator(1.6f));
            controls.setTranslationY(px(70));
            controls.animate().translationY(0f).setDuration(560).setInterpolator(new DecelerateInterpolator(1.6f));
            root.setAlpha(0f);
            root.animate().alpha(1f).setDuration(420);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        startedAt = SystemClock.uptimeMillis();
        started = true;
        // Opened from the remote tile over the lock screen: the notification that opened it has done its part.
        getSystemService(NotificationManager.class).cancel(Tiles.OPENING);
        // Started as well as bound, so the link stays once this screen has gone.
        LinkService.start(this);
        binding = bindService(new Intent(this, LinkService.class), bound, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        // Held keys go up while the line is still open; the line itself stays with the service.
        release();
        if (remote != null) remote.unwatch(this);
        remote = null;
        if (binding) unbindService(bound);
        binding = false;
        started = false;
        super.onStop();
    }

    /**
     * Bound: the screen takes over the service's state, with the apps, what plays and the volume as they are,
     * without motion.
     */
    private void attach(LinkService service) {
        remote = service;
        service.watch(this);
        front = service.front();
        focus = service.focus();
        int[] v = service.volume();
        if (v != null) volume.restore(v[0], v[1], v[2] == 1);
        apps(service.apps());
        nowPlaying(service.track(), service.cover(), false);
        lastState = "off";
        state(service.state());
        notReady = service.notReady();
        header();
        // Tiles, widgets and the lock screen's card need the app left to run in the background (the battery
        // exemption): without it they stop working, silently. Said here, with the way to it.
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null && !power.isIgnoringBatteryOptimizations(getPackageName())) {
            hint("Tap: battery → Unrestricted", 6000, () -> unlocked(this::batterySettings));
        }
    }

    /** The app's page in the phone's settings, where its battery use is set to Unrestricted. */
    private void batterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        } catch (ActivityNotFoundException none) {
            // no such page on this phone
        }
    }

    private void send(String line) {
        LinkService r = remote;
        if (r != null) r.send(line);
    }

    /** Ends every touch in progress as cancelled: held keys send their "u" once and every button shows released. */
    private void release() {
        if (root == null) return;
        long now = SystemClock.uptimeMillis();
        MotionEvent cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0, 0, 0);
        root.dispatchTouchEvent(cancel);
        cancel.recycle();
    }

    @Override
    public void state(String s) {
        boolean was = lastState.equals("on");
        lastState = s;
        boolean on = s.equals("on");
        // The line dropped: the Shield lets go of this phone's held keys itself; here they are shown released.
        if (was && !on) {
            release();
            // Nothing is known to play until the Shield says so again (it does right after the next "ok").
            track = null;
            setCover(null, true);
            playing.show(null, true);
            colour();
        }
        if (on && !was) notReady = false;
        if (on && codeField.hasFocus()) {
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(codeField.getWindowToken(), 0);
            codeField.clearFocus();
        }
        header();
        boolean pairing = s.startsWith("pair"), finding = s.equals("finding");
        setup.setVisibility(pairing || finding ? View.VISIBLE : View.GONE);
        controls.setVisibility(pairing || finding ? View.GONE : View.VISIBLE);
        codeField.setVisibility(pairing ? View.VISIBLE : View.GONE);
        if (finding) setupText.setText("Looking for the Shield on this Wi-Fi…");
        if (pairing) {
            // The refusal stays until a new code is being typed; the link says "pair-wrong" again while it waits.
            setupText.setText(s.equals("pair-wrong") && !codeStarted ? PAIR_WRONG : PAIR_HOW);
            if (!codeField.hasFocus() && !locked()) codeField.requestFocus();
        }
    }

    /** The dot and the words at the top: green only while connected and the Shield's keys reach the TV. */
    private void header() {
        String s = lastState;
        boolean on = s.equals("on"), ready = on && !notReady;
        ((GradientDrawable) dot.getBackground()).setColor(ready ? 0xFF7CFFB2 : on ? 0xFFFFC46B : 0x66FFFFFF);
        if (SystemClock.uptimeMillis() < hintUntil) state.setText(hintText);   // a hint stays its time
        else state.setText(ready ? "Shield" : on ? "Shield not ready" : s.equals("finding") ? "Looking for the Shield…"
                : s.startsWith("pair") ? "Not paired" : "Reconnecting…");
        controls.setAlpha(ready ? 1f : 0.45f);
    }

    @Override
    public void line(String line) {
        String[] w = line.split(" ", 3);
        try {
            if (line.equals("no injector")) {
                notReady = true;
                header();
            } else if (line.equals("ready")) {
                notReady = false;
                header();
            } else if (w[0].equals("vol")) {
                String[] v = line.split(" ");
                volume.report(Integer.parseInt(v[1]), Integer.parseInt(v[2]), v[3].equals("1"));
            } else if (w[0].equals("front")) {
                front = w[1];
                colour();
            } else if (w[0].equals("focus")) {
                focus = w[1];
                colour();
            }
        } catch (RuntimeException odd) {
            // a line this version does not know
        }
    }

    /**
     * The Shield's apps from LinkService, which fetches and keeps them: the row keeps the tiles that stay the same
     * from the start, so pictures arriving one by one are added at the end, as before, and nothing blinks.
     */
    @Override
    public void apps(List<LinkService.App> list) {
        int same = 0;
        while (same < tiles.size() && same < list.size() && tiles.get(same)[0].equals(list.get(same).pkg)
                && tiles.get(same)[1] == list.get(same).picture) same++;
        if (same == tiles.size() && same == list.size()) return;
        while (tiles.size() > same) {
            tiles.remove(tiles.size() - 1);
            apps.removeViewAt(apps.getChildCount() - 1);
        }
        for (int i = same; i < list.size(); i++) {
            LinkService.App a = list.get(i);
            tiles.add(new Object[]{a.pkg, a.picture, a.banner});
            tile(a.pkg, a.picture, a.banner);
        }
        colour();
    }

    private void tile(String name, Bitmap picture, boolean banner) {
        ImageView tile = new ImageView(this);
        tile.setImageBitmap(picture);
        tile.setScaleType(ImageView.ScaleType.CENTER_CROP);
        tile.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 14 * dp);
            }
        });
        tile.setClipToOutline(true);
        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(70).withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(180));
            send("app " + name);
            front = name;
            colour();
        });
        ViewGroup.MarginLayoutParams p;
        if (wideTiles) {
            // Every cell is a banner's shape; an app with only a square icon sits in the middle of a glass cell.
            p = new GridLayout.LayoutParams();
            p.width = px(tileWidth);
            p.height = px(tileWidth * 9 / 16);
            p.bottomMargin = px(10);
            if (!banner) {
                tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.setPadding(0, px(8), 0, px(8));
                tile.setBackgroundColor(0x24FFFFFF);
            }
        } else {
            p = new LinearLayout.LayoutParams(px(tileWidth), px(tileWidth * 9 / 16));
            if (!banner) {
                tile.setScaleType(ImageView.ScaleType.FIT_CENTER);
                tile.setBackgroundColor(0x24FFFFFF);
            }
        }
        p.rightMargin = px(10);
        apps.addView(tile, p);
    }

    /**
     * Where the apps run on past the row's end they are cut in a tile's own round shape and fade out, instead of
     * ending in a straight edge.
     */
    private void softEdges(View scroller, boolean sideways) {
        scroller.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 14 * dp);
            }
        });
        scroller.setClipToOutline(true);
        scroller.setHorizontalFadingEdgeEnabled(sideways);
        scroller.setVerticalFadingEdgeEnabled(!sideways);
        scroller.setFadingEdgeLength(px(22));
    }

    /**
     * The backdrop flows to the colours of the app in front on the TV, or on Home of the app its focus is on; while
     * something plays, to its cover's (FlowView fades from one to the other).
     */
    private void colour() {
        int[] next = HOME_COLOURS;
        String shown = HOME.equals(front) ? focus : front;
        for (Object[] t : tiles) if (t[0].equals(shown)) next = Palette.of((Bitmap) t[1]);
        if (track != null && coverColours != null) next = coverColours;
        palette = next;
        flow.setPalette(next);
    }

    /**
     * The Now Playing strip; its play/pause is the remote's Play key (85), its line and its 10 s buttons ask the
     * Shield to seek. LinkService shows each at once, here and on the lock screen's card alike.
     */
    private Playing nowPlaying() {
        playing = new Playing(this, new Playing.Controls() {
            @Override
            public void toggle() {
                if (remote != null) remote.toggle();
            }

            @Override
            public void seek(long ms) {
                if (remote != null) remote.seek(ms);
            }

            @Override
            public long skip(long by) {
                return remote == null ? -1 : remote.skipOrKey(by);
            }
        });
        return playing;
    }

    /** What plays, from LinkService: the strip opens, changes or folds away; a new cover fades in. */
    @Override
    public void nowPlaying(Playing.Track t, Bitmap picture) {
        nowPlaying(t, picture, true);
    }

    private void nowPlaying(Playing.Track t, Bitmap picture, boolean animate) {
        track = t;
        setCover(picture, animate);
        playing.show(t, animate);
        colour();
    }

    private void setCover(Bitmap picture, boolean animate) {
        if (picture != cover) {
            cover = picture;
            coverColours = picture == null ? null : Palette.vivid(picture);
        }
        playing.cover(picture, animate);
    }

    private static final String YOUTUBE = "com.google.android.youtube.tv";
    private static final String HOME = "com.gathin.tvhome";
    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean searchByLink;
    private final Runnable findLater = () -> {
        if (typeField != null && typingOn) find(typeField.getText().toString());
    };
    private final Runnable hintGone = () -> {
        hintUntil = 0;
        hintTap = null;
        state(lastState);
    };

    private boolean inYouTube() {
        return YOUTUBE.equals(front);
    }

    private void find(String text) {
        if (text.trim().isEmpty()) return;
        send("find " + Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
    }

    /** Whether every letter is one a key press can type on the TV. */
    private static boolean typable(String text) {
        return plain(text).length() == text.length();
    }

    private static String plain(String text) {
        KeyCharacterMap keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        StringBuilder kept = new StringBuilder();
        char[] one = new char[1];
        for (int i = 0; i < text.length(); i++) {
            one[0] = text.charAt(i);
            if (!Character.isSurrogate(one[0]) && keys.getEvents(one) != null) kept.append(one[0]);
        }
        return kept.toString();
    }

    /** A word in the place of the state line for a moment. */
    private void hint(String text) {
        hint(text, 2500, null);
    }

    /** The same for ms; a tap on it meanwhile runs tap. The link's state changes do not cut it short. */
    private void hint(String text, long ms, Runnable tap) {
        hintText = text;
        hintUntil = SystemClock.uptimeMillis() + ms;
        hintTap = tap;
        state.setText(text);
        main.removeCallbacks(hintGone);
        main.postDelayed(hintGone, ms);
    }

    /** What changed in the field goes to the TV: deletions as Delete presses, the new end as text. */
    private void sendTyped(String before, String now) {
        int same = 0;
        while (same < before.length() && same < now.length() && before.charAt(same) == now.charAt(same)) same++;
        for (int i = before.length(); i > same; i--) send("p 67");
        if (now.length() > same) {
            send("t " + Base64.encodeToString(now.substring(same).getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
        }
    }

    private void toggleTyping() {
        if (typingOn) {
            closeTyping(false);
            return;
        }
        // Over the lock screen the phone is unlocked first (it asks for the PIN, face or print), as typing there
        // may be held back; the remote itself stays over the lock screen without that.
        unlocked(() -> {
            if (typingOn) return;
            typingReset = true;
            typeField.setText("");
            typingReset = false;
            searchByLink = false;
            openTyping(true);
        });
    }

    private boolean locked() {
        KeyguardManager keys = getSystemService(KeyguardManager.class);
        return keys != null && keys.isKeyguardLocked();
    }

    /** Runs it now, or once the person has unlocked the phone; a hint if they did not. */
    private void unlocked(Runnable then) {
        if (!locked()) {
            then.run();
            return;
        }
        getSystemService(KeyguardManager.class).requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                if (!isFinishing()) then.run();
            }

            @Override
            public void onDismissCancelled() {
                hint("Unlock the phone to type");
            }

            @Override
            public void onDismissError() {
                hint("Unlock the phone to type");
            }
        });
    }

    /**
     * The typing field at the top with the keyboard under it; the controls the keyboard covers are dimmed. The
     * field opens out with the keyboard's own motion, pushing the rows under it down as it grows.
     */
    private void openTyping(boolean animate) {
        typingOn = true;
        typingSince = SystemClock.uptimeMillis();
        typeField.setHint("Type on the TV");
        if (animate) {
            // Shown (at no height yet) and laid out before the focus is asked for, which a view that is not
            // there would not take.
            typingAt(typingShown);
            dim(true, true);
            typingTo(1f, Build.VERSION.SDK_INT >= 30 && !imeVisible());
        } else {
            // Right after a rebuild, which left no motion running.
            typingTarget = 1f;
            typingAt(1f);
            dim(true, false);
        }
        // After a rebuild the new field is not attached yet: ask for focus and the keyboard once it is.
        EditText field = typeField;
        field.post(() -> {
            if (field != typeField || !typingOn) return;
            field.requestFocus();
            getSystemService(InputMethodManager.class).showSoftInput(field, 0);
        });
    }

    /** @param imeGone the keyboard already went by itself (its own button, a swipe): nothing to wait for. */
    private void closeTyping(boolean imeGone) {
        if (!typingOn) return;
        typingOn = false;
        // What was typed stays in the field while it folds away (typingAt clears it once closed); no hint shows
        // through meanwhile.
        typeField.setHint(null);
        boolean expect = !imeGone && Build.VERSION.SDK_INT >= 30 && imeVisible();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(typeField.getWindowToken(), 0);
        typeField.clearFocus();
        dim(false, true);
        typingTo(0f, expect);
    }

    /**
     * Opens (1) or closes (0) the field from where it is now. With a keyboard motion coming (expectIme), the
     * field waits for it and follows it; one running already (the keyboard went by itself) is followed from where
     * it is; otherwise, and if the keyboard has not started moving within 150 ms, the field glides by itself. The
     * dimming does not wait: it has its own motion from the tap (dim).
     */
    private void typingTo(float to, boolean expectIme) {
        typingTarget = to;
        main.removeCallbacks(imeLate);
        waitingIme = false;
        following = null;
        if (typingMove != null) typingMove.cancel();
        typingMove = null;
        if (typingShown == to) {
            typingAt(to);
        } else if (expectIme) {
            waitingIme = true;
            main.postDelayed(imeLate, 150);
        } else if (imeMoving != null && Build.VERSION.SDK_INT >= 30) {
            follow((WindowInsetsAnimation) imeMoving);
        } else {
            glide();
        }
    }

    private final Runnable imeLate = () -> {
        waitingIme = false;
        glide();
    };

    /** Our own motion to the target: about a quarter of a second, slowing to a stop, as the keyboard moves. */
    private void glide() {
        float from = typingShown, to = typingTarget;
        ValueAnimator a = ValueAnimator.ofFloat(from, to);
        a.setDuration(Math.max(120, Math.round(250 * Math.abs(to - from))));
        a.setInterpolator(new DecelerateInterpolator(1.5f));
        a.addUpdateListener(v -> typingAt((float) v.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (typingMove == animation) typingMove = null;
            }
        });
        typingMove = a;
        a.start();
    }

    /** Android 11 on: the field moves with the keyboard, frame by frame, on the keyboard's own curve. */
    @TargetApi(30)
    private void followKeyboard(View root) {
        root.setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
                WindowInsetsAnimation.Callback.DISPATCH_MODE_STOP) {
            @Override
            public WindowInsetsAnimation.Bounds onStart(WindowInsetsAnimation animation,
                                                                     WindowInsetsAnimation.Bounds bounds) {
                if ((animation.getTypeMask() & WindowInsets.Type.ime()) != 0) {
                    imeMoving = animation;
                    if (waitingIme) {
                        waitingIme = false;
                        main.removeCallbacks(imeLate);
                        follow(animation);
                    }
                }
                return bounds;
            }

            @Override
            public WindowInsets onProgress(WindowInsets insets,
                                                        List<WindowInsetsAnimation> running) {
                for (WindowInsetsAnimation a : running) {
                    if (a != following) continue;
                    float p = followBase >= 1f ? 1f : (a.getInterpolatedFraction() - followBase) / (1f - followBase);
                    typingAt(followFrom + (typingTarget - followFrom) * Math.max(0f, Math.min(1f, p)));
                }
                return insets;
            }

            @Override
            public void onEnd(WindowInsetsAnimation animation) {
                if (animation == imeMoving) imeMoving = null;
                if (animation == following) {
                    following = null;
                    // Reversed by a tap inside this motion, the field has not got there: it glides the rest.
                    if (typingShown != typingTarget) glide();
                    else typingAt(typingTarget);
                }
            }
        });
    }

    /** From where the field is now to the target, over what is left of this keyboard motion. */
    @TargetApi(30)
    private void follow(WindowInsetsAnimation animation) {
        following = animation;
        followFrom = typingShown;
        followBase = animation.getInterpolatedFraction();
    }

    @TargetApi(30)
    private boolean imeVisible() {
        WindowInsets insets = root == null ? null : root.getRootWindowInsets();
        return insets != null && insets.isVisible(WindowInsets.Type.ime());
    }

    /**
     * The controls the keyboard covers, dimmed while typing: on a short motion of their own from the tap, so the
     * keyboard button answers at once; only the field's height follows the keyboard.
     */
    private void dim(boolean on, boolean animate) {
        float to = on ? 0.35f : 1f;
        for (View v : covered) {
            v.animate().cancel();
            if (animate) {
                v.animate().alpha(to).setDuration(on ? 200 : 260).setInterpolator(new DecelerateInterpolator(1.5f));
            } else {
                v.setAlpha(to);
            }
        }
    }

    /** The field this far open (0 to 1). */
    private void typingAt(float f) {
        typingShown = f;
        LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) typeBox.getLayoutParams();
        int height = Math.round(px(FIELD) * f), gap = Math.round(px(FIELD_GAP) * f);
        if (p.height != height || p.topMargin != gap) {
            p.height = height;
            p.topMargin = gap;
            typeBox.setLayoutParams(p);
        }
        typeBox.setAlpha(f);
        typeBox.setVisibility(typingOn || f > 0f ? View.VISIBLE : View.GONE);
        if (f == 0f && !typingOn && typeField.length() > 0) {
            typingReset = true;
            typeField.setText("");
            typingReset = false;
        }
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            // From the level shown, which the Shield's reports of its own walk do not pull back for a moment.
            send("vol " + volume.nudge(code == KeyEvent.KEYCODE_VOLUME_UP ? 1 : -1));
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override
    public boolean onKeyUp(int code, KeyEvent event) {
        return code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || super.onKeyUp(code, event);
    }

    private int px(float d) {
        return Math.round(d * dp);
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        return r;
    }

    private LinearLayout.LayoutParams margin(LinearLayout.LayoutParams p, int top) {
        p.topMargin = px(top);
        p.gravity = Gravity.CENTER_HORIZONTAL;
        return p;
    }

    private LinearLayout.LayoutParams even() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        p.leftMargin = p.rightMargin = px(7);
        return p;
    }

    private TextView label(String s, int sp, int colour) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextSize(sp);
        v.setTextColor(colour);
        v.setLineSpacing(px(4), 1f);
        return v;
    }

    private EditText field(String hint, boolean typing) {
        EditText e = new EditText(this) {
            @Override
            public boolean onKeyPreIme(int code, KeyEvent event) {
                // Back while typing closes the typing field with the keyboard, and the dimmed controls come back.
                if (typing && code == KeyEvent.KEYCODE_BACK && typingOn) {
                    if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) closeTyping(false);
                    return true;
                }
                return super.onKeyPreIme(code, event);
            }
        };
        e.setHint(hint);
        e.setHintTextColor(0x80FFFFFF);
        e.setTextColor(Color.WHITE);
        e.setSingleLine(true);
        e.setPadding(px(20), 0, px(20), 0);
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x2BFFFFFF, 0x12FFFFFF});
        glass.setCornerRadius(px(25));
        glass.setStroke(px(1), 0x38FFFFFF);
        e.setBackground(glass);
        return e;
    }

    /** A key of the Shield's remote: held down for as long as the finger is, repeating as the real one does. */
    private Glass key(int sign, int code) {
        return new Glass(this).sign(sign, new Glass.Keys() {
            @Override
            public void down() {
                send("d " + code);
            }

            @Override
            public void again(int count) {
                send("r " + code + " " + count);
            }

            @Override
            public void up() {
                send("u " + code);
            }
        });
    }

    private View button(int sign, int size, Runnable tap) {
        Glass g = new Glass(this).tap(sign, tap);
        g.setLayoutParams(new LinearLayout.LayoutParams(px(size), px(size)));
        return g;
    }
}
