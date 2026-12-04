package com.gathin.auraclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * The weather line, from Open-Meteo (no account, no key). Read when the screensaver starts and every 30 minutes
 * while it shows, 5 minutes after a failure; the last answer is kept for two hours so the line is there at once.
 */
final class Weather {
    interface Listener { void show(String line); }

    private static final long EVERY_MS = 30 * 60_000L, KEEP_MS = 2 * 60 * 60_000L;
    static final long RETRY_MS = 5 * 60_000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Listener listener;
    private final Context context;
    private boolean running;

    Weather(Context context, Listener listener) {
        this.listener = listener;
        this.context = context.getApplicationContext();
    }

    void start() {
        if (context.getString(R.string.city).trim().isEmpty()) return;
        running = true;
        String line = keptLine(context, "line");
        if (!line.isEmpty()) listener.show(line);
        if (stale(context)) read();
        else main.postDelayed(this::read, EVERY_MS);
    }

    void stop() {
        running = false;
        main.removeCallbacksAndMessages(null);
    }

    private void read() {
        Context app = context;
        new Thread(() -> {
            String result = fetch(app);
            main.post(() -> {
                if (!running) return;
                if (result != null) listener.show(result);
                main.postDelayed(this::read, result != null ? EVERY_MS : RETRY_MS);
            });
        }, "weather").start();
    }

    static SharedPreferences kept(Context context) {
        return context.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    /** True when the kept answer is older than the 30 minutes between two readings. */
    static boolean stale(Context context) {
        return System.currentTimeMillis() - kept(context).getLong("at", 0) > EVERY_MS;
    }

    /** The kept line while it is fresh enough to show: "line" with the city, "brief" without. Empty otherwise. */
    static String keptLine(Context context, String key) {
        SharedPreferences kept = kept(context);
        return System.currentTimeMillis() - kept.getLong("at", 0) < KEEP_MS ? kept.getString(key, "") : "";
    }

    /** Reads Open-Meteo on the calling thread and keeps the answer. Null when it could not be read. */
    static String fetch(Context context) {
        String city = context.getString(R.string.city).trim();
        if (city.isEmpty()) return null;
        boolean fahrenheit = context.getResources().getBoolean(R.bool.fahrenheit);
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + context.getString(R.string.latitude)
                + "&longitude=" + context.getString(R.string.longitude) + "&current=temperature_2m,weather_code"
                + (fahrenheit ? "&temperature_unit=fahrenheit" : "");
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
                JSONObject current = new JSONObject(out.toString("UTF-8")).getJSONObject("current");
                String brief = (Math.round(current.getDouble("temperature_2m")) + "\u00B0" + (fahrenheit ? "F" : "C")
                        + "   " + words(current.getInt("weather_code"))).toUpperCase(Locale.ROOT);
                String line = city.toUpperCase(Locale.ROOT) + "   " + brief;
                kept(context).edit().putString("line", line).putString("brief", brief)
                        .putLong("at", System.currentTimeMillis()).apply();
                return line;
            } finally {
                c.disconnect();
            }
        } catch (Exception offline) {
            // No network, or an answer that is not what was asked for: keep what there is and try again sooner.
            return null;
        }
    }

    /** WMO weather codes, as Open-Meteo sends them. */
    private static String words(int code) {
        switch (code) {
            case 0: return "Clear";
            case 1: return "Mostly clear";
            case 2: return "Partly cloudy";
            case 3: return "Overcast";
            case 45: case 48: return "Fog";
            case 51: case 53: case 55: return "Drizzle";
            case 56: case 57: return "Freezing drizzle";
            case 61: return "Light rain";
            case 63: return "Rain";
            case 65: return "Heavy rain";
            case 66: case 67: return "Freezing rain";
            case 71: return "Light snow";
            case 73: return "Snow";
            case 75: return "Heavy snow";
            case 77: return "Snow grains";
            case 80: case 81: case 82: return "Showers";
            case 85: case 86: return "Snow showers";
            case 95: return "Thunderstorm";
            case 96: case 99: return "Thunderstorm, hail";
            default: return "";
        }
    }
}
