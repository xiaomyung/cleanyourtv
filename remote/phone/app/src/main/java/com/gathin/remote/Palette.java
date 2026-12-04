package com.gathin.remote;

import android.graphics.Bitmap;
import android.graphics.Color;

/**
 * An app picture's two colours, the way the launcher picks them for Home's backdrop (AppAdapter.palette in
 * launcher/, reimplemented here as the two apps share no code): hues are counted in 24 bins,
 * each pixel weighing more the more vivid and bright it is; the strongest bin is the main colour, the strongest
 * one at least 45 degrees away the second. A picture without colour (white on grey) gets a quiet blue-grey.
 */
final class Palette {
    private static final int[] NEUTRAL = {0xFF5C6F96, 0xFF7E8FB5};

    private Palette() {
    }

    static int[] of(Bitmap picture) {
        int[] colours = vivid(picture);
        return colours != null ? colours : NEUTRAL;
    }

    /** The two colours, or null for a picture without colour (a grey cover lets the app's colours stay). */
    static int[] vivid(Bitmap picture) {
        int n = 32;
        Bitmap small = Bitmap.createScaledBitmap(picture, n, n, true);
        float[] weight = new float[24], sat = new float[24], hsv = new float[3];
        float total = 0;
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int c = small.getPixel(x, y);
                if (Color.alpha(c) < 128) continue;
                Color.colorToHSV(c, hsv);
                float w = hsv[1] * hsv[1] * hsv[2];
                int bin = (int) (hsv[0] / 15f) % 24;
                weight[bin] += w;
                sat[bin] += w * hsv[1];
                total += w;
            }
        }
        if (small != picture) small.recycle();
        if (total < n * n * 0.005f) return null;
        int main = 0;
        for (int i = 1; i < 24; i++) if (weight[i] > weight[main]) main = i;
        int second = -1;
        for (int i = 0; i < 24; i++) {
            int apart = Math.min(Math.abs(i - main), 24 - Math.abs(i - main));
            if (apart >= 3 && (second < 0 || weight[i] > weight[second])) second = i;
        }
        int first = colour(main, sat[main] / weight[main]);
        // No real second colour: a neighbour of the main one, so the light still has two tones.
        boolean real = second >= 0 && weight[second] > weight[main] * 0.12f;
        return new int[]{first, real ? colour(second, sat[second] / weight[second]) : colour((main + 2) % 24, sat[main] / weight[main] * 0.8f)};
    }

    private static int colour(int bin, float saturation) {
        return Color.HSVToColor(new float[]{bin * 15f + 7.5f, Math.max(0.55f, Math.min(1f, saturation)), 1f});
    }
}
