package com.gathin.auraclock;

import android.service.dreams.DreamService;

/** The screensaver: slow colour clouds on black with a large drifting clock, the date and the weather. */
public class AuraDream extends DreamService {
    private Weather weather;
    private AuraView view;
    private boolean leaving;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        view = new AuraView(this);
        setContentView(view);
        weather = new Weather(this, view::setWeather);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        weather.start();
    }

    /**
     * Any key (the system asks the screensaver to wake): fade to black first, then leave. Home comes up out of
     * black, so the way out is as soft as the way in.
     */
    @Override
    public void onWakeUp() {
        if (leaving) return;
        leaving = true;
        if (view == null) finish();
        else view.fadeOut(this::finish);
    }

    @Override
    public void onDreamingStopped() {
        weather.stop();
        super.onDreamingStopped();
    }
}
