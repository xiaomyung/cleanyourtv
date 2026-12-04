package com.gathin.auraclock;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.SystemClock;

/**
 * Hands the kept weather line to the launcher, which has no internet permission of its own: one row, "line" with the
 * city and "brief" without. A query when the answer is older than 30 minutes starts a new reading in the background,
 * so the next query has it; after a failed one, not again for 5 minutes. Read-only.
 */
public class WeatherProvider extends ContentProvider {
    private static volatile boolean reading;
    /**
     * When the last reading was started. A failed one keeps the answer stale, and Home asks on every return, so
     * without this each return started another attempt while offline; now it waits as the screensaver does.
     */
    private static volatile long triedAt;
    /** Short, so that Home's own second look a few seconds after it returns is not the only retry lost. */
    private static final long FIRST_RETRY_MS = 30000;

    @Override public boolean onCreate() { return true; }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) {
        long now = SystemClock.elapsedRealtime();
        if (Weather.stale(getContext()) && !reading && (triedAt == 0 || now - triedAt >= FIRST_RETRY_MS)) {
            reading = true;
            triedAt = now;
            new Thread(() -> {
                try {
                    Weather.fetch(getContext());
                } finally {
                    reading = false;
                }
            }, "weather").start();
        }
        MatrixCursor row = new MatrixCursor(new String[]{"line", "brief"});
        row.addRow(new Object[]{Weather.keptLine(getContext(), "line"), Weather.keptLine(getContext(), "brief")});
        return row;
    }

    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection, String[] args) { return 0; }
}
