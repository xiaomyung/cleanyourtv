package com.gathin.boothelper;

import android.os.SystemClock;
import android.util.Base64;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;

/**
 * The remote's hands. Not part of the app at run time: the helper starts it as the ADB shell user
 * (app_process, with this APK as the class path), because only the shell may put key presses into the system.
 * One process for the whole session, so a key costs one call (about 6 ms handled) where "input keyevent" starts
 * a new process each time (about 700 ms).
 *
 * Lines on its input, written by RemoteService only, which checks them first:
 *   d CODE   key down        u CODE   key up        p CODE   press        r CODE N   down again, held (repeat N)
 *   t BASE64 type this text
 * It ends when its input closes, so it never outlives the helper's connection.
 */
public final class Injector {
    private static Object manager;
    private static Method inject;
    private static long downAt;

    private Injector() {
    }

    public static void main(String[] args) throws Exception {
        Class<?> im = Class.forName("android.hardware.input.InputManager");
        manager = im.getMethod("getInstance").invoke(null);
        inject = im.getMethod("injectInputEvent", InputEvent.class, int.class);
        System.out.println("ready");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line; (line = in.readLine()) != null; ) {
            String[] w = line.trim().split(" +");
            if (w.length < 2) continue;
            try {
                switch (w[0]) {
                    case "d":
                        downAt = SystemClock.uptimeMillis();
                        key(KeyEvent.ACTION_DOWN, Integer.parseInt(w[1]), 0);
                        break;
                    case "r":
                        key(KeyEvent.ACTION_DOWN, Integer.parseInt(w[1]), Integer.parseInt(w[2]));
                        break;
                    case "u":
                        key(KeyEvent.ACTION_UP, Integer.parseInt(w[1]), 0);
                        break;
                    case "p":
                        downAt = SystemClock.uptimeMillis();
                        key(KeyEvent.ACTION_DOWN, Integer.parseInt(w[1]), 0);
                        key(KeyEvent.ACTION_UP, Integer.parseInt(w[1]), 0);
                        break;
                    case "t":
                        type(new String(Base64.decode(w[1], Base64.DEFAULT), StandardCharsets.UTF_8));
                        break;
                    default:
                        break;
                }
            } catch (Exception e) {
                System.out.println("error " + e);
            }
        }
    }

    private static void key(int action, int code, int repeat) throws Exception {
        send(new KeyEvent(downAt, SystemClock.uptimeMillis(), action, code, repeat, 0,
                KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD));
    }

    /**
     * As a keyboard would type it; characters no key makes are left out. One character at a time: for a whole
     * string, getEvents gives nothing at all when a single character has no key.
     */
    private static void type(String text) throws Exception {
        KeyCharacterMap keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD);
        char[] one = new char[1];
        for (int i = 0; i < text.length(); i++) {
            one[0] = text.charAt(i);
            KeyEvent[] events = keys.getEvents(one);
            if (events == null) continue;
            for (KeyEvent e : events) send(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0));
        }
    }

    private static void send(KeyEvent event) throws Exception {
        event.setSource(InputDevice.SOURCE_KEYBOARD);
        inject.invoke(manager, event, 0);
    }
}
