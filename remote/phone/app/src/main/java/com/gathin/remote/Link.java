package com.gathin.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.OsConstants;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The connection to the Shield's RemoteService: finds it on the home network, proves this phone is paired, keeps
 * the line open and puts it back when it drops. Lines go out through a queue so a press never waits on the
 * network; lines that come in are handed over on the main thread. Owned by LinkService, so it outlives the screen.
 *
 * Two ways of running. With the remote on screen, as it always was: a ping every 4 s, and a Shield not reached
 * after a few tries is looked for again on the whole network. In the background (quiet): only the Shield last
 * reached ("home") is tried, at growing intervals, never a search, and that address is never forgotten; after
 * about a minute of misses it rests (resting()) and tries again only when woken (the screen comes on, a press, a
 * new Wi-Fi: retry()) or every GAVE_UP_MS. Either way the line can be slow: the Shield is asked to wait up to
 * SLOW_LIMIT s ("slow"), and once it has said yes, a ping leaves only every SLOW_PING ms. Dormant (screen off,
 * nothing on the lock screen): a line that drops is not made again until wake().
 *
 * The Shield proves itself too: the phone sends a number of its own with "auth", and only a Shield that knows the
 * secret can answer it ("ok PROOF"). Once one has, a bare "ok" is no longer taken (an older helper says only that).
 * The socket goes out on the Wi-Fi network that holds the Shield's address, whatever a VPN or mobile data would
 * rather route; where Android refuses that (a VPN that may not be bypassed), as a plain socket.
 */
final class Link {
    interface Listener {
        /** "finding", "pair" (needs a code), "pair-wrong" (the last code was refused), "on", "off". */
        void state(String state);

        void line(String line);

        /** The Shield answered a poke: the line is alive now. */
        default void alive() {
        }
    }

    private static final int PORT = 7373;
    /** The Shield answers every ping, and a ping leaves every 4 s: this long without a line and the link is dead. */
    private static final int SILENCE = 12000, PING = 4000;
    /** Slow: what the Shield is asked to wait, and the ping then (three to each of its limits). */
    private static final int SLOW_LIMIT = 120, SLOW_PING = 40000;
    /**
     * A poke (the screen came on) wants an answer this soon, or the line is taken for dead and made again at once.
     * One for a press waiting on it, sooner, so the line can still be made again within the press's wait.
     */
    private static final int POKE_ANSWER = 3000, POKE_SOON = 1500;
    /** How long the Shield waits for a line from this phone until it says otherwise (RemoteService SILENCE_MS). */
    private static final long SHIELD_WAITS = 15000;
    /** Quiet: the waits between tries at the last Shield, growing; after the last one it rests (see the class comment). */
    private static final int[] QUIET_RETRY = {2000, 4000, 8000, 16000, 30000};
    private static final int GAVE_UP_MS = 10 * 60000;
    /**
     * The longest line taken from the Shield (an app's banner as PNG is the largest, about 300 KB), and from the
     * handshake; longer, the line is dropped as broken.
     */
    private static final int MAX_LINE = 1 << 20, MAX_HELLO = 400;
    /** Linux's ENONET ("machine is not on the network"); OsConstants has it only from Android 12. */
    private static final int ENONET = 64;
    /** Put in the queue by stop(): the writer sends what is before it (the ups of a cancelled touch), then hangs up. */
    private static final String BYE = "\u0000bye";
    /** Put in the queue by poke(): a ping at once, which must be answered within POKE_ANSWER (POKE_SOON). */
    private static final String POKE = "\u0000poke", POKE_QUICK = "\u0000quick";
    /** What talk() came back with when no session started: the Shield does not know this phone, or refused the code. */
    private static final int UNKNOWN = 1, REFUSED = 2;
    private final SharedPreferences saved;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** A new queue for every connection, so a writer of an old one can never take the lines meant for the new one. */
    private volatile LinkedBlockingQueue<String> out = new LinkedBlockingQueue<>();
    /**
     * Counts start() and stop(). A link thread serves one generation only: once stop() moves it on, that thread
     * ends at the next check and nothing it says reaches the screen, even if start() came again in the meantime.
     */
    private volatile int generation;
    private volatile boolean wanted;
    private volatile Socket socket, connecting;
    private volatile String code;
    /** The last code was not accepted: the pairing screen says so until a new code is entered. */
    private volatile boolean refused;
    /** A Shield just found, not yet kept: it becomes "host" only once it accepts this phone. */
    private String candidate;
    private int misses;
    private volatile Thread thread;
    /** Background: no search, no forgetting, slower tries (see the class comment). */
    private volatile boolean quiet;
    /** The Shield should be asked for the slow limit; slowOn: it said yes on this line, so pings are rare. */
    private volatile boolean slow, slowOn;
    /** When the line last brought anything (uptime), and by when the answer to a poke is due (0: none due). */
    private volatile long heard, answerBy;
    /**
     * When the Shield last really said something on this line, on the clock that runs on while the phone sleeps
     * (heard is also moved on by slow(false), and stands still in a sleep).
     */
    private volatile long spoke;
    /**
     * When a line last left for the Shield, on the clock that runs on while the phone sleeps, and how long the
     * Shield waits for the next one on this line (its last answer to "slow").
     */
    private volatile long sentWall, shieldWaits = SHIELD_WAITS;
    /** No new line after a drop until wake() (see the class comment). */
    private volatile boolean dormant;
    /** The next try goes at once: the line was closed here because the Shield had surely given it up. */
    private volatile boolean retryNow;
    /** Rung by wake(): a wait between tries ends. A ring while no wait runs ends the next one at once. */
    private final Object bell = new Object();
    private boolean rung;
    private volatile int quietMisses;
    /** Quiet, and the last Shield missed so often that it is tried only when woken (see the class comment). */
    private volatile boolean resting;

