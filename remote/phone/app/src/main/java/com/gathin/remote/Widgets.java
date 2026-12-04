package com.gathin.remote;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The home screen widgets, in the remote's glass. "Mini remote": the pad as a ring with its four arrows round OK,
 * back and home above it, volume down and up below, and play/pause between 10 s back and forward (rewind and fast
 * forward where the TV's app does not let the phone seek). "Shield apps": the Shield's Home apps in Home's order.
 *
 * Every button is a press through LinkService (LinkService.pressing): it ticks, and when the Shield cannot be
 * reached it buzzes twice and the widget's rim turns amber for a moment. The light at the top is the remote's dot:
 * green while connected, amber while the Shield's keys do not reach the TV, dim otherwise. Away from the Shield's
 * Wi-Fi the signs are dimmed, as the remote dims its controls. Before pairing every button (and the apps widget's
 * hint) opens the remote instead, where pairing is.
 *
 * Laid out for every size the home screen says the widget may take (Android 12 on gives them all: folded and
 * unfolded, upright and turned), so the ring stays round and the tiles keep their shape at any size. Drawn again
 * only when what it shows changes; a widget cannot move, so a change is a change of picture, nothing slides.
 */
public final class Widgets {
    /** The stage's margin and the room between controls (dp); the least a round button or pill is across (dp). */
    private static final float PAD = 12, GAP = 8, TOUCH = 44;
    /** The app pictures of one widget together stay under this many bytes: they all cross to the home screen at once. */
    private static final int PICTURE_BYTES = 512 * 1024, PICTURE_MAX = 320;
    private static final int GREEN = 0xFF7CFFB2, AMBER = 0xFFFFC46B, DIM = 0x66FFFFFF;
    /** The signs' opacity (of 255) away from the Shield's Wi-Fi. */
    private static final int SIGN_DIM = 102;
    /** The apps widget: up to three rows of up to eight. */
    private static final int ROWS = 3, PER_ROW = 8;
    private static final int[] SIGNS = {R.id.w_up_sign, R.id.w_down_sign, R.id.w_left_sign, R.id.w_right_sign, R.id.w_ok_sign,
            R.id.w_back_sign, R.id.w_home_sign, R.id.w_vol_down_sign, R.id.w_vol_up_sign, R.id.w_back10_sign, R.id.w_play_sign,
            R.id.w_forward10_sign};
    private static final int[] ROW_IDS = {R.id.w_row0, R.id.w_row1, R.id.w_row2};
    private static final int[] SLOT_IDS = {R.id.w_app0, R.id.w_app1, R.id.w_app2, R.id.w_app3, R.id.w_app4, R.id.w_app5,
            R.id.w_app6, R.id.w_app7, R.id.w_app8, R.id.w_app9, R.id.w_app10, R.id.w_app11, R.id.w_app12, R.id.w_app13,
            R.id.w_app14, R.id.w_app15, R.id.w_app16, R.id.w_app17, R.id.w_app18, R.id.w_app19, R.id.w_app20, R.id.w_app21,
            R.id.w_app22, R.id.w_app23};
    /** What each kind of widget showed last; null: draw again (a widget was added or resized). Main thread. */
    private static String remoteShown, appsShown;
    /** The presses, made once: each is the same token every time. */
    private static final Map<String, PendingIntent> presses = new HashMap<>();

    private Widgets() {
    }

    /** The "Mini remote" widget's provider. */
    public static class Remote extends AppWidgetProvider {
        @Override
        public void onUpdate(Context context, AppWidgetManager widgets, int[] ids) {
            // The link comes up for the presses to come (and the service then keeps this widget up to date).
            LinkService.start(context);
            remoteShown = null;
            Look look = look(LinkService.current);
            for (int id : ids) put(widgets, id, remote(context, widgets, id, look));
        }

        @Override
        public void onAppWidgetOptionsChanged(Context context, AppWidgetManager widgets, int id, Bundle options) {
            put(widgets, id, remote(context, widgets, id, look(LinkService.current)));
        }
    }

    /** The "Shield apps" widget's provider. */
    public static class Apps extends AppWidgetProvider {
        @Override
        public void onUpdate(Context context, AppWidgetManager widgets, int[] ids) {
            LinkService.start(context);
            appsShown = null;
            draw(context, widgets, ids);
        }

        @Override
        public void onAppWidgetOptionsChanged(Context context, AppWidgetManager widgets, int id, Bundle options) {
            draw(context, widgets, new int[]{id});
        }

        private void draw(Context context, AppWidgetManager widgets, int[] ids) {
            LinkService s = LinkService.current;
            if (s != null) {
                Look look = look(s);
                for (int id : ids) put(widgets, id, apps(context, widgets, id, s.apps(), look));
                return;
            }
            // The service is only starting: the apps kept on disk, read off the main thread. If the service is up
            // by the time they are read, it draws the widget itself, with what it knows.
            PendingResult done = goAsync();
            Context app = context.getApplicationContext();
            Handler main = new Handler(Looper.getMainLooper());
            new Thread(() -> {
                List<LinkService.App> kept = new ArrayList<>();
                for (LinkService.App a : LinkService.kept(app)) if (a.picture != null) kept.add(a);
                Look look = look(null);
                List<RemoteViews> drawn = new ArrayList<>();
                for (int id : ids) drawn.add(apps(app, widgets, id, kept, look));
                main.post(() -> {
                    if (LinkService.current == null) {
                        for (int i = 0; i < ids.length; i++) put(widgets, ids[i], drawn.get(i));
                    }
                    done.finish();
                });
            }, "widget-apps").start();
        }
    }

    /** From LinkService whenever something may have changed: a widget is drawn again only if it would look different. */
    static void refresh(LinkService s) {
        AppWidgetManager widgets = AppWidgetManager.getInstance(s);
        if (widgets == null) return;
        Look look = look(s);
        int[] remotes = widgets.getAppWidgetIds(new ComponentName(s, Remote.class));
        String shown = look.key();
        if (remotes.length > 0 && !shown.equals(remoteShown)) {
            remoteShown = shown;
            // One refused is drawn again at the next change.
            for (int id : remotes) if (!put(widgets, id, remote(s, widgets, id, look))) remoteShown = null;
        }
        int[] tiles = widgets.getAppWidgetIds(new ComponentName(s, Apps.class));
        List<LinkService.App> apps = s.apps();
        StringBuilder key = new StringBuilder().append(look.reach).append(look.failing).append(look.paired);
        for (LinkService.App a : apps) key.append(' ').append(a.pkg).append(System.identityHashCode(a.picture));
        if (tiles.length > 0 && !key.toString().equals(appsShown)) {
            appsShown = key.toString();
            for (int id : tiles) if (!put(widgets, id, apps(s, widgets, id, apps, look))) appsShown = null;
        }
    }

    /** What the widgets show of the link and of what plays. */
    private static final class Look {
        int led = DIM;
        boolean reach = true, failing, paired = true;
        /** 0: nothing known to play, 1: playing, 2: paused. */
        int play;
        boolean seek;

        String key() {
            return led + " " + reach + " " + failing + " " + paired + " " + play + " " + seek;
        }
    }

    /** From the service; without it (it is starting), the link as down and nothing known to play. */
    private static Look look(LinkService s) {
        Look l = new Look();
        if (s == null) return l;
        l.failing = s.failure() != null;
        l.reach = s.unreachable() == null;
        l.paired = s.paired();
        boolean on = s.linked();
        l.led = l.failing ? AMBER : on && !s.notReady() ? GREEN : on ? AMBER : DIM;
        Playing.Track t = s.track();
        l.play = t == null ? 0 : t.playing ? 1 : 2;
        l.seek = t != null && t.canSeek();
        return l;
    }

    // Mini remote.

    private static RemoteViews remote(Context c, AppWidgetManager widgets, int id, Look look) {
        return sized(widgets, id, size -> remoteFor(c, size, look));
    }

    private static RemoteViews remoteFor(Context c, SizeF size, Look look) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_remote);
        v.setInt(android.R.id.background, "setBackgroundResource", look.failing ? R.drawable.w_panel_fail : R.drawable.w_panel);
        v.setInt(R.id.w_led, "setColorFilter", look.led);
        v.setImageViewResource(R.id.w_play_sign, look.play == 1 ? R.drawable.w_pause : look.play == 2 ? R.drawable.w_resume : R.drawable.w_play);
        v.setImageViewResource(R.id.w_back10_sign, look.seek ? R.drawable.ic_back10 : R.drawable.w_rewind);
        v.setImageViewResource(R.id.w_forward10_sign, look.seek ? R.drawable.ic_forward10 : R.drawable.w_forward);
        v.setContentDescription(R.id.w_back10, look.seek ? "10 seconds back" : "Rewind");
        v.setContentDescription(R.id.w_forward10, look.seek ? "10 seconds forward" : "Fast forward");
        v.setContentDescription(R.id.w_play, look.play == 1 ? "Pause" : "Play");
        int alpha = look.reach ? 255 : SIGN_DIM;
        for (int sign : SIGNS) v.setInt(sign, "setImageAlpha", alpha);
        // Not paired yet (or the Shield forgot this phone): every button opens the remote, where pairing is.
        PendingIntent pair = look.paired ? null : opening(c);
        press(c, v, R.id.w_up, "p 19", pair);
        press(c, v, R.id.w_down, "p 20", pair);
        press(c, v, R.id.w_left, "p 21", pair);
        press(c, v, R.id.w_right, "p 22", pair);
        press(c, v, R.id.w_ok, "p 23", pair);
        press(c, v, R.id.w_back, "p 4", pair);
        press(c, v, R.id.w_home, "p 3", pair);
        press(c, v, R.id.w_vol_down, "p 25", pair);
        press(c, v, R.id.w_vol_up, "p 24", pair);
        press(c, v, R.id.w_back10, "back10", pair);
        press(c, v, R.id.w_play, "toggle", pair);
        press(c, v, R.id.w_forward10, "forward10", pair);
        if (pair != null) v.setOnClickPendingIntent(android.R.id.background, pair);
        if (Build.VERSION.SDK_INT >= 31 && size.getWidth() > 0 && size.getHeight() > 0) {
            placeRemote(v, size.getWidth(), size.getHeight());
        }
        return v;
    }

    /**
     * The layout for this size (dp). Upright or square: the ring with a round button in each corner of its area
     * (back, home; volume down, up), and under it three pills (10 s back, play/pause, 10 s forward), as the remote's
     * media row. Wide: the pills stand in a column beside the ring. The group keeps a sensible shape and sits in the
     * middle of whatever room is left. Android 12 on only (the layout's own numbers stand before that).
     */
    private static void placeRemote(RemoteViews v, float w, float h) {
        size(v, R.id.w_stage, w, h);
        place(v, R.id.w_led, w / 2 - 3, 4, 6, 6);
        float b, aw, ah, x0, y0;
        if (w > h * 1.3f) {
            float ph = (h - 2 * PAD - 2 * GAP) / 3, pw = clamp(ph * 2.2f, 56, 104);
            ah = h - 2 * PAD;
            b = clamp(ah * 0.2f, TOUCH, 56);
            aw = Math.min(ah * 1.45f, w - 2 * PAD - GAP - pw);
            x0 = (w - (aw + GAP + pw)) / 2;
            y0 = PAD;
            float px = x0 + aw + GAP;
            pill(v, R.id.w_back10, R.id.w_back10_sign, px, y0, pw, ph);
            pill(v, R.id.w_play, R.id.w_play_sign, px, y0 + ph + GAP, pw, ph);
            pill(v, R.id.w_forward10, R.id.w_forward10_sign, px, y0 + 2 * (ph + GAP), pw, ph);
        } else {
            b = clamp(Math.min(w, h) * 0.18f, TOUCH, 56);
            aw = w - 2 * PAD;
            ah = h - 2 * PAD - GAP - b;
            aw = Math.min(aw, ah * 1.45f);
            ah = Math.min(ah, aw * 1.2f);
            x0 = (w - aw) / 2;
            y0 = (h - (ah + GAP + b)) / 2;
            float pw = (aw - 2 * GAP) / 3, py = y0 + ah + GAP;
            pill(v, R.id.w_back10, R.id.w_back10_sign, x0, py, pw, b);
            pill(v, R.id.w_play, R.id.w_play_sign, x0 + pw + GAP, py, pw, b);
            pill(v, R.id.w_forward10, R.id.w_forward10_sign, x0 + 2 * (pw + GAP), py, pw, b);
        }
        round(v, R.id.w_back, R.id.w_back_sign, x0, y0, b);
        round(v, R.id.w_home, R.id.w_home_sign, x0 + aw - b, y0, b);
        round(v, R.id.w_vol_down, R.id.w_vol_down_sign, x0, y0 + ah - b, b);
        round(v, R.id.w_vol_up, R.id.w_vol_up_sign, x0 + aw - b, y0 + ah - b, b);
        // The ring in the middle of its area, as large as it can be while clear of the four corner buttons.
        float cx = x0 + aw / 2, cy = y0 + ah / 2;
        float reach = (float) Math.hypot(aw / 2 - b / 2, ah / 2 - b / 2);
        float d = Math.min(Math.min(aw, ah), 2 * (reach - b / 2 - GAP / 2));
        place(v, R.id.w_ring, cx - d / 2, cy - d / 2, d, d);
        float ok = d * 0.38f, arm = (d - ok) / 2, across = d * 0.44f, sign = d * 0.13f;
        place(v, R.id.w_ok, cx - ok / 2, cy - ok / 2, ok, ok);
        size(v, R.id.w_ok_sign, ok * 0.4f, ok * 0.4f);
        place(v, R.id.w_up, cx - across / 2, cy - d / 2, across, arm);
        place(v, R.id.w_down, cx - across / 2, cy + ok / 2, across, arm);
        place(v, R.id.w_left, cx - d / 2, cy - across / 2, arm, across);
        place(v, R.id.w_right, cx + ok / 2, cy - across / 2, arm, across);
        for (int arrow : new int[]{R.id.w_up_sign, R.id.w_down_sign, R.id.w_left_sign, R.id.w_right_sign}) size(v, arrow, sign, sign);
    }

    private static void round(RemoteViews v, int id, int sign, float x, float y, float b) {
        place(v, id, x, y, b, b);
        size(v, sign, b * 0.5f, b * 0.5f);
    }

    private static void pill(RemoteViews v, int id, int sign, float x, float y, float w, float h) {
        place(v, id, x, y, w, h);
        size(v, sign, h * 0.5f, h * 0.5f);
    }

    private static void place(RemoteViews v, int id, float x, float y, float w, float h) {
        if (Build.VERSION.SDK_INT < 31) return;
        v.setViewLayoutMargin(id, RemoteViews.MARGIN_LEFT, x, TypedValue.COMPLEX_UNIT_DIP);
        v.setViewLayoutMargin(id, RemoteViews.MARGIN_TOP, y, TypedValue.COMPLEX_UNIT_DIP);
        size(v, id, w, h);
    }

    private static void size(RemoteViews v, int id, float w, float h) {
        if (Build.VERSION.SDK_INT < 31) return;
        v.setViewLayoutWidth(id, w, TypedValue.COMPLEX_UNIT_DIP);
        v.setViewLayoutHeight(id, h, TypedValue.COMPLEX_UNIT_DIP);
    }

    private static float clamp(float x, float low, float high) {
        return Math.max(low, Math.min(high, x));
    }

    // Shield apps.

    /**
     * The apps in as many rows as keep the tiles largest for each size; each tile a 16:9 picture drawn here
     * (a banner rounded, or an icon on a glass tile), once per widget, at the largest size it is shown.
     */
    private static RemoteViews apps(Context c, AppWidgetManager widgets, int id, List<LinkService.App> apps, Look look) {
        int n = Math.min(apps.size(), ROWS * PER_ROW);
        float widest = 0;
        for (SizeF s : sizes(widgets, id)) widest = Math.max(widest, rows(n, s)[2]);
        float dp = c.getResources().getDisplayMetrics().density;
        int px = Math.round((widest > 0 ? widest : 72) * dp);
        // Under the shared limit, whatever the number of apps.
        int most = (int) Math.sqrt(PICTURE_BYTES / (double) Math.max(1, n) / 4 * 16 / 9);
        px = Math.max(48, Math.min(px, Math.min(most, PICTURE_MAX)));
        Bitmap[] pictures = new Bitmap[n];
        for (int i = 0; i < n; i++) pictures[i] = tile(apps.get(i), px);
        return sized(widgets, id, size -> appsFor(c, size, apps, pictures, look));
    }

    private static RemoteViews appsFor(Context c, SizeF size, List<LinkService.App> apps, Bitmap[] pictures, Look look) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_apps);
        v.setInt(android.R.id.background, "setBackgroundResource", look.failing ? R.drawable.w_panel_fail : R.drawable.w_panel);
        int n = pictures.length;
        v.setViewVisibility(R.id.w_hint, n == 0 ? View.VISIBLE : View.GONE);
        // The hint (no apps yet) opens the remote, which connects and fetches them.
        v.setOnClickPendingIntent(R.id.w_hint, opening(c));
        v.setViewVisibility(R.id.w_rows, n == 0 ? View.GONE : View.VISIBLE);
        float[] grid = rows(n, size);
        int rows = (int) grid[0], across = (int) grid[1];
        for (int r = 0; r < ROWS; r++) {
            v.setViewVisibility(ROW_IDS[r], r < rows ? View.VISIBLE : View.GONE);
            for (int s = 0; s < PER_ROW; s++) {
                int slot = SLOT_IDS[r * PER_ROW + s], at = r * across + s;
                if (r >= rows || s >= across) {
                    v.setViewVisibility(slot, View.GONE);
                } else if (at >= n) {
                    // The last row's empty places keep their room, so every tile is the same size.
                    v.setViewVisibility(slot, View.INVISIBLE);
                } else {
                    LinkService.App a = apps.get(at);
                    v.setViewVisibility(slot, View.VISIBLE);
                    v.setImageViewBitmap(slot, pictures[at]);
                    v.setInt(slot, "setImageAlpha", look.reach ? 255 : SIGN_DIM);
                    v.setContentDescription(slot, a.label);
                    v.setOnClickPendingIntent(slot, pressing(c, "app " + a.pkg));
                }
            }
        }
        return v;
    }

    /**
     * {rows, tiles per row, a tile's width in dp} for n apps in this size: the arrangement with the largest
     * tiles, fewer rows on a tie. An unknown size (0) gets one row.
     */
    private static float[] rows(int n, SizeF size) {
        if (n == 0) return new float[]{1, 1, 0};
        float w = size.getWidth() - 14, h = size.getHeight() - 14;
        float[] best = null;
        for (int r = 1; r <= ROWS; r++) {
            int across = (n + r - 1) / r;
            if (across > PER_ROW) continue;
            float tile = w <= 0 || h <= 0 ? 0 : Math.min(w / across, h / r * 16 / 9) - 6;
            if (best == null || tile > best[2] + 0.5f) best = new float[]{r, across, tile};
        }
        return best != null ? best : new float[]{ROWS, PER_ROW, 0};
    }

    /** One app's tile, w px wide and 16:9: a banner rounded as the remote's tiles, or the icon on a tile of glass. */
    private static Bitmap tile(LinkService.App a, int w) {
        int h = Math.round(w * 9f / 16);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float r = h * 0.2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap b = a.picture;
        if (a.banner) {
            // Filled to the edges (cut where its shape is not 16:9), with the corners drawn smooth.
            float scale = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
            BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            m.setScale(scale, scale);
            m.postTranslate((w - b.getWidth() * scale) / 2, (h - b.getHeight() * scale) / 2);
            shader.setLocalMatrix(m);
            p.setShader(shader);
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, p);
            return out;
        }
        float line = Math.max(1f, h / 60f);
        RectF box = new RectF(line / 2, line / 2, w - line / 2, h - line / 2);
        p.setShader(new LinearGradient(0, 0, 0, h, 0x2BFFFFFF, 0x12FFFFFF, Shader.TileMode.CLAMP));
        canvas.drawRoundRect(box, r, r, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(line);
        p.setColor(0x38FFFFFF);
        canvas.drawRoundRect(box, r, r, p);
        float side = h * 0.72f, scale = side / Math.max(b.getWidth(), b.getHeight());
        float iw = b.getWidth() * scale, ih = b.getHeight() * scale;
        canvas.drawBitmap(b, null, new RectF((w - iw) / 2, (h - ih) / 2, (w + iw) / 2, (h + ih) / 2),
                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    // Both.

    /** A widget's views for every size it may have (Android 12 on); before that, for the size it has now. */
    private static RemoteViews sized(AppWidgetManager widgets, int id, Function<SizeF, RemoteViews> make) {
        List<SizeF> sizes = sizes(widgets, id);
        if (Build.VERSION.SDK_INT >= 31 && sizes.size() > 1) {
            Map<SizeF, RemoteViews> each = new HashMap<>();
            for (SizeF s : sizes) each.put(s, make.apply(s));
            return new RemoteViews(each);
        }
        return make.apply(sizes.get(0));
    }

    /** The sizes in dp the home screen gives this widget; a size of 0 by 0 when it has not said yet. */
    @SuppressWarnings("deprecation")
    private static List<SizeF> sizes(AppWidgetManager widgets, int id) {
        Bundle o = widgets.getAppWidgetOptions(id);
        List<SizeF> all = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31 && o != null) {
            ArrayList<SizeF> given = o.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (given != null) {
                for (SizeF s : given) {
                    if (s != null && s.getWidth() > 0 && s.getHeight() > 0 && !all.contains(s) && all.size() < 12) all.add(s);
                }
            }
        }
        if (all.isEmpty()) {
            // Upright: the narrowest width and the tallest height.
            int w = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH);
            int h = o == null ? 0 : o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
            all.add(new SizeF(Math.max(0, w), Math.max(0, h)));
        }
        return all;
    }

    /** To the home screen; a refusal (the home screen gone, a picture too large) leaves the widget as it was. */
    private static boolean put(AppWidgetManager widgets, int id, RemoteViews views) {
        try {
            widgets.updateAppWidget(id, views);
            return true;
        } catch (RuntimeException refused) {
            return false;
        }
    }

    /** A button's press; instead, where given, what it opens. */
    private static void press(Context c, RemoteViews v, int id, String what, PendingIntent instead) {
        v.setOnClickPendingIntent(id, instead != null ? instead : pressing(c, what));
    }

    /** The remote itself, over the lock screen too, as the media card opens it. */
    private static PendingIntent opening(Context c) {
        return PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    /** Also from the thread that draws the apps widget before the service is up. */
    private static synchronized PendingIntent pressing(Context c, String what) {
        PendingIntent p = presses.get(what);
        if (p == null) {
            p = LinkService.pressing(c, what);
            presses.put(what, p);
        }
        return p;
    }
}
