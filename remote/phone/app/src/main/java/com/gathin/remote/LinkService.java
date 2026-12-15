package com.gathin.remote;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.VolumeProvider;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.net.Uri;
import android.os.SystemClock;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Base64;

import java.io.File;
import java.io.FileOutputStream;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/**
 * The link to the Shield, kept by a service so that it outlives the remote's screen: the screen, the lock screen's
 * media card (and later the tiles and widgets) all show the same connection and the same state, and press through
 * it.
 *
 * When it runs. Always while the remote is on screen (it then finds and pairs as it always did). Otherwise only
 * while the phone is on the Wi-Fi where the Shield was last reached (that Shield's address lies in the Wi-Fi's own
 * network; no location permission needed for a network name), and then quietly: only that Shield, at growing
 * intervals, with a slow keep-alive ("slow": a ping about every 40 s). With the screen off and nothing on the lock
 * screen, a line that drops is not made again until the screen comes on. Started at boot, when the app is updated,
 * when a Wi-Fi network comes up (a network request kept by the system for this app) and by the remote; it asks to be
 * started again if the system ends it.
 *
 * The lock screen's media card. While the TV plays or holds something paused, a media session of this app carries
 * it: title, artist, length, cover, the position with its speed (so the system draws a live line), play/pause, 10 s
 * back and forward beside it, previous and next, a line to drag where the app on the TV lets the phone seek, and the
 * phone's volume keys set the Shield's volume. Its notification is then this service's foreground notification. It
 * goes about a minute after the TV stops, after 10 minutes of pause, and when the link has been down for 20 s;
 * after a reconnect the Shield's first word replaces what it showed, or it goes.
 *
 * Presses from outside the remote (the quick settings tiles, the home screen widgets; press()) go through here too:
 * at once on a line that is up and answering, else held while the link is made or checked, for up to 3 s, then sent
 * or given up with a buzz and a word on the tiles and widgets. The Shield's apps (their order and pictures) are kept
 * here and on disk, for the remote's row and the apps widget alike.
 *
 * Everything here runs on the main thread; the link does its network work on its own threads.
 */
public class LinkService extends Service implements Link.Listener {
    /** The remote's screen: the link's state, the lines it shows itself, what plays, the apps. Main thread. */
    interface Watcher extends Link.Listener {
        /** What plays (null: nothing, or the link is down) and the cover to show with it (null: none yet). */
        void nowPlaying(Playing.Track track, Bitmap cover);

        /** The Shield's Home apps in Home's order, those with a picture so far. */
        void apps(List<App> apps);
    }

    /** A tile while the quick settings panel shows it: told that something it shows may have changed. */
    interface Follower {
        void changed();
    }

    /** One of the Shield's Home apps, for the remote's row and the apps widget. */
    static final class App {
        final String pkg, label;
        final Bitmap picture;
        /** A TV banner (16:9); else a square icon. */
        final boolean banner;

        App(String pkg, String label, Bitmap picture, boolean banner) {
            this.pkg = pkg;
            this.label = label;
            this.picture = picture;
            this.banner = banner;
        }
    }