    private final ConnectivityManager nets;

    Link(Context context, SharedPreferences saved, Listener listener) {
        this.nets = context.getSystemService(ConnectivityManager.class);
        this.saved = saved;
        this.listener = listener;
        if (saved.getString("id", null) == null) {
            byte[] id = new byte[12];
            new SecureRandom().nextBytes(id);
            saved.edit().putString("id", hex(id)).apply();
        }
    }

    void start() {
        if (wanted) return;
        wanted = true;
        int gen = ++generation;
        Thread t = new Thread(() -> run(gen), "link");
        thread = t;
        t.start();
    }

    void stop() {
        wanted = false;
        generation++;
        // A connection still being made or proved is cut at once: connect() and the handshake reads ignore interrupt().
        close(connecting);
        Socket s = socket;
        socket = null;
        if (s != null) {
            out.offer(BYE);
            main.postDelayed(() -> close(s), 300);
        }
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    void send(String line) {
        if (socket != null) out.offer(line);
    }

    /** Background or on screen; back on screen, a wait between tries is cut short. */
    void quiet(boolean on) {
        if (quiet == on) return;
        quiet = on;
        quietMisses = 0;
        resting = false;
        if (!on) wake();
    }

    /** The tries at the last Shield start over, now: a new Wi-Fi came up. */
    void retry() {
        quietMisses = 0;
        resting = false;
        wake();
    }

    /** Quiet, and the last Shield did not answer for a while: tried again only when woken. */
    boolean resting() {
        return resting && socket == null;
    }

    /** Asks the Shield for the slow limit, or back to the usual one. Pings are rare only once it has agreed. */
    void slow(boolean on) {
        if (slow == on) return;
        slow = on;
        if (socket == null) return;
        if (on) {
            out.offer("slow " + SLOW_LIMIT);
        } else {
            // Fast at once (more pings never hurt), and the last slow wait does not count against the line.
            slowOn = false;
            heard = SystemClock.uptimeMillis();
            out.offer("slow 0");
            out.offer(POKE);
        }
    }

    /**
     * Checks the line now (the screen came on after a sleep, in which no ping left): a dead one is made again. One
     * the Shield has surely cut (nothing left here for longer than it waits) is made again without asking.
     */
    void poke() {
        poke(false);
    }

    /** The same; soon: a press waits on the answer, which must then come within POKE_SOON. */
    void poke(boolean soon) {
        Socket s = socket;
        if (s == null) {
            wake();
            return;
        }
        long silent = SystemClock.elapsedRealtime() - sentWall;
        if (silent > shieldWaits - 1000) {
            retryNow = true;
            close(s);
        } else {
            out.offer(soon ? POKE_QUICK : POKE);
        }
    }

    /** Whether a line is open and the Shield said something on it within the last ms (a sleep counts as silence). */
    boolean answering(long ms) {
        return socket != null && SystemClock.elapsedRealtime() - spoke < ms;
    }

    /** Whether the line is being checked (a poke not yet answered) or made: a held press may still go out. */
    boolean checking() {
        return answerBy != 0 || connecting != null || retryNow;
    }

    /** No new line after a drop until wake() (on: the screen is off and nothing needs the Shield). */
    void dormant(boolean on) {
        if (dormant == on) return;
        dormant = on;
        if (!on) wake();
    }

    /** A wait between tries ends now. */
    void wake() {
        synchronized (bell) {
            rung = true;
            bell.notifyAll();
        }
    }

    private void rest(long ms) throws InterruptedException {
        synchronized (bell) {
            long end = SystemClock.uptimeMillis() + ms;
            for (long left = ms; !rung && left > 0; left = end - SystemClock.uptimeMillis()) bell.wait(left);
            rung = false;
        }
    }

    /** The code shown on the TV; the next connection uses it. */
    void pair(String code) {
        this.code = code;
        refused = false;
        Thread t = thread;
        if (t != null) t.interrupt();
    }

    private void tell(int gen, String state) {
        main.post(() -> {
            if (gen == generation) listener.state(state);
        });
    }

    /** The pairing screen, saying so if the last code was refused. */
    private String pairing() {
        return refused ? "pair-wrong" : "pair";
    }

    private void run(int gen) {
        while (gen == generation) {
            try {
                if (dormant && quiet) {
                    tell(gen, "off");
                    rest(30 * 60000);
                    continue;
                }
                String host = saved.getString("host", null);
                if (host == null) host = candidate;
                if (host == null && quiet) host = saved.getString("home", null);
                if (quiet && (host == null || saved.getString("token", null) == null)) {
                    // Nothing to reach without a search or a pairing, both of which wait for the screen.
                    tell(gen, "off");
                    rest(60000);
                    continue;
                }
                if (host == null) {
                    tell(gen, "finding");
                    host = find();
                    if (host == null) {
                        rest(2000);
                        continue;
                    }
                    // Before the first pairing any Shield that answers will do; after it, only the one that knows
                    // this phone's secret is kept (talk() keeps it on its "ok").
                    if (saved.getString("token", null) == null) saved.edit().putString("host", host).apply();
                    else candidate = host;
                }
                String token = saved.getString("token", null);
                if (token == null && code == null) {
                    tell(gen, pairing());
                    rest(60000);
                    continue;
                }
                int result = talk(gen, host, token);
                if (result == UNKNOWN) {
                    // The Shield does not know this phone (helper data cleared?). The secret stays: it may know it
                    // again (a restored helper), and only a code that is accepted replaces it. Ask again now and then.
                    tell(gen, pairing());
                    rest(4000);
                }
            } catch (InterruptedException woken) {
                // a code was entered, or stop(): go round
            } catch (Exception dropped) {
                if (gen != generation) break;
                long wait = 700;
                if (retryNow) {
                    retryNow = false;
                    wait = 0;
                } else if (quiet) {
                    // The last Shield only, less and less often; its address stays for the screen to search from.
                    // Then it rests: on a Wi-Fi of the same addresses elsewhere, or with the Shield off, nothing
                    // is sent for nothing all day; a wake (screen on, a press, a new Wi-Fi) still tries once.
                    int missed = quietMisses;
                    if (missed < QUIET_RETRY.length) {
                        wait = QUIET_RETRY[missed];
                        quietMisses = missed + 1;
                    } else {
                        resting = true;
                        wait = GAVE_UP_MS;
                    }
                } else if (++misses >= 4) {
                    // The Shield may have a new address (or the helper is not up yet): after a few misses, look again.
                    misses = 0;
                    candidate = null;
                    saved.edit().remove("host").apply();
                }
                tell(gen, "off");
                if (wait > 0) try {
                    rest(wait);
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    private int talk(int gen, String host, String token) throws Exception {
        if (gen != generation) throw new InterruptedException();
        InetAddress shield = InetAddress.getByName(host);
        Socket s = open(wifi(shield.getAddress()), new InetSocketAddress(shield, PORT), 2500, true);
        try (s) {
            if (gen != generation) throw new InterruptedException();
            s.setTcpNoDelay(true);
            s.setSoTimeout(5000);
            Lines in = new Lines(s.getInputStream());
            OutputStream o = s.getOutputStream();
            String hello = in.next(MAX_HELLO);
            if (hello == null || !hello.startsWith("hello ")) throw new Exception("not the Shield");
            String id = saved.getString("id", "");
            String entered = code;
            byte[] secret = null;
            String mine = null;
            if (entered != null) {
                // A code was entered: pair with it, also when an older secret is still kept.
                code = null;
                o.write(("pair " + entered + " " + id + " phone\n").getBytes(StandardCharsets.UTF_8));
                String answer = in.next(MAX_HELLO);
                if (answer == null) throw new Exception("dropped");
                if (!answer.startsWith("token ")) {
                    refused = true;
                    tell(gen, "pair-wrong");
                    return REFUSED;
                }
                refused = false;
                saved.edit().putString("token", answer.substring(6)).apply();
            } else {
                secret = Base64.decode(token, Base64.NO_WRAP);
                byte[] number = new byte[16];
                new SecureRandom().nextBytes(number);
                mine = hex(number);
                o.write(("auth " + id + " " + hex(hmac(secret, hello.substring(6))) + " " + mine + "\n")
                        .getBytes(StandardCharsets.UTF_8));
            }
            String ok = in.next(MAX_HELLO);
            if (entered == null && "no pairing".equals(ok)) return UNKNOWN;
            // Anything else (the line closing, a helper restarting) is a dropped connection, not a verdict.
            if (ok == null || !(ok.equals("ok") || ok.startsWith("ok "))) throw new Exception("no answer");
            if (secret != null) {
                // Only the Shield that holds this phone's secret can answer the number sent with "auth".
                if (ok.startsWith("ok ")) {
                    byte[] proof = hex(hmac(secret, "shield " + mine)).getBytes(StandardCharsets.US_ASCII);
                    if (!MessageDigest.isEqual(proof, ok.substring(3).getBytes(StandardCharsets.US_ASCII))) {
                        throw new Exception("not the Shield");
                    }
                    if (!saved.getBoolean("proves", false)) saved.edit().putBoolean("proves", true).apply();
                } else if (saved.getBoolean("proves", false)) {
                    throw new Exception("not the Shield");
                }
            }
            if (gen != generation) throw new InterruptedException();
            saved.edit().putString("host", host).putString("home", host).apply();
            candidate = null;
            // The writer below holds the line to SILENCE (or the slow one); this is only the last resort.
            s.setSoTimeout(SLOW_PING + SILENCE);
            LinkedBlockingQueue<String> q = new LinkedBlockingQueue<>();
            slowOn = false;
            answerBy = 0;
            heard = SystemClock.uptimeMillis();
            spoke = sentWall = SystemClock.elapsedRealtime();
            shieldWaits = SHIELD_WAITS;
            if (slow) q.offer("slow " + SLOW_LIMIT);
            out = q;
            socket = s;
            connecting = null;
            misses = 0;
            quietMisses = 0;
            resting = false;
            tell(gen, "on");
            Thread writer = new Thread(() -> {
                // A ping every 4 s (slow: every SLOW_PING), also while a held key keeps the line busy, so the
                // Shield always has something to answer well inside its limit. A line silent for longer than it
                // should be, or a poke not answered in time, is closed: the reader then ends and it is made again.
                long pinged = SystemClock.uptimeMillis();
                try {
                    while (!s.isClosed()) {
                        long now = SystemClock.uptimeMillis(), every = slowOn ? SLOW_PING : PING, due = answerBy;
                        long next = due > 0 ? Math.min(pinged + every, due) : pinged + every;
                        String line = next > now ? q.poll(next - now, TimeUnit.MILLISECONDS) : null;
                        if (BYE.equals(line)) break;
                        if (POKE.equals(line) || POKE_QUICK.equals(line)) {
                            long by = SystemClock.uptimeMillis() + (POKE_QUICK.equals(line) ? POKE_SOON : POKE_ANSWER);
                            if (answerBy == 0 || by < answerBy) answerBy = by;
                            pinged = 0;
                        } else if (line != null) {
                            o.write((line + "\n").getBytes(StandardCharsets.UTF_8));
                            sentWall = SystemClock.elapsedRealtime();
                        }
                        now = SystemClock.uptimeMillis();
                        due = answerBy;
                        if (due > 0 && now >= due) {
                            // Checked and found dead: made again at once, not after the usual wait.
                            retryNow = true;
                            break;
                        }
                        if (now - heard > (slowOn ? SLOW_PING : 0) + SILENCE) break;
                        if (now - pinged >= (slowOn ? SLOW_PING : PING)) {
                            o.write("ping\n".getBytes(StandardCharsets.UTF_8));
                            pinged = now;
                            sentWall = SystemClock.elapsedRealtime();
                        }
                        o.flush();
                    }
                } catch (Exception gone) {
                    // the line is gone; the reader finds out too
                }
                close(s);
            }, "link-out");
            writer.start();
            try {
                // Ends when the writer closes a silent line: a Shield gone without closing it (power cut, router
                // restart) is noticed and looked for again.
                for (String line; (line = in.next(MAX_LINE)) != null; ) {
                    heard = SystemClock.uptimeMillis();
                    spoke = SystemClock.elapsedRealtime();
                    if (answerBy != 0) {
                        answerBy = 0;
                        main.post(() -> {
                            if (gen == generation) listener.alive();
                        });
                    }
                    String got = line;
                    if (got.equals("pong")) continue;
                    if (got.startsWith("slow ")) {
                        // The Shield's limit now: rare pings only while it leaves room for two of them, and while
                        // slow is still wanted (the answer to an older request may come after a newer one).
                        int limit = 0;
                        try {
                            limit = Integer.parseInt(got.substring(5).trim());
                        } catch (NumberFormatException odd) {
                            // not a limit: stay fast
                        }
                        if (limit > 0) shieldWaits = limit * 1000L;
                        slowOn = slow && limit * 1000L >= 2L * SLOW_PING;
                        continue;
                    }
                    main.post(() -> {
                        if (gen == generation) listener.line(got);
                    });
                }
            } finally {
                if (socket == s) socket = null;
                answerBy = 0;
                writer.interrupt();
            }
            throw new Exception("closed");
        } finally {
            if (connecting == s) connecting = null;
        }
    }

    private static void close(Socket s) {
        if (s != null) try {
            s.close();
        } catch (Exception ignored) {
        }
    }

    /**
     * The Wi-Fi network that holds this address (null: the first Wi-Fi), or null without Wi-Fi. A VPN is never
     * one: the Shield is on the Wi-Fi itself, whatever mobile data or a VPN would rather route.
     */
    private Network wifi(byte[] to) {
        Network first = null;
        for (Network n : nets.getAllNetworks()) {
            NetworkCapabilities c = nets.getNetworkCapabilities(n);
            if (c == null || !c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                continue;
            }
            if (first == null) first = n;
            LinkProperties p = to == null ? null : nets.getLinkProperties(n);
            if (p != null) for (LinkAddress a : p.getLinkAddresses()) if (within(a, to)) return n;
        }
        return first;
    }

    /** Whether an IPv4 address lies in the network of this address of the phone's (a /24 if it gives none sensible). */
    static boolean within(LinkAddress a, byte[] to) {
        byte[] mine = a.getAddress().getAddress();
        if (mine.length != 4 || to.length != 4) return false;
        int bits = a.getPrefixLength();
        if (bits < 8 || bits > 30) bits = 24;
        for (int i = 0; i < bits; i++) {
            int mask = 0x80 >> (i % 8);
            if ((mine[i / 8] & mask) != (to[i / 8] & mask)) return false;
        }
        return true;
    }

    /**
     * A connected socket to the Shield, on the Wi-Fi that holds its address: also with a full-tunnel VPN, or with
     * mobile data the default because the router lost its internet. Where Android will not let the app pick the
     * network (a VPN that may not be bypassed refuses with EPERM), a plain socket, which such a VPN routes to the
     * home network itself. Tracked: stop() can cut it while it connects.
     */
    private Socket open(Network n, InetSocketAddress to, int timeout, boolean tracked) throws IOException {
        if (n != null) {
            Socket s = new Socket();
            boolean bound = false;
            try {
                n.bindSocket(s);
                bound = true;
            } catch (IOException | RuntimeException refused) {
                close(s);
            }
            if (bound) {
                if (tracked) connecting = s;
                try {
                    s.connect(to, timeout);
                    return s;
                } catch (IOException failed) {
                    close(s);
                    if (tracked && connecting == s) connecting = null;
                    if (!blocked(failed)) throw failed;
                }
            }
        }
        Socket s = new Socket();
        if (tracked) connecting = s;
        try {
            s.connect(to, timeout);
            return s;
        } catch (IOException failed) {
            close(s);
            if (tracked && connecting == s) connecting = null;
            throw failed;
        }
    }

    /** A connect that Android refused outright (not the Shield's silence): worth trying unbound at once. */
    private static boolean blocked(IOException e) {
        Throwable c = e.getCause();
        if (!(c instanceof ErrnoException)) return false;
        int n = ((ErrnoException) c).errno;
        return n == OsConstants.EPERM || n == OsConstants.EACCES || n == OsConstants.ENETUNREACH || n == ENONET;
    }

    /** Asks every address of the home network whether it is the Shield's remote port; the first to answer wins. */
    private String find() throws Exception {
        byte[] mine = null;
        Network n = wifi(null);
        LinkProperties link = n == null ? null : nets.getLinkProperties(n);
        if (link != null) {
            for (LinkAddress a : link.getLinkAddresses()) {
                if (a.getAddress() instanceof Inet4Address) mine = a.getAddress().getAddress();
            }
        }
        if (mine == null) return null;
        AtomicReference<String> found = new AtomicReference<>();
        ExecutorService pool = Executors.newFixedThreadPool(48);
        for (int i = 1; i < 255; i++) {
            byte[] b = {mine[0], mine[1], mine[2], (byte) i};
            pool.execute(() -> {
                if (found.get() != null) return;
                try {
                    InetAddress a = InetAddress.getByAddress(b);
                    try (Socket s = open(n, new InetSocketAddress(a, PORT), 400, false)) {
                        s.setSoTimeout(1500);
                        String hello = new Lines(s.getInputStream()).next(MAX_HELLO);
                        if (hello != null && hello.startsWith("hello ")) found.compareAndSet(null, a.getHostAddress());
                    }
                } catch (Exception none) {
                    // not here
                }
            });
        }
        pool.shutdown();
        pool.awaitTermination(8, TimeUnit.SECONDS);
        return found.get();
    }

    /** Lines from the Shield, read by hand so that none can grow past its limit in memory (BufferedReader's can). */
    private static final class Lines {
        private final InputStream in;
        private final byte[] buffer = new byte[8192];
        private int start, end;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream(256);

        Lines(InputStream in) {
            this.in = in;
        }

        /** The next line without its end; null when the Shield closed the line. Longer than limit: an IOException. */
        String next(int limit) throws IOException {
            line.reset();
            while (true) {
                if (start == end) {
                    int n = in.read(buffer, 0, buffer.length);
                    if (n < 0) return null;
                    start = 0;
                    end = n;
                }
                int at = start;
                while (at < end && buffer[at] != '\n') at++;
                if (line.size() + at - start > limit) throw new IOException("line too long");
                line.write(buffer, start, at - start);
                if (at < end) {
                    start = at + 1;
                    String s = new String(line.toByteArray(), StandardCharsets.UTF_8);
                    return s.endsWith("\r") ? s.substring(0, s.length() - 1) : s;
                }
                start = end;
            }
        }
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
}
