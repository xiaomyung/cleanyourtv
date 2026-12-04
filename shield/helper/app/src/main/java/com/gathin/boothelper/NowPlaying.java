package com.gathin.boothelper;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * What plays on the TV, for the phone remote's Now Playing strip: the media session Android would show in its own
 * media controls, the one playing first, else the one paused. Android lists the sessions only to an allowed
 * notification listener; MediaAccess is that, and the helper allows it to itself through the ADB shell.
 *
 * Lines to the phone (RemoteService passes them on):
 *   "np none"                                            nothing playing or paused
 *   "np STATE POSITION DURATION SPEED PACKAGE TITLE ARTIST ART SEEK"
 *       STATE play or pause; POSITION and DURATION in ms (DURATION 0: not known, a live stream); SPEED how fast
 *       the position moves (0 while paused or waiting for data); TITLE and ARTIST base64 of UTF-8, "-" when there
 *       is none; ART a short hash of the cover, "-" without one; SEEK 1 when "seek MS" works in this session.
 *   "art HASH JPEG" (base64) or "art -", the answer to "art".
 * Sent when the session changes, never on a timer: the phone moves the position on by itself from SPEED. After a
 * "seek" it is sent once more a moment later whatever happened, as an app may ignore the seek without a word.
 * The cover is only made small and hashed while a phone is connected.
 *
 * Everything runs on one thread of its own; the lines go out through each phone's queue (Client.say).
 */
final class NowPlaying {
    private static final String TAG = "BootHelper";
    /** The cover's longest side on the phone; a strip of about 50 dp needs no more, and the line stays small. */
    private static final int ART_SIDE = 256;
    /** A position report closer than this to where the phone already counts is not worth a line. */
    private static final long DRIFT_MS = 1500;
    /** How long after a "seek" the phones are told where it really is, taken or not. */
    private static final long SEEK_REPORT_MS = 2000;

    private final Context context;
    private final Consumer<String> tell;
    /** Whether any phone is connected: without one, a new cover is not worth making small (see snapshot). */
    private final BooleanSupplier listened;
    private final HandlerThread thread = new HandlerThread("remote-media");
    private final Handler handler;
    private final ComponentName access;
    private final Map<MediaSession.Token, Watch> watched = new HashMap<>();
    private MediaSessionManager sessions;
    /** The sessions can be read; listening: Android tells this when the list changes. */
    private boolean tracking, listening;
    private long triedAt = -60000;
    /** The sessions in Android's order, and the one the phones are shown. */
    private List<MediaController> order;
    private Watch top;
    /** What the phones were told last, to say nothing when nothing changed. */
    private Snapshot sent = Snapshot.NONE;
    /** The next refresh tells the phones even if nothing seems to have changed (after a seek). */
    private boolean force;
    private volatile Snapshot shown = Snapshot.NONE;
    private volatile Art art = Art.NONE;

    private final MediaSessionManager.OnActiveSessionsChangedListener changed = this::rewatch;
    private final Runnable report = () -> {
        // Read afresh rather than from what the session last said: an app that took the seek without a word
        // (no new state) would otherwise be reported back at the old place.
        Watch w = top;
        if (w != null) {
            try {
                PlaybackState now = w.controller.getPlaybackState();
                if (now != null) w.state = now;
            } catch (RuntimeException gone) {
                // the session just ended: its callback says so
            }
        }
        force = true;
        refresh();
    };

