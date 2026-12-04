package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** dock_fit: a one-row dock gets as many slots as it has apps, from 3 to 7. */
public class DockFitTest {
    @Test
    public void oneSlotPerAppBetweenThreeAndSeven() {
        for (int apps = 3; apps <= 7; apps++) assertEquals(apps, MainActivity.dockFitColumns(apps));
    }

    @Test
    public void fewAppsStillGetThreeSlots() {
        assertEquals(3, MainActivity.dockFitColumns(1));
        assertEquals(3, MainActivity.dockFitColumns(2));
    }

    @Test
    public void moreThanSevenStayAScrollAway() {
        assertEquals(7, MainActivity.dockFitColumns(8));
        assertEquals(7, MainActivity.dockFitColumns(40));
    }

    @Test
    public void noAppsLeavesTheDockAsItIs() {
        assertEquals(0, MainActivity.dockFitColumns(0));
    }
}
