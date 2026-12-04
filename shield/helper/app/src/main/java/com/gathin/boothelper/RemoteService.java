package com.gathin.boothelper;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.Process;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import android.view.KeyEvent;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.regex.Pattern;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The Shield's end of the phone remote. Listens on the home network for the remote app, and passes its key
 * presses to the Injector, which it keeps running through the Shield's own ADB port (see Adb.Pipe).
 *
 * Who may use it: a phone that was paired. Pairing can only be started on the TV (PairActivity shows a code for a
 * minute); the phone then holds a secret that never crosses the network again: each connection proves it by
 * signing a fresh number. A paired phone can do what the remote in the hand can do, no more: press keys, type,
 * set the volume, open an app from the Home list, open the launcher's settings panel. The Shield proves itself the
 * same way when asked: "auth ID SIGNATURE NUMBER" (a number of the phone's) is answered "ok PROOF", the same
 * secret's HMAC over "shield NUMBER"; a phone that once saw a proof takes no bare "ok" again. A phone that signs in
 * again ends its older connection at once (one left half-open would hold a slot until its silence limit).
 *
 * Text lines both ways. From the phone: "auth ID SIGNATURE [NUMBER]" or "pair CODE ID NAME", then
 * d/u/p/r/t (keys, see Injector), "vol N", "mute", "settings", "find BASE64" (search for this text in the app in
 * front), "app PACKAGE", "apps", "icon PACKAGE", "ping", "art" (the cover of what plays), "seek MS" (to there in
 * what plays), "slow N" (see below).
 * To the phone: "hello NUMBER", "ok" or "ok PROOF", "token SECRET", "no pairing", "vol LEVEL MAX MUTED OUTPUT",
 * "front PACKAGE", "focus PACKAGE" (the app Home's focus is on, "-" for none), "app PACKAGE LABEL", "icon PACKAGE PNG", "apps-end", "apps-changed" (ask for "apps" again), "pong",
 * "no injector" (keys do not reach the TV) and "ready" (they do again), "np ..." and "art HASH JPEG" (what plays,
 * see NowPlaying), "slow N" (the answer to "slow"), "awake 1" or "awake 0" (the Shield is on or asleep: right after
 * "ok" and whenever it changes). Each side ignores lines it does not know, so either may be the newer one.
 *
 * The phone sends at least a "ping" every 4 s; a connection that says nothing for 15 s is taken for gone. A phone
 * with the remote closed keeps the line open in the background with fewer pings: "slow N" moves this connection's
 * limit to N seconds (15 to 120; "slow 0" or "slow 15" back to 15), answered with "slow N" as now in force. The
 * phone pings less only after that answer, so an older helper (no answer) never cuts it.
 */
public class RemoteService extends Service {
    static final int PORT = 7373;
    private static final String TAG = "BootHelper";
    private static final Pattern KEY_LINE = Pattern.compile("[dup] \\d{1,3}|r \\d{1,3} \\d{1,4}|t [A-Za-z0-9+/=]{1,4000}");
    private static final Pattern FIND = Pattern.compile("find [A-Za-z0-9+/=]{1,2000}");
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_.]{1,200}");
    /** An activity's class name as it may go into a shell command: "$" of inner classes included, nothing else. */
    private static final Pattern ACTIVITY = Pattern.compile("[A-Za-z0-9_.$]{1,300}");
    private static final Pattern ID = Pattern.compile("[a-f0-9]{16,64}");
    private static final Pattern SEEK = Pattern.compile("seek \\d{1,10}");
    private static final Pattern SLOW = Pattern.compile("slow \\d{1,4}");
    /** No line from the phone is longer; a longer one ends the connection before it can fill the memory. */
    private static final int MAX_LINE = 6000;
    /** The phone writes at least every 4 s; this long without a line, it is gone (left the Wi-Fi without a word). */
    private static final int SILENCE_MS = 15000;
    /** The longest silence a phone may ask for ("slow"): it pings about every 40 s then. */
    private static final int SLOW_MAX_MS = 120000;
    /** The launcher, whose settings panel "settings" opens. */
    private static final String LAUNCHER = "com.gathin.tvhome";
    /** The one app "find" can search in, by its own search link. */
    private static final String YOUTUBE = "com.google.android.youtube.tv";
    private static final String DREAM = "android.service.dreams.DreamActivity";
    /** Injector lines for the keys the helper presses by itself. */
    private static final String PRESS_WAKEUP = "p " + KeyEvent.KEYCODE_WAKEUP;
    /**
     * Keys that do not wake a sleeping Shield first: Power wakes and sleeps by itself, Wakeup is the wake, and the
     * volume keys work with the screen off and should not turn the TV on.
     */
    private static final Set<Integer> NO_WAKE = new HashSet<>(Arrays.asList(KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_WAKEUP, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE));

    /** Pairing is open while this is in the future; set by PairActivity only. */
    static volatile long pairUntil;
    static volatile String pairCode;
    private static volatile int pairMisses;
    static volatile Runnable onPaired;

    private final Set<Client> clients = new CopyOnWriteArraySet<>();
    private final Object pipeLock = new Object();
    private Adb.Pipe pipe;
    /** When starting the injector last failed: the next try waits a little, as each may ask "Allow debugging?". */
    private long pipeFailedAt = -60000;

    private final Object volumeLock = new Object();
    /** Where the last "vol" request left the level (-1: none yet), and when. */
    private volatile int aimed = -1;
    private long aimedAt;
    /** Whether aimed was counted without the reported level (see levelFixed). */
    private boolean aimedBlind;
    /** When the injector was last started: its first key lands late, after its process is up. */
    private volatile long pipeStartedAt;
    /**
     * The output on which the reported level was seen not to follow the volume keys (sound to the TV over HDMI:
     * the TV keeps the volume and Android has no number for it), null while it follows.
     */
    private volatile String stuckOn;
    private volatile int stuckLevel;

    private ServerSocket server;
    private AudioManager audio;
    private PowerManager power;
    private NowPlaying playing;
    private volatile boolean stopped;
    /** The app in front, told to the phones when it changes; looked at only while a phone is connected. */
    private volatile String front = "";
    /** The app Home's focus is on, as the launcher last told it; "-" for a tile that is no app. */
    private volatile String focus = "";
    /**
     * Held while a "vol" or "front" line is read and queued, by the threads that tell every phone and by a phone
     * that has just connected: so the newer line is always queued after the older one, never before it.
     */
    private final Object tellLock = new Object();

    private final BroadcastReceiver volumeChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            try {
                String stuck = stuckOn;
                // A new output, or a level that moves after all: count from the real level again.
                if (stuck != null && (!stuck.equals(output()) || audio.getStreamVolume(AudioManager.STREAM_MUSIC) != stuckLevel)) {
                    stuckOn = null;
                }
                tellVolume();
            } catch (RuntimeException odd) {
                Log.w(TAG, "remote: volume not readable", odd);
            }
        }
    };

    /** The Shield went to sleep or woke: every phone is told (its power tile shows it). */
    private final BroadcastReceiver screenChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            synchronized (tellLock) {
                String line = awakeLine();
                for (Client c : clients) if (c.allowed) c.say(line);
            }
        }
    };

    private static volatile RemoteService running;

    /** The screensaver would cover the pairing code: wake the screen as a key press does. */
    static void wake() {
        RemoteService service = running;
        if (service != null) new Thread(() -> service.inject(PRESS_WAKEUP), "remote-wake").start();
    }

    /** Home's dock changed (Boot, on the launcher's DOCK): connected phones ask for the list again. */
    static void appsChanged() {
        RemoteService service = running;
        if (service == null) return;
        for (Client c : service.clients) if (c.allowed) c.say("apps-changed");
    }

    /** Home's focus is on this app (Boot, on the launcher's FOCUS), or on no app ("-"). */
    static void focused(String app) {
        RemoteService service = running;
        if (service == null || !app.equals("-") && !PACKAGE.matcher(app).matches()) return;
        synchronized (service.tellLock) {
            if (app.equals(service.focus)) return;
            service.focus = app;
            for (Client c : service.clients) if (c.allowed) c.say("focus " + app);
        }
    }

    static synchronized String openPairing() {
        // Locale.ROOT: ASCII digits whatever the TV's language, as the phone sends them.
        pairCode = String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1000000));
        pairMisses = 0;
        pairUntil = System.currentTimeMillis() + 60000;
        return pairCode;
    }

    /** Closes the pairing window that code opened, and only that one. */
    static synchronized void closePairing(String code, Runnable whenPaired) {
        if (code != null && code.equals(pairCode)) {
            pairCode = null;
            pairUntil = 0;
        }
        if (onPaired == whenPaired) onPaired = null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("remote", "Phone remote", NotificationManager.IMPORTANCE_MIN));
        startForeground(1, new Notification.Builder(this, "remote").setContentTitle("Phone remote")
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth).build());
        audio = getSystemService(AudioManager.class);
        power = getSystemService(PowerManager.class);
        IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        f.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        f.addAction("android.media.MASTER_MUTE_CHANGED_ACTION");
        f.addAction(AudioManager.ACTION_HEADSET_PLUG);
        f.addAction("android.bluetooth.a2dp.profile.action.ACTIVE_DEVICE_CHANGED");
        registerReceiver(volumeChanged, f);
        IntentFilter screen = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screen.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screenChanged, screen);
        playing = new NowPlaying(this, line -> {
            for (Client c : clients) if (c.allowed) c.say(line);
        }, () -> {
            for (Client c : clients) if (c.allowed) return true;
            return false;
        });
        playing.start();
        new Thread(this::listen, "remote-listen").start();
        new Thread(this::watchFront, "remote-front").start();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = null;
        stopped = true;
        unregisterReceiver(volumeChanged);
        unregisterReceiver(screenChanged);
        playing.stop();
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        for (Client c : clients) c.close();
        synchronized (pipeLock) {
            if (pipe != null) pipe.close();
        }
        super.onDestroy();
    }

    /** The volume as it is now, to every connected phone. */
    private void tellVolume() {
        synchronized (tellLock) {
            String line = volumeLine();
            for (Client c : clients) if (c.allowed) c.say(line);
        }
    }

    /** Whether this app may read the usage events (allowed by the shell, see watchFront). */
    @SuppressWarnings("deprecation")
    private boolean usageAllowed() {
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        int mode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
                ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName())
                : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName());
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    private void watchFront() {
        UsageStatsManager usage = getSystemService(UsageStatsManager.class);
        UsageEvents.Event event = new UsageEvents.Event();
        long since = System.currentTimeMillis() - 6 * 3600 * 1000L;
        long askedAt = -60000;
        while (!stopped) {
            try {
                Thread.sleep(600);
                if (clients.isEmpty()) continue;
                long now = System.currentTimeMillis();
                UsageEvents events = usage.queryEvents(since, now);
                // Without leave to read them the answer is just empty, so the leave itself is what is checked.
                boolean allowed = usageAllowed();
                if (!allowed || events == null) {
                    // Not allowed to read them (yet): the shell allows it, once the TV knows this helper's key.
                    // Asked again now and then, as the first time may come before that, or before ADB is up.
                    if (SystemClock.elapsedRealtime() - askedAt > 30000) {
                        askedAt = SystemClock.elapsedRealtime();
                        try {
                            Adb.shell(this, "appops set " + getPackageName() + " GET_USAGE_STATS allow", 1000);
                        } catch (Exception failed) {
                            Log.w(TAG, "remote: could not allow reading the app in front (" + failed + ")");
                        }
                    }
                    continue;
                }
                String last = null;
                while (events.getNextEvent(event)) {
                    // Not the screensaver: nothing says when it ends, as what was under it is not resumed again.
                    if (event.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED
                            && !DREAM.equals(event.getClassName())) last = event.getPackageName();
                }
                since = now - 1000;
                if (last != null && !last.equals(front)) {
                    synchronized (tellLock) {
                        front = last;
                        for (Client c : clients) if (c.allowed) c.say("front " + last);
                    }
                }
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException odd) {
                Log.w(TAG, "remote: app in front not readable", odd);
            }
        }
    }

    private void listen() {
        while (!stopped) {
            try (ServerSocket s = new ServerSocket(PORT)) {
                server = s;
                while (!stopped) {
                    Socket socket = s.accept();
                    InetAddress from = socket.getInetAddress();
                    // The home network only: an address from elsewhere is not answered at all.
                    if (clients.size() >= 8 || !(from.isSiteLocalAddress() || from.isLoopbackAddress())) {
                        socket.close();
                        continue;
                    }
                    Client c = new Client(socket);
                    clients.add(c);
                    new Thread(c, "remote-client").start();
                }
            } catch (IOException failed) {
                if (stopped) return;
                Log.w(TAG, "remote: listening failed, trying again", failed);
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    /** Sends one checked line to the injector, starting it (again) when it is not there. */
    private boolean inject(String line) {
        synchronized (pipeLock) {
            for (int attempt = 0; attempt < 2; attempt++) {
                if (pipe == null || pipe.closed()) {
                    // Just failed: say so at once rather than make every key wait for another failure.
                    if (SystemClock.elapsedRealtime() - pipeFailedAt < 5000) return false;
                    try {
                        // A short wait for "Allow debugging?": others wait on this lock. Approving the key the
                        // first time is Work's part, at boot, with the long wait.
                        pipeStartedAt = SystemClock.elapsedRealtime();
                        pipe = new Adb.Pipe(this, "CLASSPATH=" + getPackageCodePath() + " exec app_process / "
                                + Injector.class.getName(), 1500, said -> Log.i(TAG, "injector: " + said.trim()));
                    } catch (Exception failed) {
                        Log.w(TAG, "remote: injector not reachable (" + failed + ")");
                        pipe = null;
                        pipeFailedAt = SystemClock.elapsedRealtime();
                        return false;
                    }
                }
                try {
                    pipe.write(line + "\n");
                    return true;
                } catch (IOException failed) {
                    Log.w(TAG, "remote: injector stopped (" + failed + ")");
                    pipe.close();
                    pipe = null;
                }
            }
            return false;
        }
    }

    private String output() {
        String output = "tv";
        for (AudioDeviceInfo d : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return "bt";
            if (t == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || t == AudioDeviceInfo.TYPE_WIRED_HEADSET
                    || t == AudioDeviceInfo.TYPE_USB_HEADSET) output = "headphones";
        }
        return output;
    }

    /** Whether the reported level is no use: then the remote's own count (aimed) stands in for it. */
    private boolean levelFixed(String output) {
        return audio.isVolumeFixed() || output.equals(stuckOn);
    }

    private String volumeLine() {
        String output = output();
        int level = audio.getStreamVolume(AudioManager.STREAM_MUSIC), counted = aimed;
        // The phone is told the level it counted from, so that its next request moves from where it thinks it is.
        if (counted >= 0 && levelFixed(output)) level = counted;
        return "vol " + level + " " + audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                + " " + (audio.isStreamMute(AudioManager.STREAM_MUSIC) ? 1 : 0) + " " + output;
    }

    /** "awake 1" while the Shield is on (the screensaver counts as on), "awake 0" while it sleeps. */
    private String awakeLine() {
        return "awake " + (power.isInteractive() ? 1 : 0);
    }

    /** Whether the level moved away from what it was, within a moment of a volume key. */
    private boolean levelMoved(int from) throws InterruptedException {
        for (int waited = 0; waited < 400; waited += 20) {
            if (audio.getStreamVolume(AudioManager.STREAM_MUSIC) != from) return true;
            Thread.sleep(20);
        }
        return false;
    }

    private List<ResolveInfo> homeApps() {
        Intent tv = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        return getPackageManager().queryIntentActivities(tv, 0);
    }

    private static byte[] hmac(byte[] key, String text) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac.doFinal(text.getBytes(StandardCharsets.US_ASCII));
    }

    private static String hex(byte[] bytes) {
        StringBuilder s = new StringBuilder();
        for (byte b : bytes) s.append(String.format("%02x", b));
        return s.toString();
    }

    private static byte[] random(int n) {
        byte[] b = new byte[n];
        new SecureRandom().nextBytes(b);
        return b;
    }

    /**
     * One line, read by hand so that its length is limited before it is held in memory. Past the limit or the
     * deadline the connection ends. Null when the phone closed it.
     */
    private static String readLine(InputStream in, int limit, long deadline) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(64);
        for (int b; (b = in.read()) >= 0; ) {
            if (b == '\n') {
                String line = bytes.toString("UTF-8");
                return line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            }
            if (bytes.size() >= limit) throw new IOException("line too long");
            if (SystemClock.elapsedRealtime() > deadline) throw new IOException("line too slow");
            bytes.write(b);
        }
        return null;
    }

    private final class Client implements Runnable {
        private final Socket socket;
        private final long accepted = SystemClock.elapsedRealtime();
        private OutputStream out;
        private final LinkedBlockingQueue<String> outbox = new LinkedBlockingQueue<>(400);
        private Thread writer;
        volatile boolean allowed;
        /** Keys this phone has down on the TV: let go when it goes, or the TV would go on repeating them. */
        private final Set<Integer> down = new HashSet<>();
        /** "no injector" was said, and "ready" is owed once keys reach the TV again. */
        private boolean warned;
        /** How long this phone may say nothing: SILENCE_MS, or what it asked for with "slow". */
        private int silence = SILENCE_MS;
        /** The phone's id once it has signed in or paired; null before. */
        volatile String id;
        /** The answer to a sign-in: "ok", with the Shield's proof when the phone asked for one (admit). */
        private String okLine = "ok";

        Client(Socket socket) {
            this.socket = socket;
        }

        /** Queued: whoever says it (the main thread, on a volume change) never waits on the network. */
        void say(String line) {
            if (!outbox.offer(line)) close();   // the phone stopped reading
        }

        private void write() {
            try {
                while (!socket.isClosed()) {
                    String line = outbox.take();
                    out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
            } catch (IOException | InterruptedException | RuntimeException gone) {
                close();
            }
        }

        void close() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }

        @Override
        public void run() {
            try {
                socket.setTcpNoDelay(true);
                socket.setKeepAlive(true);
                socket.setSoTimeout(SILENCE_MS);
                out = socket.getOutputStream();
                writer = new Thread(this::write, "remote-out");
                writer.start();
                InputStream in = new BufferedInputStream(socket.getInputStream(), 8192);
                String number = hex(random(16));
                say("hello " + number);
                // To say who it is: 15 s from the connection, however slowly the bytes come.
                String first = readLine(in, 400, accepted + SILENCE_MS);
                if (first == null || !admit(first.split(" ", 4), number)) {
                    say("no pairing");
                    Thread.sleep(300);   // let the answer leave before the line closes
                    return;
                }
                // "ok" first, before any line said to every phone can reach this one: the phone takes anything else
                // in its place for a refusal. Then the state, each read and queued in order with the lines that
                // tell every phone its changes; what plays is queued by NowPlaying's own thread, after any older np.
                say(okLine);
                allowed = true;
                // The same phone signed in again: its older line is dead (or about to be), and goes now.
                for (Client c : clients) if (c != this && id.equals(c.id)) c.close();
                synchronized (tellLock) {
                    say(volumeLine());
                    if (!front.isEmpty()) say("front " + front);
                    if (!focus.isEmpty()) say("focus " + focus);
                    say(awakeLine());
                }
                playing.greet(this::say);
                playing.ensure();
                for (String line; (line = readLine(in, MAX_LINE, SystemClock.elapsedRealtime() + silence)) != null; ) {
                    handle(line);
                }
            } catch (Exception gone) {
                // the phone went away, or said nothing for too long
            } finally {
                clients.remove(this);
                close();
                if (writer != null) writer.interrupt();
                synchronized (down) {
                    for (int code : down) inject("u " + code);
                    down.clear();
                }
            }
        }

        private boolean admit(String[] w, String number) throws Exception {
            SharedPreferences phones = getSharedPreferences("phones", MODE_PRIVATE);
            if (w.length >= 3 && w[0].equals("auth") && ID.matcher(w[1]).matches()) {
                String secret = phones.getString(w[1], null);
                if (secret == null) return false;
                byte[] key = Base64.decode(secret, Base64.NO_WRAP);
                if (!MessageDigest.isEqual(hex(hmac(key, number)).getBytes(StandardCharsets.US_ASCII),
                        w[2].getBytes(StandardCharsets.US_ASCII))) return false;
                // Its own number: the phone checks that this is the Shield that knows its secret.
                if (w.length >= 4 && ID.matcher(w[3]).matches()) okLine = "ok " + hex(hmac(key, "shield " + w[3]));
                id = w[1];
                return true;
            }
            if (w.length >= 3 && w[0].equals("pair") && ID.matcher(w[2]).matches()) {
                synchronized (RemoteService.class) {
                    String code = pairCode;
                    if (code == null || System.currentTimeMillis() > pairUntil) return false;
                    if (!MessageDigest.isEqual(code.getBytes(StandardCharsets.US_ASCII), w[1].getBytes(StandardCharsets.US_ASCII))) {
                        if (++pairMisses >= 5) pairCode = null;   // five wrong guesses close the window
                        return false;
                    }
                    pairCode = null;
                }
                String secret = Base64.encodeToString(random(32), Base64.NO_WRAP);
                phones.edit().putString(w[2], secret).apply();
                id = w[2];
                say("token " + secret);
                Runnable done = onPaired;
                if (done != null) done.run();
                return true;
            }
            return false;
        }

        /** To the injector, telling the phone when keys stop reaching the TV and when they do again. */
        private boolean send(String line) {
            boolean sent = inject(line);
            if (!sent && !warned) {
                warned = true;
                say("no injector");
            } else if (sent && warned) {
                warned = false;
                say("ready");
            }
            return sent;
        }

        /**
         * A key line from the phone. A sleeping Shield is woken first, or the key would act on a dark screen
         * (except for the NO_WAKE keys).
         */
        private void key(String line) {
            String[] w = line.split(" ");
            boolean up = w[0].equals("u"), text = w[0].equals("t");
            if (!up && (text || !NO_WAKE.contains(Integer.parseInt(w[1]))) && !power.isInteractive()) {
                send(PRESS_WAKEUP);
            }
            boolean sent = send(line);
            if (text) return;
            int code = Integer.parseInt(w[1]);
            synchronized (down) {
                if (up) down.remove(code);
                else if (sent && !w[0].equals("p")) down.add(code);
            }
        }

        private void handle(String line) {
            if (KEY_LINE.matcher(line).matches()) {
                key(line);
            } else if (line.equals("settings")) {
                // The launcher's settings panel, near the corner rather than in the middle of what is playing.
                // Woken first, or it would open behind the screensaver; started by the shell, as an app in the
                // background may not start another's activity.
                send(PRESS_WAKEUP);
                // Over an app the panel sits in the corner on darker glass; on Home it is the launcher's own panel.
                boolean overApp = !LAUNCHER.equals(front);
                shell("am start -n " + LAUNCHER + "/.PhoneRemotePanel --ez corner " + overApp + " >/dev/null 2>&1",
                        "the settings panel");
            } else if (line.startsWith("find ") && FIND.matcher(line).matches()) {
                find(new String(Base64.decode(line.substring(5), Base64.NO_WRAP), StandardCharsets.UTF_8));
            } else if (line.equals("ping")) {
                say("pong");
            } else if (SLOW.matcher(line).matches()) {
                // Read on this thread: the new limit holds from the next line on.
                silence = Math.max(SILENCE_MS, Math.min(SLOW_MAX_MS, Integer.parseInt(line.substring(5)) * 1000));
                try {
                    socket.setSoTimeout(silence);
                } catch (SocketException gone) {
                    return;
                }
                say("slow " + silence / 1000);
            } else if (line.equals("art")) {
                say(playing.artLine());
            } else if (SEEK.matcher(line).matches()) {
                playing.seek(Long.parseLong(line.substring(5)));
            } else if (line.startsWith("vol ")) {
                try {
                    volume(Integer.parseInt(line.substring(4).trim()));
                } catch (RuntimeException ignored) {
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
            } else if (line.equals("mute")) {
                send("p " + KeyEvent.KEYCODE_VOLUME_MUTE);
            } else if (line.equals("apps")) {
                PackageManager pm = getPackageManager();
                // Home's apps in Home's order, nothing else (the launcher tells them, see Boot). Until it has, all of them.
                String told = getSharedPreferences("remote", MODE_PRIVATE).getString("dock", "");
                List<String> dock = Arrays.asList(told.split(","));
                List<ResolveInfo> list = new ArrayList<>(homeApps());
                if (!told.isEmpty()) list.removeIf(r -> !dock.contains(r.activityInfo.packageName));
                list.sort((a, b) -> Integer.compare(rank(dock, a), rank(dock, b)));
                for (ResolveInfo r : list) {
                    say("app " + r.activityInfo.packageName + " " + r.loadLabel(pm).toString().replace('\n', ' '));
                }
                say("apps-end");
            } else if (line.startsWith("icon ") && PACKAGE.matcher(line.substring(5)).matches()) {
                String icon = icon(line.substring(5));
                if (icon != null) say("icon " + line.substring(5) + " " + icon);
            } else if (line.startsWith("app ") && PACKAGE.matcher(line.substring(4)).matches()) {
                // Woken first, or the app would open behind the screensaver.
                send(PRESS_WAKEUP);
                open(line.substring(4));
            }
        }

        /**
         * This firmware lets no app set the volume, so the level is walked there with volume key presses. Where
         * the reported level does not follow them (fixed volume), the presses go by the phone's own movement.
         */
        private void volume(int asked) throws InterruptedException {
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int want = Math.max(0, Math.min(max, asked));
            synchronized (volumeLock) {
                long now = SystemClock.elapsedRealtime();
                int level = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
                String output = output();
                boolean blind = levelFixed(output);
                // Presses still on their way count: start from where the last request left the level. Without a
                // level to read, always from there: it is the level the phone was shown (volumeLine).
                if (aimed < 0 || (!blind && (aimedBlind || now - aimedAt > 1500))) aimed = level;
                aimedAt = now;
                aimedBlind = blind;
                int from = aimed, steps = Math.abs(want - from), step = want > from ? 1 : -1;
                // Whether this walk can tell if the level follows: nothing in flight, and nothing in the way.
                boolean check = !blind && from == level && !audio.isStreamMute(AudioManager.STREAM_MUSIC)
                        && pipeStartedAt > 0 && now - pipeStartedAt > 2000;
                for (int i = 0; i < steps; i++) {
                    if (!send("p " + (step > 0 ? KeyEvent.KEYCODE_VOLUME_UP : KeyEvent.KEYCODE_VOLUME_DOWN))) break;
                    aimed += step;
                    if (i == 0 && check && !levelMoved(level)) {
                        // The key went out but the number stayed: no more presses for a level that is not shown.
                        // The phone's number is taken as the count, so from now on each press is one step the
                        // phone moved, never the distance to a number that does not change.
                        stuckLevel = level;
                        stuckOn = output;
                        aimedBlind = true;
                        aimed = want;
                        Log.i(TAG, "remote: the level does not follow the volume keys on " + output);
                        break;
                    }
                }
                // Counting blind, the count must never sit at an end, or the phone could not ask for more that
                // way: back to the middle, and the phones are told, so there is always room both ways.
                if (aimedBlind && (aimed <= 0 || aimed >= max)) {
                    aimed = max / 2;
                    tellVolume();
                }
            }
        }

        /**
         * A search by the app's own link, for text no key can type (YouTube takes only the English keys of a
         * keyboard, whatever the letter). Only where such a link is known; elsewhere nothing happens.
         */
        private void find(String text) {
            if (!YOUTUBE.equals(front) || text.trim().isEmpty()) return;
            try {
                // Encoded, the text is letters, digits and % + . - * _ only: safe inside the quotes.
                String query = URLEncoder.encode(text, "UTF-8");
                shell("am start -a android.intent.action.VIEW -d 'https://www.youtube.com/results?search_query=" + query
                        + "' " + YOUTUBE + " >/dev/null 2>&1", "the search");
            } catch (UnsupportedEncodingException never) {
                // UTF-8 is always there
            }
        }

        private int rank(List<String> dock, ResolveInfo app) {
            int at = dock.indexOf(app.activityInfo.packageName);
            return at < 0 ? Integer.MAX_VALUE : at;
        }

        /** Only what Home lists; started by the shell, since an app in the background may not start another. */
        private void open(String name) {
            if (name.equals("com.android.tv.settings")) {
                send("p " + KeyEvent.KEYCODE_SETTINGS);   // the system opens its own panel
                return;
            }
            for (ResolveInfo r : homeApps()) {
                if (!r.activityInfo.packageName.equals(name)) continue;
                // Quoted, so that the "$" of an inner class reaches am as it is; the pattern keeps quotes out.
                if (!ACTIVITY.matcher(r.activityInfo.name).matches()) continue;
                shell("am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -f 0x10200000 -n '"
                        + name + "/" + r.activityInfo.name + "' >/dev/null 2>&1", name);
                return;
            }
        }

        /** A fixed command for the shell, off this thread: the connection goes on reading meanwhile. */
        private void shell(String command, String what) {
            new Thread(() -> {
                try {
                    Adb.shell(RemoteService.this, command, 1000);
                } catch (Exception failed) {
                    Log.w(TAG, "remote: could not open " + what, failed);
                }
            }, "remote-open").start();
        }

        private String icon(String name) {
            try {
                PackageManager pm = getPackageManager();
                Drawable d = null;
                for (ResolveInfo r : homeApps()) {
                    if (r.activityInfo.packageName.equals(name)) d = r.activityInfo.loadBanner(pm);
                }
                if (d == null) d = pm.getApplicationBanner(name);
                boolean banner = d != null;
                if (d == null) d = pm.getApplicationIcon(name);
                int w = banner ? 320 : 180, h = 180;
                Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, w, h);
                d.draw(new Canvas(b));
                ByteArrayOutputStream png = new ByteArrayOutputStream();
                b.compress(Bitmap.CompressFormat.PNG, 100, png);
                return (banner ? "b" : "i") + Base64.encodeToString(png.toByteArray(), Base64.NO_WRAP);
            } catch (Exception none) {
                return null;
            }
        }
    }
}