    NowPlaying(Context context, Consumer<String> tell, BooleanSupplier listened) {
        this.context = context;
        this.tell = tell;
        this.listened = listened;
        access = new ComponentName(context, MediaAccess.class);
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    void start() {
        handler.post(this::track);
    }

    /** A phone connected: if the sessions could not be read yet, try again (at most every 30 s). */
    void ensure() {
        handler.post(() -> {
            if (!tracking && SystemClock.elapsedRealtime() - triedAt > 30000) track();
        });
    }

    void stop() {
        handler.post(() -> {
            if (listening) sessions.removeOnActiveSessionsChangedListener(changed);
            for (Watch w : watched.values()) w.controller.unregisterCallback(w);
            watched.clear();
            tracking = false;
            thread.quitSafely();
        });
    }

    /**
     * A phone just connected: what plays, with the position as it is now. Said on this class's thread, so it
     * cannot overtake a newer np. A cover that changed while no phone was connected is made ready first.
     */
    void greet(Consumer<String> to) {
        handler.post(() -> {
            if (top != null && top.artDirty) refresh();
            to.accept(shown.line(SystemClock.elapsedRealtime()));
        });
    }

    String artLine() {
        Art a = art;
        return a.hash.equals("-") ? "art -" : "art " + a.hash + " " + a.data;
    }

    /**
     * The phone's progress bar was let go there. Only where the session itself offers seeking. The phone shows
     * the new place at once; a moment later it is told where it really is, in case the app did not go there.
     */
    void seek(long ms) {
        handler.post(() -> {
            handler.removeCallbacks(report);
            handler.postDelayed(report, SEEK_REPORT_MS);
            Watch w = top;
            if (w == null || w.state == null || (w.state.getActions() & PlaybackState.ACTION_SEEK_TO) == 0) return;
            long duration = duration(w.meta);
            long to = Math.max(0, duration > 0 ? Math.min(ms, duration) : ms);
            try {
                w.controller.getTransportControls().seekTo(to);
            } catch (RuntimeException gone) {
                Log.w(TAG, "remote: seek not taken (" + gone + ")");
            }
        });
    }

    /** Allows the listener to itself when it is not yet, then follows the sessions. */
    private void track() {
        triedAt = SystemClock.elapsedRealtime();
        boolean asked = false;
        if (!allowed()) {
            try {
                // Fixed text: the component is this app's own.
                Adb.shell(context, "cmd notification allow_listener " + access.flattenToString(), 1000);
                asked = true;
            } catch (Exception failed) {
                Log.w(TAG, "remote: could not allow reading what plays (" + failed + ")");
            }
        }
        try {
            if (sessions == null) sessions = context.getSystemService(MediaSessionManager.class);
            // Read first: without leave this throws, and nothing is left registered.
            List<MediaController> now = sessions.getActiveSessions(access);
            if (!listening) {
                sessions.addOnActiveSessionsChangedListener(changed, access, handler);
                listening = true;
            }
            tracking = true;
            rewatch(now);
        } catch (SecurityException notYet) {
            Log.w(TAG, "remote: what plays is not readable yet (" + notYet.getMessage() + ")");
            // Just allowed: the system may take a moment to take it in. Once more, shortly.
            if (asked) handler.postDelayed(() -> {
                if (!tracking) track();
            }, 3000);
        } catch (RuntimeException odd) {
            Log.w(TAG, "remote: media sessions not readable", odd);
        }
    }

    private boolean allowed() {
        String list = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (list == null) return false;
        for (String one : list.split(":")) {
            ComponentName c = ComponentName.unflattenFromString(one);
            if (access.equals(c)) return true;
        }
        return false;
    }

    /** The sessions now there: a callback on each new one, none left on those gone. */
    private void rewatch(List<MediaController> now) {
        Map<MediaSession.Token, MediaController> live = new HashMap<>();
        if (now != null) for (MediaController c : now) live.put(c.getSessionToken(), c);
        for (Iterator<Map.Entry<MediaSession.Token, Watch>> i = watched.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<MediaSession.Token, Watch> e = i.next();
            if (!live.containsKey(e.getKey())) {
                e.getValue().controller.unregisterCallback(e.getValue());
                i.remove();
            }
        }
        for (Map.Entry<MediaSession.Token, MediaController> e : live.entrySet()) {
            if (watched.containsKey(e.getKey())) continue;
            Watch w = new Watch(e.getValue());
            watched.put(e.getKey(), w);
            e.getValue().registerCallback(w, handler);
        }
        // Android's order: the most recently active first.
        order = now;
        refresh();
    }

    /** Which session is on top now, and what the phones should know about it; told only when it changed. */
    private void refresh() {
        Watch playing = null, paused = null;
        if (order != null) {
            for (MediaController c : order) {
                Watch w = watched.get(c.getSessionToken());
                if (w == null) continue;
                String s = word(w.state);
                if (s.equals("play") && playing == null) playing = w;
                else if (s.equals("pause") && paused == null) paused = w;
            }
        }
        top = playing != null ? playing : paused;
        if (top == null) art = Art.NONE;
        Snapshot next = top == null ? Snapshot.NONE : snapshot(top);
        shown = next;
        long now = SystemClock.elapsedRealtime();
        if (!force && next.sameAs(sent) && Math.abs(next.position(now) - sent.position(now)) < DRIFT_MS) return;
        force = false;
        sent = next;
        tell.accept(next.line(now));
    }

    private Snapshot snapshot(Watch w) {
        // No phone to show it to: the old hash stands in until one connects (greet makes it then).
        if (w.artDirty && listened.getAsBoolean()) {
            w.artDirty = false;
            w.art = encode(cover(w.meta));
        }
        art = w.art;
        PlaybackState s = w.state;
        String word = word(s);
        long position = s.getPosition();
        boolean moving = word.equals("play") && s.getState() != PlaybackState.STATE_BUFFERING
                && s.getState() != PlaybackState.STATE_CONNECTING;
        long duration = duration(w.meta);
        boolean seek = duration > 0 && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
        return new Snapshot(word, Math.max(0, position), s.getLastPositionUpdateTime(), duration,
                moving ? s.getPlaybackSpeed() : 0f, w.controller.getPackageName(),
                text(w.meta, true), text(w.meta, false), w.art.hash, seek);
    }

    private static String word(PlaybackState s) {
        if (s == null) return "none";
        switch (s.getState()) {
            case PlaybackState.STATE_PLAYING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:
                return "play";
            case PlaybackState.STATE_PAUSED:
                return "pause";
            default:
                return "none";
        }
    }

    private static long duration(MediaMetadata meta) {
        return meta == null ? 0 : Math.max(0, meta.getLong(MediaMetadata.METADATA_KEY_DURATION));
    }

    /** The title, or the artist (or channel); apps fill different keys, some only the description. */
    private static String text(MediaMetadata meta, boolean title) {
        if (meta == null) return "";
        String[] keys = title
                ? new String[]{MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE}
                : new String[]{MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_AUTHOR};
        for (String k : keys) {
            CharSequence v = meta.getText(k);
            if (v != null && v.toString().trim().length() > 0) return clip(v.toString().trim());
        }
        MediaDescription d = meta.getDescription();
        CharSequence v = d == null ? null : title ? d.getTitle() : d.getSubtitle();
        return v == null ? "" : clip(v.toString().trim());
    }

    private static String clip(String s) {
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    /** The picture the app gave as a bitmap; one only given by address (a URI) is left out. */
    private static Bitmap cover(MediaMetadata meta) {
        if (meta == null) return null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART,
                MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            Bitmap b = meta.getBitmap(k);
            if (b != null && b.getWidth() > 0 && b.getHeight() > 0) return b;
        }
        return null;
    }

    /** Small, as a JPEG on black (an icon with see-through parts too), and a short hash of it. */
    private static Art encode(Bitmap b) {
        if (b == null) return Art.NONE;
        Bitmap copy = null;
        try {
            if (b.getConfig() == Bitmap.Config.HARDWARE) b = copy = b.copy(Bitmap.Config.ARGB_8888, false);
            float k = Math.min(1f, ART_SIDE / (float) Math.max(b.getWidth(), b.getHeight()));
            int w = Math.max(1, Math.round(b.getWidth() * k)), h = Math.max(1, Math.round(b.getHeight() * k));
            Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            c.drawColor(Color.BLACK);
            c.drawBitmap(b, null, new Rect(0, 0, w, h), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 82, jpeg);
            small.recycle();
            byte[] bytes = jpeg.toByteArray();
            byte[] digest = MessageDigest.getInstance("SHA-1").digest(bytes);
            StringBuilder hash = new StringBuilder();
            for (int i = 0; i < 5; i++) hash.append(String.format("%02x", digest[i]));
            return new Art(hash.toString(), Base64.encodeToString(bytes, Base64.NO_WRAP));
        } catch (Exception | OutOfMemoryError odd) {
            Log.w(TAG, "remote: cover not usable (" + odd + ")");
            return Art.NONE;
        } finally {
            // Ours alone; the app's own picture is left to the session.
            if (copy != null) copy.recycle();
        }
    }

    /** One session followed: what it said last, kept here so a change elsewhere costs no call to the app. */
    private final class Watch extends MediaController.Callback {
        final MediaController controller;
        PlaybackState state;
        MediaMetadata meta;
        Art art = Art.NONE;
        boolean artDirty = true;

        Watch(MediaController controller) {
            this.controller = controller;
            try {
                state = controller.getPlaybackState();
                meta = controller.getMetadata();
            } catch (RuntimeException gone) {
                // a session that just ended: the next list leaves it out
            }
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState s) {
            state = s;
            refresh();
        }

        @Override
        public void onMetadataChanged(MediaMetadata m) {
            meta = m;
            artDirty = true;
            refresh();
        }

        @Override
        public void onSessionDestroyed() {
            state = null;
            refresh();
        }
    }

    private static final class Art {
        static final Art NONE = new Art("-", "");
        final String hash, data;

        Art(String hash, String data) {
            this.hash = hash;
            this.data = data;
        }
    }

    private static final class Snapshot {
        static final Snapshot NONE = new Snapshot("none", 0, 0, 0, 0f, "", "", "", "-", false);
        final String state, pkg, title, artist, art;
        final long position, at, duration;
        final float speed;
        final boolean seek;

        Snapshot(String state, long position, long at, long duration, float speed, String pkg, String title,
                 String artist, String art, boolean seek) {
            this.state = state;
            this.position = position;
            this.at = at;
            this.duration = duration;
            this.speed = speed;
            this.pkg = pkg;
            this.title = title;
            this.artist = artist;
            this.art = art;
            this.seek = seek;
        }

        long position(long now) {
            long p = position;
            if (speed != 0f && at > 0 && now > at) p += (long) ((now - at) * speed);
            if (duration > 0) p = Math.min(p, duration);
            return Math.max(0, p);
        }

        boolean sameAs(Snapshot o) {
            return state.equals(o.state) && pkg.equals(o.pkg) && title.equals(o.title) && artist.equals(o.artist)
                    && art.equals(o.art) && duration == o.duration && speed == o.speed && seek == o.seek;
        }

        String line(long now) {
            if (state.equals("none")) return "np none";
            return "np " + state + " " + position(now) + " " + duration + " " + speed + " " + pkg + " "
                    + b64(title) + " " + b64(artist) + " " + art + " " + (seek ? 1 : 0);
        }

        private static String b64(String s) {
            return s.isEmpty() ? "-" : Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        }
    }
}
