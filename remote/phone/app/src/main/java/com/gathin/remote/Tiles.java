package com.gathin.remote;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * The quick settings tiles (the panel swiped down from the top, beside Wi-Fi and Bluetooth): the remote, play/pause,
 * and the TV's power. All three work from the lock screen without unlocking.
 *
 * While the panel shows a tile, the tile is bound to LinkService: it follows the link and what plays, and the link is
 * made ready for a press (checked, at full pace). A press goes through LinkService.press, which holds it while the
 * link is made, and buzzes and says so on the tile when the Shield cannot be reached. Away from the Shield's Wi-Fi
 * (or before the phone is paired) the play and power tiles are unavailable; the remote tile only away from its
 * Wi-Fi, so it can still be opened to pair.
 */
public final class Tiles {
    /** The notification that opens the remote over the lock screen (Remote.overLockScreen); MainActivity ends it. */
    static final int OPENING = 2;
    private static final String OPENING_CHANNEL = "opening";
    /** Without the remote on screen by then, the tile's usual way is taken. */
    private static final long OPENING_WAIT_MS = 1200;

    private Tiles() {
    }

    /** What the three tiles share: the binding while on show, and drawing only what changed. */
    abstract static class Base extends TileService implements LinkService.Follower {
        final Handler main = new Handler(Looper.getMainLooper());
        LinkService link;
        private boolean binding;
        /** What the tile showed last (state, label, subtitle); null: show it again. */
        private String shown;
        private final ServiceConnection bound = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                link = ((LinkService.Local) binder).service();
                link.follow(Base.this);
                changed();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                link = null;
            }
        };

        @Override
        public void onStartListening() {
            super.onStartListening();
            shown = null;
            if (binding) {
                changed();
                return;
            }
            // Started as well as bound, so the link stays once the panel closes.
            LinkService.start(this);
            binding = bindService(new Intent(this, LinkService.class), bound, BIND_AUTO_CREATE);
        }

        @Override
        public void onStopListening() {
            unbind();
            super.onStopListening();
        }

        @Override
        public void onDestroy() {
            unbind();
            main.removeCallbacksAndMessages(null);
            super.onDestroy();
        }

        private void unbind() {
            if (link != null) link.unfollow(this);
            link = null;
            if (binding) unbindService(bound);
            binding = false;
        }

        @Override
        public void onClick() {
            LinkService s = link;
            if (s != null) {
                tap(s);
                return;
            }
            // Tapped before the binding is through: the service takes the press itself.
            String what = press();
            if (what != null) {
                try {
                    startService(new Intent(this, LinkService.class).setAction(LinkService.PRESS)
                            .setData(Uri.fromParts("shield", what, null)).putExtra(LinkService.TICK, false));
                } catch (IllegalStateException notNow) {
                    // not allowed at this moment: nothing to do but leave it
                }
            } else {
                tap(null);
            }
        }

        /** The press this tile makes (LinkService.press), or null for one of its own (tap). */
        abstract String press();

        void tap(LinkService s) {
            s.press(press(), false);
        }

        /** The tile as it should look with what the service knows. */
        abstract void look(Tile t, LinkService s);

        @Override
        public void changed() {
            Tile t = getQsTile();
            LinkService s = link;
            if (t == null || s == null) return;
            look(t, s);
            String now = t.getState() + "\n" + t.getLabel() + "\n" + (Build.VERSION.SDK_INT >= 29 ? t.getSubtitle() : "");
            if (now.equals(shown)) return;
            shown = now;
            t.updateTile();
        }

        static void subtitle(Tile t, CharSequence text) {
            if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(text);
        }

        /** The common words under a tile: a press that just failed, or why the Shield cannot be reached. */
        static String trouble(LinkService s) {
            String failed = s.failure();
            if (failed != null) return failed;
            String away = s.unreachable();
            if (away != null) return away;
            if (s.linked()) return null;
            // Tried for a while without an answer: a tap still tries once more.
            return s.resting() ? "Shield not reachable" : "Connecting…";
        }
    }

    /** "Shield remote": opens the remote, over the lock screen too, without unlocking. */
    public static class Remote extends Base {
        @Override
        String press() {
            return null;
        }

        @Override
        void look(Tile t, LinkService s) {
            boolean away = s.paired() && !s.atHomeWifi();
            t.setState(away ? Tile.STATE_UNAVAILABLE : Tile.STATE_INACTIVE);
            t.setLabel("Shield remote");
            String trouble = trouble(s);
            subtitle(t, trouble != null ? trouble : "Connected");
        }

        @Override
        void tap(LinkService s) {
            Intent remote = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) open(remote);
            else startOld(remote);
        }

        /** Before Android 14 the tile starts it itself: it then shows over the lock screen as it is. */
        @SuppressWarnings("deprecation")
        @SuppressLint("StartActivityAndCollapseDeprecated")
        private void startOld(Intent remote) {
            startActivityAndCollapse(remote);
        }

        @TargetApi(34)
        private void open(Intent remote) {
            PendingIntent open = PendingIntent.getActivity(this, 0, remote, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            if (isLocked() && overLockScreen(open)) return;
            startActivityAndCollapse(open);
        }

        /**
         * Android 14 on, a tile's activity opens only after unlocking. The remote shows over the lock screen by
         * itself (showWhenLocked), so it is opened the way an alarm clock opens there: by a notification with a
         * full-screen intent, which Android starts at once while the phone is locked; the remote ends that
         * notification as it comes up. If the app may not do that, or the remote is not up within a moment, the
         * tile's usual way is taken (unlock, then the remote).
         */
        @TargetApi(34)
        private boolean overLockScreen(PendingIntent open) {
            NotificationManager notes = getSystemService(NotificationManager.class);
            if (notes == null || !notes.areNotificationsEnabled() || !notes.canUseFullScreenIntent()) return false;
            NotificationChannel channel = new NotificationChannel(OPENING_CHANNEL, "Opening the remote", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Opens the remote over the lock screen from its quick settings tile, and goes at once");
            channel.setSound(null, null);
            channel.enableVibration(false);
            channel.setShowBadge(false);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            notes.createNotificationChannel(channel);
            NotificationChannel kept = notes.getNotificationChannel(OPENING_CHANNEL);
            if (kept == null || kept.getImportance() < NotificationManager.IMPORTANCE_HIGH) return false;
            long asked = SystemClock.uptimeMillis();
            notes.notify(OPENING, new Notification.Builder(this, OPENING_CHANNEL)
                    .setSmallIcon(R.drawable.ic_status)
                    .setContentTitle("Opening the remote")
                    .setContentIntent(open)
                    .setFullScreenIntent(open, true)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setAutoCancel(true)
                    .setTimeoutAfter(4000)
                    .build());
            main.postDelayed(() -> {
                notes.cancel(OPENING);
                if (MainActivity.started || MainActivity.startedAt >= asked) return;
                startActivityAndCollapse(open);
            }, OPENING_WAIT_MS);
            return true;
        }
    }

    /** "Play/Pause": the TV's play/pause; on while it plays, the title under it. */
    public static class Play extends Base {
        @Override
        String press() {
            return "toggle";
        }

        @Override
        void look(Tile t, LinkService s) {
            Playing.Track track = s.track();
            t.setState(s.unreachable() != null ? Tile.STATE_UNAVAILABLE
                    : track != null && track.playing ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setLabel("Play/Pause");
            String trouble = trouble(s);
            subtitle(t, trouble != null ? trouble : track == null ? "Nothing playing" : shorter(track.title));
        }

        private static String shorter(String title) {
            return title.length() <= 24 ? title : title.substring(0, 23).trim() + "…";
        }
    }

    /** "TV power": the power key, as the remote's own power button; on while the Shield is on. */
    public static class Power extends Base {
        @Override
        String press() {
            return LinkService.POWER;
        }

        @Override
        void look(Tile t, LinkService s) {
            int awake = s.awake();
            t.setState(s.unreachable() != null ? Tile.STATE_UNAVAILABLE : awake == 1 ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
            t.setLabel("TV power");
            String trouble = trouble(s);
            // An older helper does not say whether the Shield is on: the tile is then just the key.
            subtitle(t, trouble != null ? trouble : awake == 1 ? "On" : awake == 0 ? "Asleep" : "Power key");
        }
    }
}