    /** Commands, for the card's buttons on older Android: start this service with one. */
    static final String TOGGLE = "com.gathin.remote.TOGGLE", BACK10 = "com.gathin.remote.BACK10",
            FORWARD10 = "com.gathin.remote.FORWARD10", PREVIOUS = "com.gathin.remote.PREVIOUS",
            NEXT = "com.gathin.remote.NEXT", DISMISSED = "com.gathin.remote.DISMISSED";
    /** A widget's press: start this service with it, the press in the data (press()); TICK false: no tick. */
    static final String PRESS = "com.gathin.remote.PRESS", TICK = "tick";
    /**
     * What a press may be: a key, an app of the Shield's Home, play/pause, 10 s back or forward (where the TV's
     * app does not let the phone seek: its rewind or fast-forward key).
     */
    private static final Pattern PRESSES = Pattern.compile("p \\d{1,3}|app [A-Za-z0-9_.]{1,200}|toggle|back10|forward10|seek \\d{1,10}");
    /** A package name as it may be a file name here (no path in it). */
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.]{0,199}");
    /** The power key, as the remote's own power button presses it. */
    static final String POWER = "p 26";
    /** A press waits this long for the link; the word that it failed stays this long on tiles and widgets. */
    private static final long PRESS_WAIT_MS = 3000, FAIL_SHOW_MS = 2500;
    /** Once more for held presses when the line was found dead inside the wait and is being made again. */
    private static final long PRESS_EXTRA_MS = 1500;
    /** After a press the link stays fast and awake this long, for the next one. */
    private static final long BUSY_MS = 30000;
    /** A line the Shield answered on within this long is taken as up; an older one is checked first. */
    private static final long FRESH_MS = 6000;
    /** How long a power press shows its result before the Shield confirms it ("awake"). */
    private static final long AWAKE_GUESS_MS = 5000;
    /** Pictures of the Shield's apps are all fetched again after this long (a banner changed by an update). */
    private static final long ICONS_STALE_MS = 7L * 24 * 3600 * 1000;
    /** Apps of this set-up that the remote does not list. */
    private static final List<String> HIDDEN = Arrays.asList("com.gathin.tvhome", "com.gathin.btconnect", "com.gathin.netmenu");

    /** The running service, for the widgets' providers (main thread); null while it is not running. */
    static LinkService current;

    /** How long the card stays after the TV stopped ("np none"), paused, and with the link down. */
    static final long CARD_AFTER_STOP_MS = 60000, CARD_PAUSED_MS = 10 * 60000, CARD_LINK_DOWN_MS = 20000;
    /** The Shield says what plays right after "ok": without a word by then, what the card shows is from before. */
    private static final long FIRST_NP_MS = 3000;
    /** A new cover is waited for this long before the card changes, so title and picture change as one. */
    private static final long ART_WAIT_MS = 1500;
    /** Taps of 10 s in a row are sent as one seek once they pause for this long. */
    private static final long SKIP_SETTLE_MS = 250;
    /** Play/pause pressed here shows at once; without the Shield's word by then, it goes back. */
    private static final long TOGGLE_BACK_MS = 2500;
    /**
     * A seek from here holds its place against the Shield's reports this long (the helper reports afresh 2 s after
     * the last seek, SEEK_REPORT_MS), unless one comes within SEEK_NEAR_MS of it; the last report held then counts.
     */
    private static final long SEEK_HOLD_MS = 2600, SEEK_NEAR_MS = 2000;
    /** The card's volume: the Shield's reports are the steps of its walk to a level set here; they wait this long. */
    private static final long KNOB_SETTLE_MS = 1000;
    /** The media keys of the TV for previous and next. */
    private static final int KEY_PREVIOUS = 88, KEY_NEXT = 87, KEY_PLAY_PAUSE = 85;
    private static final int CARD = 1;
    private static final String CHANNEL = "playing";

    final class Local extends Binder {
        LinkService service() {
            return LinkService.this;
        }
    }

    private final IBinder binder = new Local();
    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferences saved;
    private Link link;
    private ConnectivityManager nets;
    private NotificationManager notes;
    /** The Wi-Fi networks up now, with their addresses. */
    private final Map<Network, LinkProperties> wifi = new HashMap<>();
    private boolean running, screenOn;
    private Watcher watcher;

    // What the Shield said last.
    private String state = "off";
    private boolean notReady;
    private int level = -1, max = 15;
    private boolean muted;
    private String front = "";
    private String focus = "";
    /** What plays now, as the remote's strip shows it; null while nothing does or the link is down. */
    private Playing.Track track;
    /** What the Shield itself said last (track may show a play/pause or a seek from here ahead of it). */
    private Playing.Track heard;
    /** A play/pause from here is shown and not yet confirmed. */
    private boolean flipping;
    /** Until then (elapsed realtime) a seek from here holds its place; the Shield's report held meanwhile. */
    private long seekUntil;
    private Playing.Track heldReport;
    /** The last cover received and its hash, kept across tracks and drops: the same one is not asked for again. */
    private Bitmap cover;
    private String coverHash = "-", askedArt;
    /**
     * The cover belongs to what plays or to the track just before it (the strip then fades from one to the other).
     * Not after nothing played, a track without one, or a drop: a new track then opens on the glass note.
     */
    private boolean coverCarries;
    /** "art" asked and not yet answered; once all are, a cover still missing may be asked for again. */
    private int artAsks;
    /** Until then a cover asked for is waited for before the card changes. */
    private long artWaitUntil;
    /** A 10 s seek not yet sent, and the title it belongs to. */
    private boolean skipping;
    private String skipTitle;

    // The lock screen's card.
    private MediaSession session;
    private VolumeProvider knob;
    private int knobMax;
    /** Until then (uptime) the card's volume shows what was set here; the latest report waits (-1: none). */
    private long knobHeldUntil;
    private int knobPending = -1;
    /** What the card shows; null: no card. It may outlast track (the TV stopped, the link dropped) for a while. */
    private Playing.Track card;
    /** Elapsed-realtime moments: the TV stopped, paused, the link went down, came up (0: not now). */
    private long stoppedAt, pausedAt, downAt, upAt;
    /**
     * What has been paused since pausedAt. Kept when the card goes, so a long pause is not shown again for
     * another 10 minutes each time the link is made again (the Shield then repeats that it is paused).
     */
    private String pausedTitle;
    /** Connected and the Shield's first word not yet heard. */
    private boolean fresh;
    /** The card the person swiped away: not shown again until something else plays, or this plays again. */
    private String dismissed;
    private boolean dismissedPlaying, foreground;
    /** What was last given to the system, so nothing is sent again unchanged. */
    private String described, stated, posted;

    // Presses from tiles and widgets.
    private final Set<Follower> followers = new LinkedHashSet<>();
    /** Presses held until the line is up and answering; until then, too, the link runs fast. */
    private final List<String> waiting = new ArrayList<>();
    /**
     * Presses from a 10 s tap on, held on a new line until the Shield has said what plays (or FIRST_NP_MS): only
     * then is it known whether the TV's app takes a seek or needs its rewind key.
     */
    private final List<String> afterNp = new ArrayList<>();
    private long busyUntil;
    /** Why the last press failed, shown until failUntil (elapsed realtime). */
    private String failWhy;
    private long failUntil;
    /** Whether the Shield is on (1) or asleep (0), -1 before it said; a power press shows its guess for a moment. */
    private int awake = -1, awakeGuess;
    private long guessUntil;

    // The Shield's apps.
    private final ExecutorService disk = Executors.newSingleThreadExecutor();
    /** Home's order as the Shield said it last (or as kept on disk), with labels, and the pictures received. */
    private List<String> order = new ArrayList<>();
    private final Map<String, String> labels = new HashMap<>();
    private final Map<String, Bitmap> pictures = new HashMap<>();
    private final Set<String> banners = new HashSet<>();
    /** The apps as shown: those in order with a picture. */
    private List<App> apps = Collections.emptyList();
    /** An "apps" answer being read, and how many "apps" are not yet answered (only the last answer counts). */
    private final List<String> listing = new ArrayList<>();
    private int asking;
    /** The order came from the Shield on this run: the copy on disk, read later, does not replace it. */
    private boolean orderHeard;

    /** Starts the service if it is not running; harmless when it is. */
    static void start(Context context) {
        try {
            context.startService(new Intent(context, LinkService.class));
        } catch (IllegalStateException notNow) {
            // not allowed from the background on this phone: the next app start or Wi-Fi brings it
        }
    }

    /**
     * Asks the system to start the service (Wake) at the next Wi-Fi that comes up, also after this process has
     * ended. The system keeps such a request only until it has fired once (it releases it a few seconds later), and
     * fires it at once for a Wi-Fi already up, so it is asked for only while no Wi-Fi is up: at a start off Wi-Fi
     * and whenever the last Wi-Fi goes. Asked again with the same intent, it replaces the one before.
     */
    static void armWifi(Context context) {
        try {
            int mutable = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
            NetworkRequest wifiOnly = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
            context.getSystemService(ConnectivityManager.class).registerNetworkCallback(wifiOnly, PendingIntent.getBroadcast(
                    context, 0, new Intent(context, Wake.class).setAction(Wake.WIFI), PendingIntent.FLAG_UPDATE_CURRENT | mutable));
        } catch (RuntimeException refused) {
            // too many requests: the boot, the app and START_STICKY still bring it back
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        saved = getSharedPreferences("link", MODE_PRIVATE);
        link = new Link(this, saved, this);
        nets = getSystemService(ConnectivityManager.class);
        notes = getSystemService(NotificationManager.class);
        screenOn = getSystemService(PowerManager.class).isInteractive();
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenWatch, screen);
        // The Wi-Fi up now, at once: a tile or a widget asks right away whether the Shield is in reach.
        for (Network n : nets.getAllNetworks()) {
            NetworkCapabilities c = nets.getNetworkCapabilities(n);
            LinkProperties p = nets.getLinkProperties(n);
            if (c != null && p != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) wifi.put(n, p);
        }
        NetworkRequest wifiOnly = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build();
        nets.registerNetworkCallback(wifiOnly, wifiWatch, main);
        // Started off Wi-Fi: the next Wi-Fi starts it again even if this process ends meanwhile (see armWifi).
        if (wifi.isEmpty()) armWifi(this);
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Playing on the TV", NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("What the TV plays, with its controls, also on the lock screen");
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        notes.createNotificationChannel(channel);
        session = new MediaSession(this, "Shield");
        session.setCallback(transport, main);
        session.setSessionActivity(openRemote());
        knob(max, 0);
        current = this;
        // The apps kept from before, read off the main thread; then the widgets show them.
        Context app = getApplicationContext();
        disk.execute(() -> {
            List<App> kept = kept(app);
            main.post(() -> keptRead(kept));
        });
        decide();
        changed();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null ? null : intent.getAction();
        // The card's buttons (older Android) press as the tiles do: held while the line is checked or made.
        if (TOGGLE.equals(action)) press("toggle", false);
        else if (BACK10.equals(action)) press("back10", false);
        else if (FORWARD10.equals(action)) press("forward10", false);
        else if (PREVIOUS.equals(action)) press("p " + KEY_PREVIOUS, false);
        else if (NEXT.equals(action)) press("p " + KEY_NEXT, false);
        else if (DISMISSED.equals(action)) dismissed();
        else if (PRESS.equals(action) && intent.getData() != null) {
            press(intent.getData().getSchemeSpecificPart(), intent.getBooleanExtra(TICK, true));
        }
        decide();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        running = false;
        link.stop();
        hideCard();
        session.release();
        disk.shutdown();
        // The widgets show the link as gone, and draw from the kept apps from now on.
        state = "off";
        waiting.clear();
        failUntil = 0;
        Widgets.refresh(this);
        current = null;
        unregisterReceiver(screenWatch);
        try {
            nets.unregisterNetworkCallback(wifiWatch);
        } catch (RuntimeException gone) {
            // not registered
        }
        super.onDestroy();
    }

    // The remote's screen.

    /** The remote is on screen: the link runs as it always did there, at full pace, and is checked now. */
    void watch(Watcher w) {
        watcher = w;
        decide();
        link.poke();
    }

    /** The remote left the screen: the link goes quiet (or stops, away from the Shield's Wi-Fi). */
    void unwatch(Watcher w) {
        if (watcher != w) return;
        watcher = null;
        decide();
    }

    String state() {
        return state;
    }

    boolean notReady() {
        return notReady;
    }

    /** {level, max, muted 0/1}, or null before the Shield said. */
    int[] volume() {
        return level < 0 ? null : new int[]{level, max, muted ? 1 : 0};
    }

    String front() {
        return front;
    }

    /** The app Home's focus is on, "-" for a tile that is no app, "" when the Shield never said. */
    String focus() {
        return focus;
    }

    Playing.Track track() {
        return track;
    }

    Bitmap cover() {
        return stripCover(track);
    }

    void send(String line) {
        link.send(line);
    }

    void pair(String code) {
        link.pair(code);
    }

    List<App> apps() {
        return apps;
    }

    // Tiles and widgets.

    /** A tile is on show: it is told of changes, and the link is made ready for a press (checked, at full pace). */
    void follow(Follower f) {
        followers.add(f);
        decide();
        link.poke();
    }

    void unfollow(Follower f) {
        if (followers.remove(f)) decide();
    }

    boolean linked() {
        return state.equals("on");
    }

    /** Whether the Shield is on (1) or asleep (0); -1 while not known (not connected, or an older helper). */
    int awake() {
        if (!linked()) return -1;
        return SystemClock.elapsedRealtime() < guessUntil ? awakeGuess : awake;
    }

    /** Why the last press failed, for a moment after it; else null. */
    String failure() {
        return SystemClock.elapsedRealtime() < failUntil ? failWhy : null;
    }

    /** Why a press cannot reach the Shield from where the phone is, or null when it can (or may: it is tried). */
    String unreachable() {
        if (!paired()) return "Not paired";
        if (!atHome()) return "Not on home Wi-Fi";
        return null;
    }

    boolean paired() {
        return saved.getString("token", null) != null;
    }

    /** On the Wi-Fi where the Shield was last reached. */
    boolean atHomeWifi() {
        return atHome();
    }

    /** Not connected, and the Shield has not answered for a while (Link.resting): a press still tries it once. */
    boolean resting() {
        return !linked() && link.resting();
    }

    /** The press a widget's button makes (its own request code and data, so no two are taken for one). */
    static PendingIntent pressing(Context context, String what) {
        Intent intent = new Intent(context, LinkService.class).setAction(PRESS).setData(Uri.fromParts("shield", what, null));
        return PendingIntent.getService(context, ("press " + what).hashCode(), intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /**
     * A press from a tile or a widget: done now on a line that is up and answering; else held while the link is
     * made or checked, then done, or after PRESS_WAIT_MS given up with a buzz and a word on the tiles and widgets.
     * Elsewhere than at the Shield (another Wi-Fi, not paired) it fails at once. A tick says the press was taken
     * (for widgets: the home screen gives none).
     */
    void press(String what, boolean tick) {
        if (what == null || !PRESSES.matcher(what).matches()) return;
        busyUntil = SystemClock.elapsedRealtime() + BUSY_MS;
        main.removeCallbacks(busyOver);
        main.postDelayed(busyOver, BUSY_MS);
        String why = unreachable();
        if (why != null) {
            failed(why);
            return;
        }
        if (tick) buzz(false);
        boolean answering = linked() && link.answering(FRESH_MS);
        waiting.add(what);
        if (waiting.size() == 1) main.postDelayed(giveUp, PRESS_WAIT_MS);
        // At full pace from now on (asking the Shield back from the slow limit is itself checked by a poke).
        decide();
        if (answering) flush();
        else link.poke(true);
    }

    private final Runnable busyOver = this::decide;

    /** The held presses were given a little longer once: the line was found dead and is being made again. */
    private boolean extended;

    private final Runnable giveUp = () -> {
        if (waiting.isEmpty()) return;
        long now = SystemClock.elapsedRealtime();
        // Once more while the line is still being checked or made again (found dead inside the wait).
        if (!extended && ((downAt > 0 && now - downAt < PRESS_WAIT_MS) || link.checking())) {
            extended = true;
            main.postDelayed(this.giveUp, PRESS_EXTRA_MS);
            return;
        }
        extended = false;
        waiting.clear();
        failed("Shield not reachable");
        decide();
    };

    /** The line is up and the Shield answers: the held presses go, in order. */
    private void flush() {
        main.removeCallbacks(giveUp);
        extended = false;
        if (waiting.isEmpty()) return;
        List<String> now = new ArrayList<>(waiting);
        waiting.clear();
        if (failUntil > 0) {
            failUntil = 0;
            main.removeCallbacks(failOver);
        }
        // On a new line the Shield's first word may still be on its way: a 10 s tap and what came after it wait
        // for it, so a tap is a seek where the app takes one, not its rewind key.
        boolean held = !afterNp.isEmpty();
        for (String what : now) {
            if (fresh && (what.equals("back10") || what.equals("forward10"))) held = true;
            if (held) afterNp.add(what);
            else act(what);
        }
        if (!afterNp.isEmpty()) {
            main.removeCallbacks(npLate);
            main.postDelayed(npLate, Math.max(0, upAt + FIRST_NP_MS - SystemClock.elapsedRealtime()));
        }
        decide();
        changed();
    }

    /** The presses that waited for the Shield's first word: now, in order. */
    private void afterNp() {
        main.removeCallbacks(npLate);
        if (afterNp.isEmpty()) return;
        List<String> now = new ArrayList<>(afterNp);
        afterNp.clear();
        for (String what : now) act(what);
        changed();
    }

    private final Runnable npLate = this::afterNp;

    private void act(String what) {
        switch (what) {
            case "toggle":
                toggle();
                break;
            case "back10":
                skipOrKey(-Playing.SKIP_MS);
                break;
            case "forward10":
                skipOrKey(Playing.SKIP_MS);
                break;
            case POWER: {
                send(what);
                // Shown at once; the Shield's "awake" confirms it (an older helper never says: then nothing shows).
                int now = awake();
                if (now >= 0) {
                    awakeGuess = 1 - now;
                    guessUntil = SystemClock.elapsedRealtime() + AWAKE_GUESS_MS;
                    main.removeCallbacks(guessOver);
                    main.postDelayed(guessOver, AWAKE_GUESS_MS);
                }
                break;
            }
            default:
                if (what.startsWith("seek ")) {
                    seek(Long.parseLong(what.substring(5)));
                    break;
                }
                send(what);
                if (what.startsWith("app ")) front = what.substring(4);
                break;
        }
    }

    private final Runnable guessOver = this::changed;

    private void failed(String why) {
        failWhy = why;
        failUntil = SystemClock.elapsedRealtime() + FAIL_SHOW_MS;
        main.removeCallbacks(failOver);
        main.postDelayed(failOver, FAIL_SHOW_MS);
        buzz(true);
        changed();
    }

    private final Runnable failOver = () -> {
        failUntil = 0;
        changed();
    };

    /** A short tick (a press taken), or two short buzzes (a press that could not reach the Shield). */
    private void buzz(boolean failed) {
        Vibrator v = getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        VibrationEffect effect = failed ? VibrationEffect.createWaveform(new long[]{0, 30, 110, 30}, -1)
                : Build.VERSION.SDK_INT >= 29 ? VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
                : VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE);
        try {
            // The feedback of a hardware button: a kind Android lets a service in the background give.
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_HARDWARE_FEEDBACK));
            } else {
                v.vibrate(effect, new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build());
            }
        } catch (RuntimeException refused) {
            // no vibration then; the tiles and widgets still say it
        }
    }

    private final Runnable tell = () -> {
        for (Follower f : new ArrayList<>(followers)) f.changed();
        Widgets.refresh(this);
    };

    /** Something the tiles or widgets show may have changed: they look once, after the current round of work. */
    private void changed() {
        main.removeCallbacks(tell);
        main.post(tell);
    }

    /**
     * Play/pause (the remote's key 85), shown at once. The Shield's "np" confirms; without one within
     * TOGGLE_BACK_MS of the last tap, what it said last comes back (taps in a row never settle on a guess).
     */
    void toggle() {
        send("p " + KEY_PLAY_PAUSE);
        Playing.Track t = track;
        if (t == null) return;
        track = t.toggled(SystemClock.elapsedRealtime());
        flipping = true;
        main.removeCallbacks(flipBack);
        main.postDelayed(flipBack, TOGGLE_BACK_MS);
        publish();
    }

    private final Runnable flipBack = () -> {
        if (!flipping) return;
        flipping = false;
        Playing.Track h = heard, t = track;
        if (h == null || t == null || !h.title.equals(t.title)) return;
        long now = SystemClock.elapsedRealtime();
        // A seek from here still held keeps its place.
        track = skipping || now < seekUntil ? h.at(t.position(now), now) : h;
        publish();
    };

    /** To there in what plays, shown at once, and held against older reports (holdSeek). */
    void seek(long ms) {
        send("seek " + ms);
        Playing.Track t = track;
        if (t == null) return;
        track = t.at(Math.max(0, Math.min(t.duration > 0 ? t.duration : Long.MAX_VALUE, ms)), SystemClock.elapsedRealtime());
        holdSeek();
        publish();
    }

    /**
     * The Shield's reports of the same title keep the place a seek from here went to for SEEK_HOLD_MS: one from
     * before the seek, or of the TV's app still buffering at the old place, would pull the line back (and the next
     * 10 s tap would start from there).
     */
    private void holdSeek() {
        seekUntil = SystemClock.elapsedRealtime() + SEEK_HOLD_MS;
        heldReport = null;   // only what the Shield says after this seek can overrule it
        main.removeCallbacks(holdOver);
        main.postDelayed(holdOver, SEEK_HOLD_MS);
    }

    private void endSeekHold() {
        seekUntil = 0;
        heldReport = null;
        main.removeCallbacks(holdOver);
    }

    /** The hold ended without a report near the place: the last one held is what the TV did (it ignored the seek). */
    private final Runnable holdOver = () -> {
        Playing.Track h = heldReport, t = track;
        endSeekHold();
        if (skipping || h == null || t == null || !h.title.equals(t.title)) return;
        track = h;
        publish();
    };

    /**
     * 10 s back (negative) or forward from where it is now, clamped to the track; taps in a row add up and go
     * out as one seek once they pause. The place it goes to, or -1 where the phone cannot seek.
     */
    long skip(long by) {
        Playing.Track t = track;
        if (t == null || !t.canSeek()) return -1;
        long now = SystemClock.elapsedRealtime();
        long to = Math.max(0, Math.min(t.duration, t.position(now) + by));
        track = t.at(to, now);
        skipping = true;
        skipTitle = t.title;
        main.removeCallbacks(sendSkip);
        main.postDelayed(sendSkip, SKIP_SETTLE_MS);
        publish();
        return to;
    }

    /**
     * A 10 s tap: a seek where the TV's app takes one, else its rewind or fast-forward key (which skips by the app's
     * own step where it does, as Plex). The place a seek goes to, or -1 for a key.
     */
    long skipOrKey(long by) {
        long to = skip(by);
        if (to < 0) send(by < 0 ? "p 89" : "p 90");
        return to;
    }

    private final Runnable sendSkip = () -> {
        skipping = false;
        Playing.Track t = track;
        if (t != null && t.canSeek() && t.title.equals(skipTitle)) {
            send("seek " + t.position(SystemClock.elapsedRealtime()));
            holdSeek();
        }
    };

    // The link.

    @Override
    public void state(String s) {
        boolean was = state.equals("on"), on = s.equals("on");
        state = s;
        long now = SystemClock.elapsedRealtime();
        if (was && !on) {
            // Nothing is known to play until the Shield says so again (it does right after the next "ok"). The
            // card stays a moment: a short drop should not make it blink.
            track = null;
            heard = null;
            flipping = false;
            main.removeCallbacks(flipBack);
            endSeekHold();
            askedArt = null;
            artAsks = 0;
            coverCarries = false;
            skipping = false;
            main.removeCallbacks(sendSkip);
            downAt = now;
            if (!afterNp.isEmpty()) {
                // Taken from the line, waiting for its first word: they did not reach the Shield.
                afterNp.clear();
                main.removeCallbacks(npLate);
                failed("Shield not reachable");
            }
            fresh = false;
            awake = -1;
            guessUntil = 0;
            listing.clear();
            asking = 0;
        }
        if (on && !was) {
            notReady = false;
            downAt = 0;
            upAt = now;
            fresh = true;
            // Asked at every connection; the pictures only for apps without one (see appsEnd).
            askApps();
        }
        if (watcher != null) watcher.state(s);
        review();
        if (on) flush();
        changed();
    }

    @Override
    public void alive() {
        if (linked()) flush();
    }

    @Override
    public void line(String line) {
        if (!waiting.isEmpty() && linked()) flush();
        if (line.startsWith("icon ")) {
            icon(line.split(" ", 3));
            return;
        }
        if (line.startsWith("np ")) {
            try {
                np(Playing.Track.parse(line, SystemClock.elapsedRealtime()));
            } catch (RuntimeException odd) {
                // a form this version does not know
            }
            return;
        }
        if (line.startsWith("art ")) {
            art(line.split(" ", 3));
            return;
        }
        String[] w = line.split(" ");
        try {
            if (line.equals("no injector")) {
                notReady = true;
                changed();
            } else if (line.equals("ready")) {
                notReady = false;
                changed();
            } else if (w[0].equals("vol")) {
                volume(Integer.parseInt(w[1]), Integer.parseInt(w[2]), w[3].equals("1"));
            } else if (w[0].equals("front")) {
                front = w[1];
            } else if (w[0].equals("focus")) {
                focus = w[1];
            } else if (w[0].equals("awake")) {
                awake = w[1].equals("1") ? 1 : 0;
                guessUntil = 0;
                changed();
            } else if (w[0].equals("app")) {
                if (PACKAGE.matcher(w[1]).matches() && !HIDDEN.contains(w[1])) listing.add(line);
                return;
            } else if (line.equals("apps-end")) {
                appsEnd();
                return;
            } else if (line.equals("apps-changed")) {
                // Home's dock changed on the TV (an app added, removed or moved): ask again.
                askApps();
                return;
            }
        } catch (RuntimeException odd) {
            // a line this version does not know
        }
        if (watcher != null) watcher.line(line);
    }

    // The Shield's apps.

    private void askApps() {
        asking++;
        send("apps");
    }

    /**
     * The end of an "apps" answer: Home's order, kept. Pictures are asked for the apps without one, and for all
     * of them once a week. Only the answer to the last "apps" counts, so two answers never mix.
     */
    private void appsEnd() {
        if (--asking > 0) {
            listing.clear();
            return;
        }
        asking = 0;
        List<String> now = new ArrayList<>();
        for (String l : listing) {
            String[] w = l.split(" ", 3);
            now.add(w[1]);
            labels.put(w[1], w.length > 2 ? w[2] : w[1]);
        }
        listing.clear();
        orderHeard = true;
        long wall = System.currentTimeMillis();
        boolean stale = wall - saved.getLong("icons.at", 0) > ICONS_STALE_MS;
        if (stale) saved.edit().putLong("icons.at", wall).apply();
        for (String pkg : now) if (stale || !pictures.containsKey(pkg)) send("icon " + pkg);
        order = now;
        appsChanged(true);
    }

    /** "icon PACKAGE bPNG" (a banner) or "icon PACKAGE iPNG" (an icon): shown, and kept on disk. */
    private void icon(String[] w) {
        if (w.length < 3 || w[2].length() < 2 || !order.contains(w[1])) return;
        byte[] png;
        try {
            png = Base64.decode(w[2].substring(1), Base64.NO_WRAP);
        } catch (IllegalArgumentException bad) {
            return;
        }
        Bitmap picture = BitmapFactory.decodeByteArray(png, 0, png.length);
        if (picture == null) return;
        pictures.put(w[1], picture);
        if (w[2].charAt(0) == 'b') banners.add(w[1]);
        else banners.remove(w[1]);
        File file = pictureFile(this, w[1]);
        disk.execute(() -> {
            File part = new File(file.getPath() + ".part");
            try (FileOutputStream out = new FileOutputStream(part)) {
                out.write(png);
            } catch (Exception failed) {
                part.delete();
                return;
            }
            if (!part.renameTo(file)) part.delete();
        });
        appsChanged(true);
    }

    /** The apps as shown (in order, those with a picture), to the remote and the widgets; kept if asked. */
    private void appsChanged(boolean keep) {
        List<App> shown = new ArrayList<>();
        for (String pkg : order) {
            Bitmap p = pictures.get(pkg);
            if (p != null) shown.add(new App(pkg, labels.containsKey(pkg) ? labels.get(pkg) : pkg, p, banners.contains(pkg)));
        }
        apps = Collections.unmodifiableList(shown);
        if (keep) {
            StringBuilder rows = new StringBuilder();
            for (String pkg : order) {
                String label = labels.containsKey(pkg) ? labels.get(pkg) : pkg;
                rows.append(pkg).append('\t').append(banners.contains(pkg) ? 'b' : 'i').append('\t')
                        .append(label.replace('\t', ' ').replace('\n', ' ')).append('\n');
            }
            saved.edit().putString("apps", rows.toString()).apply();
        }
        if (watcher != null) watcher.apps(apps);
        changed();
    }

    /** The kept apps, read on the disk thread: used until the Shield says otherwise. */
    private void keptRead(List<App> kept) {
        if (current != this) return;   // read after this service ended
        for (App a : kept) {
            if (!labels.containsKey(a.pkg)) labels.put(a.pkg, a.label);
            if (!pictures.containsKey(a.pkg) && a.picture != null) {
                pictures.put(a.pkg, a.picture);
                if (a.banner) banners.add(a.pkg);
            }
        }
        if (!orderHeard) {
            List<String> was = new ArrayList<>();
            for (App a : kept) was.add(a.pkg);
            order = was;
        }
        appsChanged(false);
    }

    static File pictureFile(Context context, String pkg) {
        File dir = new File(context.getFilesDir(), "apps");
        if (!dir.isDirectory()) dir.mkdirs();
        return new File(dir, pkg + ".png");
    }

    /**
     * The apps kept on disk, in Home's order, with their pictures (an app whose picture is missing has none).
     * Reads files: not on the main thread.
     */
    static List<App> kept(Context context) {
        String rows = context.getSharedPreferences("link", MODE_PRIVATE).getString("apps", "");
        List<App> kept = new ArrayList<>();
        for (String row : rows.split("\n")) {
            String[] w = row.split("\t", 3);
            if (w.length < 3 || !PACKAGE.matcher(w[0]).matches()) continue;
            Bitmap picture = BitmapFactory.decodeFile(pictureFile(context, w[0]).getPath());
            kept.add(new App(w[0], w[2], picture, w[1].equals("b")));
        }
        return kept;
    }

    /** "np": what plays, for the strip and the card; a cover not yet here is asked for once. */
    private void np(Playing.Track parsed) {
        long now = SystemClock.elapsedRealtime();
        boolean first = fresh;
        fresh = false;
        Playing.Track t = parsed == null || parsed.title.isEmpty() ? null : parsed;
        Playing.Track was = track;
        heard = t;
        // The Shield's word ends a play/pause shown ahead of it.
        if (flipping) {
            flipping = false;
            main.removeCallbacks(flipBack);
        }
        if (t == null || was == null || !was.title.equals(t.title)) {
            endSeekHold();
        } else if (skipping || now < seekUntil) {
            // 10 s taps not yet sent, or a seek from here not yet done on the TV: a report from before it (or of
            // the app still at the old place) keeps the place shown here, until one comes near it.
            if (!skipping && Math.abs(t.position(now) - was.position(now)) <= SEEK_NEAR_MS) {
                endSeekHold();
            } else {
                heldReport = t;
                t = t.at(was.position(now), now);
            }
        }
        track = t;
        String hash = t == null ? "-" : t.art;
        if (hash.equals("-")) {
            askedArt = null;
            coverCarries = false;
        } else if (hash.equals(coverHash)) {
            coverCarries = true;
        } else if (!hash.equals(askedArt)) {
            askedArt = hash;
            artAsks++;
            artWaitUntil = now + ART_WAIT_MS;
            send("art");
        }
        if (t == null && card != null) {
            if (first) {
                // The card is from before the drop and the Shield now says nothing plays.
                hideCard();
            } else if (stoppedAt == 0) {
                // Stopped: the card stays a minute, still, with play to start it again.
                stoppedAt = now;
                card = card.stopped(now);
            }
        }
        publish();
        // Now it is known whether the TV's app takes a seek: the 10 s taps held for it go.
        afterNp();
    }

    /**
     * "art HASH JPEG" or "art -": kept if it is the cover of what plays (a newer one may be on its way). When
     * every "art" asked has been answered and none was this cover (it changed on the TV meanwhile, or the picture
     * did not decode), the next "np" with its hash asks again.
     */
    private void art(String[] w) {
        if (artAsks > 0) artAsks--;
        Playing.Track t = track;
        if (w.length >= 3 && t != null && w[1].equals(t.art) && !w[1].equals(coverHash)) {
            Bitmap picture = null;
            try {
                byte[] jpeg = Base64.decode(w[2], Base64.NO_WRAP);
                picture = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
            } catch (IllegalArgumentException bad) {
                // not base64: as a picture that did not decode
            }
            if (picture != null) {
                cover = picture;
                coverHash = w[1];
                coverCarries = true;
            }
        }
        if (artAsks == 0 && (t == null || !t.art.equals(coverHash))) {
            askedArt = null;
            artWaitUntil = 0;
        }
        publish();
    }

    /**
     * The strip's cover: the track's own, or the one before it while the next is on its way (it then fades from
     * one to the other); none for a track without one, nor one left from before a stop or a drop.
     */
    private Bitmap stripCover(Playing.Track t) {
        if (t == null || t.art.equals("-")) return null;
        return t.art.equals(coverHash) || coverCarries ? cover : null;
    }

    /** The card's: only the track's own. */
    private Bitmap cardCover(Playing.Track t) {
        return t != null && t.art.equals(coverHash) ? cover : null;
    }

    /** What plays changed: the screen and the card follow. */
    private void publish() {
        Playing.Track t = track;
        if (t != null) {
            if (dismissed != null && (!dismissed.equals(t.title) || (t.playing && !dismissedPlaying))) dismissed = null;
            if (dismissed == null) showCard(t);
            else if (card != null) hideCard();
        }
        if (watcher != null) watcher.nowPlaying(t, stripCover(t));
        review();
        changed();
    }

    // Where the link runs, and how.

    private final ConnectivityManager.NetworkCallback wifiWatch = new ConnectivityManager.NetworkCallback() {
        @Override
        public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
            boolean joined = !wifi.containsKey(network);
            wifi.put(network, properties);
            decide();
            // A Wi-Fi just joined: the Shield is tried afresh there, however long it was missed before.
            if (joined) link.retry();
            changed();
        }

        @Override
        public void onLost(Network network) {
            wifi.remove(network);
            // No Wi-Fi left: the next one starts the service again, also if this process ends meanwhile.
            if (wifi.isEmpty()) armWifi(LinkService.this);
            decide();
            changed();
        }
    };

    private final BroadcastReceiver screenWatch = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            screenOn = Intent.ACTION_SCREEN_ON.equals(intent.getAction());
            if (screenOn) {
                // A line lost in the sleep (the Shield cuts a slow one after 2 min) is given its chance to come back
                // before the card's limit on it counts: from the wake, not from the drop, which the phone slept through.
                // (Not away from the Shield's Wi-Fi: the link is not tried there, and the card goes as it was due.)
                long now = SystemClock.elapsedRealtime();
                if (downAt > 0 && running) downAt = now;
                if (fresh) upAt = now;
            }
            // The card's other limits ran on while the phone slept; then a line that may have died in the sleep.
            review();
            if (screenOn) link.poke();
        }
    };

    /** Whether the Shield last reached lies in the network of a Wi-Fi that is up now. */
    private boolean atHome() {
        String home = saved.getString("home", saved.getString("host", null));
        if (home == null || !home.matches("\\d{1,3}(\\.\\d{1,3}){3}")) return false;
        byte[] shield;
        try {
            shield = InetAddress.getByName(home).getAddress();   // a literal address: no lookup
        } catch (Exception odd) {
            return false;
        }
        for (LinkProperties p : wifi.values()) {
            for (LinkAddress a : p.getLinkAddresses()) if (Link.within(a, shield)) return true;
        }
        return false;
    }

    /**
     * Runs the link or not, and how: on screen, at full pace with searching; else quiet. Pings are rare (slow)
     * unless the remote is on screen, a press may come (a tile on show, a press lately or waiting), or the card is
     * up on a screen that is on. With the screen off, no card and no press, a drop waits for the screen (dormant).
     */
    private void decide() {
        boolean shown = watcher != null, cardUp = card != null;
        boolean pressing = !followers.isEmpty() || !waiting.isEmpty() || SystemClock.elapsedRealtime() < busyUntil;
        link.quiet(!shown);
        link.slow(!(shown || pressing || (cardUp && screenOn)));
        link.dormant(!shown && !pressing && !cardUp && !screenOn);
        boolean want = shown || atHome();
        if (want && !running) {
            running = true;
            link.start();
        } else if (!want && running) {
            running = false;
            link.stop();
            state("off");
        }
    }

    // The card.

    private void showCard(Playing.Track t) {
        if (t.playing) {
            pausedAt = 0;
        } else if (pausedAt == 0 || !t.title.equals(pausedTitle)) {
            pausedAt = SystemClock.elapsedRealtime();
            pausedTitle = t.title;
        }
        card = t;
        stoppedAt = 0;
    }

    private void hideCard() {
        boolean was = card != null;
        card = null;
        stoppedAt = 0;
        main.removeCallbacks(reviewLater);
        if (!was && !foreground && posted == null) return;
        session.setActive(false);
        if (foreground) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            foreground = false;
        }
        notes.cancel(CARD);
        described = stated = posted = null;
    }

    /** The person swiped the card away (Android allows it while paused). */
    private void dismissed() {
        if (card == null) return;
        dismissed = card.title;
        dismissedPlaying = card.playing;
        hideCard();
        decide();
    }

    private final Runnable reviewLater = this::review;

    /** Takes the card down when one of its limits has passed, else brings the system up to date with it. */
    private void review() {
        main.removeCallbacks(reviewLater);
        long now = SystemClock.elapsedRealtime(), end = Long.MAX_VALUE;
        Playing.Track c = card;
        if (c != null) {
            if (downAt > 0) end = Math.min(end, downAt + CARD_LINK_DOWN_MS);
            if (fresh) end = Math.min(end, upAt + FIRST_NP_MS);
            if (stoppedAt > 0) end = Math.min(end, stoppedAt + CARD_AFTER_STOP_MS);
            if (!c.playing && pausedAt > 0) end = Math.min(end, pausedAt + CARD_PAUSED_MS);
            if (end <= now) {
                hideCard();
                end = Long.MAX_VALUE;
            } else {
                long waitArt = render(c, now);
                if (waitArt > 0) end = Math.min(end, waitArt);
            }
        }
        if (end != Long.MAX_VALUE) main.postDelayed(reviewLater, Math.max(50, end - now));
        decide();
    }

    /**
     * The card as it should be: metadata, position, buttons, notification, each given again only when changed.
     * A cover on its way is waited for a moment (returned: until when), so the card changes once.
     */
    private long render(Playing.Track c, long now) {
        if (!c.art.equals("-") && !c.art.equals(coverHash) && now < artWaitUntil) return artWaitUntil;
        Bitmap art = cardCover(c);
        String meta = c.title + "\n" + c.artist + "\n" + c.duration + "\n" + System.identityHashCode(art);
        if (!meta.equals(described)) {
            MediaMetadata.Builder m = new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, c.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, c.artist);
            if (c.duration > 0) m.putLong(MediaMetadata.METADATA_KEY_DURATION, c.duration);
            if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
            session.setMetadata(m.build());
            described = meta;
        }
        boolean seek = c.canSeek() && stoppedAt == 0, skip = c.canSkip() && stoppedAt == 0;
        long actions = PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE;
        // Android 13 on draws the card from these: play/pause in the middle, then the previous and next places,
        // which custom actions take where those two are not offered. So where the TV's app can skip 10 s (by a
        // seek, or by its own rewind and forward keys), 10 s back and forward sit beside play/pause and previous
        // and next come after; elsewhere previous and next sit there. The seek bar only where a seek works.
        if (seek) actions |= PlaybackState.ACTION_SEEK_TO;
        if (!skip) actions |= PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_NEXT;
        float speed = c.playing ? c.speed : 0f;
        String playback = c.playing + " " + c.position + " " + c.at + " " + speed + " " + actions;
        if (!playback.equals(stated)) {
            PlaybackState.Builder s = new PlaybackState.Builder()
                    .setActions(actions)
                    .setState(c.playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, c.position, speed, c.at);
            if (skip) {
                s.addCustomAction(new PlaybackState.CustomAction.Builder(BACK10, "Back 10 s", R.drawable.ic_back10).build());
                s.addCustomAction(new PlaybackState.CustomAction.Builder(FORWARD10, "Forward 10 s", R.drawable.ic_forward10).build());
                s.addCustomAction(new PlaybackState.CustomAction.Builder(PREVIOUS, "Previous", R.drawable.ic_previous).build());
                s.addCustomAction(new PlaybackState.CustomAction.Builder(NEXT, "Next", R.drawable.ic_next).build());
            }
            session.setPlaybackState(s.build());
            stated = playback;
        }
        if (!session.isActive()) session.setActive(true);
        String note = meta + "\n" + c.playing + "\n" + skip;
        if (!note.equals(posted)) {
            post(notification(c, art, skip));
            posted = note;
        }
        return 0;
    }

    /** The card's notification: the foreground one while it is up, so the link is kept while something plays. */
    private void post(Notification n) {
        if (!foreground) {
            try {
                if (Build.VERSION.SDK_INT >= 29) startForeground(CARD, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                else startForeground(CARD, n);
                foreground = true;
                return;
            } catch (RuntimeException refused) {
                // not allowed at this moment: shown all the same, as a plain notification
            }
        }
        notes.notify(CARD, n);
    }

    /**
     * Android 13 on builds the card from the session alone; these buttons are for older Android, in the same
     * order: previous, 10 s back, play/pause, 10 s forward, next (the three in the middle when folded).
     */
    private Notification notification(Playing.Track c, Bitmap art, boolean skip) {
        Notification.Action toggle = action(c.playing ? R.drawable.ic_pause : R.drawable.ic_play, c.playing ? "Pause" : "Play", TOGGLE);
        Notification.Action previous = action(R.drawable.ic_previous, "Previous", PREVIOUS);
        Notification.Action next = action(R.drawable.ic_next, "Next", NEXT);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_status)
                .setContentTitle(c.title)
                .setContentText(c.artist)
                .setLargeIcon(art)
                .setContentIntent(openRemote())
                .setDeleteIntent(command(DISMISSED))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setOnlyAlertOnce(true)
                .setShowWhen(false);
        Notification.MediaStyle style = new Notification.MediaStyle().setMediaSession(session.getSessionToken());
        b.addAction(previous);
        if (skip) {
            b.addAction(action(R.drawable.ic_back10, "Back 10 s", BACK10));
            b.addAction(toggle);
            b.addAction(action(R.drawable.ic_forward10, "Forward 10 s", FORWARD10));
            style.setShowActionsInCompactView(1, 2, 3);
        } else {
            b.addAction(toggle);
            style.setShowActionsInCompactView(0, 1, 2);
        }
        b.addAction(next);
        return b.setStyle(style).build();
    }

    private Notification.Action action(int icon, String title, String command) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, command(command)).build();
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, action.hashCode(), new Intent(this, LinkService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The remote, also over the lock screen (it shows there without unlocking). */
    private PendingIntent openRemote() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** The card's controls press as the tiles do (press): held while the line is checked or made again. */
    private final MediaSession.Callback transport = new MediaSession.Callback() {
        @Override
        public void onPlay() {
            Playing.Track c = card;
            if (c != null && !c.playing) press("toggle", false);
        }

        @Override
        public void onPause() {
            Playing.Track c = card;
            if (c != null && c.playing) press("toggle", false);
        }

        @Override
        public void onSkipToPrevious() {
            press("p " + KEY_PREVIOUS, false);
        }

        @Override
        public void onSkipToNext() {
            press("p " + KEY_NEXT, false);
        }

        @Override
        public void onSeekTo(long ms) {
            press("seek " + Math.max(0, Math.min(9999999999L, ms)), false);
        }

        @Override
        public void onCustomAction(String action, Bundle extras) {
            if (BACK10.equals(action)) press("back10", false);
            else if (FORWARD10.equals(action)) press("forward10", false);
            else if (PREVIOUS.equals(action)) press("p " + KEY_PREVIOUS, false);
            else if (NEXT.equals(action)) press("p " + KEY_NEXT, false);
        }
    };

    // The Shield's volume, for the phone's volume keys while the card is up.

    /**
     * "vol LEVEL MAX MUTED": kept, and the card's volume follows. Not while the level was just set from the card:
     * the reports are then the steps of the Shield's walk to it, and would pull the system's slider back under the
     * finger; the latest is shown once they settle (as the remote's own capsule does, Volume.SETTLE).
     */
    private void volume(int level, int max, boolean muted) {
        this.level = level;
        this.max = Math.max(1, max);
        this.muted = muted;
        int shown = muted ? 0 : level;
        if (this.max != knobMax) {
            knobPending = -1;
            main.removeCallbacks(knobSettle);
            knob(this.max, shown);
            return;
        }
        long wait = knobHeldUntil - SystemClock.uptimeMillis();
        if (wait > 0) {
            knobPending = shown;
            main.removeCallbacks(knobSettle);
            main.postDelayed(knobSettle, wait);
        } else {
            knob.setCurrentVolume(shown);
        }
    }

    private final Runnable knobSettle = () -> {
        int p = knobPending;
        knobPending = -1;
        if (p >= 0) knob.setCurrentVolume(Math.min(knobMax, p));
    };

    /** The level was set from the card: the Shield's reports wait KNOB_SETTLE_MS from now. */
    private void holdKnob() {
        knobHeldUntil = SystemClock.uptimeMillis() + KNOB_SETTLE_MS;
        if (knobPending >= 0) {
            main.removeCallbacks(knobSettle);
            main.postDelayed(knobSettle, KNOB_SETTLE_MS);
        }
    }

    /** The volume the system shows and moves for this session: the Shield's, set through the link. */
    private void knob(int max, int now) {
        knobMax = max;
        knob = new VolumeProvider(VolumeProvider.VOLUME_CONTROL_ABSOLUTE, max, Math.max(0, Math.min(max, now))) {
            @Override
            public void onSetVolumeTo(int volume) {
                main.post(() -> setVolume(volume));
            }

            @Override
            public void onAdjustVolume(int direction) {
                main.post(() -> adjustVolume(direction));
            }
        };
        session.setPlaybackToRemote(knob);
    }

    private void setVolume(int volume) {
        int v = Math.max(0, Math.min(max, volume));
        send("vol " + v);
        holdKnob();
        knob.setCurrentVolume(v);
    }

    /** A volume key: the Shield's own key, one step each, as the remote in the hand does (held as any press). */
    private void adjustVolume(int direction) {
        int shown = knob.getCurrentVolume();
        switch (direction) {
            case AudioManager.ADJUST_RAISE:
                press("p 24", false);
                holdKnob();
                knob.setCurrentVolume(Math.min(max, shown + 1));
                break;
            case AudioManager.ADJUST_LOWER:
                press("p 25", false);
                holdKnob();
                knob.setCurrentVolume(Math.max(0, shown - 1));
                break;
            case AudioManager.ADJUST_TOGGLE_MUTE:
                send("mute");
                break;
            case AudioManager.ADJUST_MUTE:
                if (!muted) send("mute");
                break;
            case AudioManager.ADJUST_UNMUTE:
                if (muted) send("mute");
                break;
            default:
                break;
        }
    }
}
