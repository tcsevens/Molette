// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.graphics.PixelFormat;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import app.molette.tv.Journal;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.SpeakerControl;
import app.molette.tv.VolumeService;
import app.molette.tv.speaker.Speaker;

/**
 * What's drawn over the film: the volume bar, the panel of the two sound modes that opens from it, or a badge on its own
 * when a button changed a mode. Each is a window of its own, that never takes the keys: {@link app.molette.tv.Keys} does.
 * Everything here is on the main thread.
 */
public final class Overlay implements SpeakerControl.Display {
    /** How long OK has to be held on the bar to open the panel. */
    public static final int HOLD_OK_MS = 500;
    private static final int SHOWN_MS = 2000, PANEL_MS = 7000, FADE_MS = 180;
    private static final int EDGE_X = 48, EDGE_Y = 27; // the edge that some TVs cut off, in dp

    private final VolumeService service;
    private final Handler ui;

    private View view; // the bar or a badge, or null
    private PanelView panel; // with the bar only, or null
    private boolean fading;

    // The panel's state.
    private int choice; // the sound mode in focus
    private int changing = -1, refused = -1; // the mode being changed, and the one just refused

    private final Runnable hide = new Runnable() {
        @Override public void run() { fadeOut(); }
    };

    public Overlay(VolumeService service, Handler ui) {
        this.service = service;
        this.ui = ui;
    }

    private SpeakerControl control() { return service.control; }

    /** The bar on the screen, or null. */
    private VolumeView bar() { return view instanceof VolumeView ? (VolumeView) view : null; }

    /** The bar's own round for the sound modes, or null. */
    private Ring ring() { return bar() == null ? null : bar().ring(); }

    // From the speaker

    @Override public void volumeChanged() { show(); }

    @Override public void pressed(int direction) {
        if (bar() != null) bar().pressed(direction);
    }

    @Override public void modesChanged() { refresh(); }

    @Override public void modeChanging(int mode) {
        changing = mode;
        refused = -1;
        refresh();
    }

    @Override public void modeAnswered(int mode, boolean no, boolean say) {
        if (no) refused = mode;
        if (say) badge(mode, no);
    }

    @Override public void modeSettled() {
        changing = -1;
        refresh();
    }

    @Override public void speakerLost() {
        if (panel != null) remove(); // nothing left to choose
    }

    // The bar

    /** Shows the bar, or updates it if it's there. */
    private void show() {
        if (control().volume() < 0) return;
        boolean withRing = control().hasModes() && Prefs.isOn(service, Prefs.RING_IN_BAR);
        if (bar() == null || (ring() != null) != withRing) remove();
        try {
            if (view == null) addBar(withRing);
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        bar().set(control().volume(), control().muted() && Prefs.showsMute(service));
        appear();
    }

    private void addBar(boolean withRing) {
        int style = Bar.style(service);
        boolean left = Spot.column(service) == 0;
        WindowManager.LayoutParams place = place(Bar.width(style, withRing), Bar.height(style, withRing));
        if (style == Bar.EDGE) { // always along a side
            place.gravity = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
            place.height = WindowManager.LayoutParams.MATCH_PARENT;
            place.x = place.y = 0;
        }
        add(new VolumeView(service, style, Bar.number(service), left, false, withRing), place);
        refresh();
    }

    /** Shows the bar again at its new place. */
    public void moved() {
        remove();
        show();
    }

    // Holding OK on the bar

    /** OK is down: fills the bar's round while it's held. False if there's nothing to open. */
    public boolean holdRing() {
        if (fading || bar() == null || !control().hasModes()) return false;
        fill(true);
        hideIn(SHOWN_MS);
        return true;
    }

    public void letGoOfRing() { fill(false); }

    private void fill(boolean on) {
        if (ring() == null) return;
        ring().hold(on);
        view.invalidate();
    }

    // The panel

    public boolean panelOpen() { return panel != null && !fading; }

    public void openPanel() {
        if (bar() == null || !control().hasModes()) return;
        choice = control().modes()[0] >= 0 ? 0 : 1;
        refused = -1;
        addPanel();
        appear();
    }

    /** Moves to a sound mode, if the speaker has it. */
    public void panelTo(int mode) {
        if (control().modes()[mode] >= 0) choice = mode;
        keepPanel();
    }

    /** The sound mode in focus, or -1 while it can't be changed. */
    public int panelChoice() { return changing < 0 && control().modes()[choice] >= 0 ? choice : -1; }

    /** A key was pressed: the panel stays as long again. */
    public void keepPanel() {
        refresh();
        appear();
    }

    /** Puts the panel at the bottom, in the middle, or right above a bar that is already there. */
    private void addPanel() {
        if (panel != null) windows().removeViewImmediate(panel);
        panel = null;
        PanelView v = new PanelView(service);
        WindowManager.LayoutParams place = place(v.width(), PanelView.HEIGHT);
        place.gravity = Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM;
        place.x = 0;
        place.y = Math.round(panelBottom(v.width()) * density());
        try {
            windows().addView(v, place);
            panel = v;
            refresh();
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
        }
    }

    /** How far from the bottom the panel has to be, not to cover the bar. All in dp. */
    private int panelBottom(int width) {
        DisplayMetrics metrics = service.getResources().getDisplayMetrics();
        int screen = Math.round(metrics.widthPixels / metrics.density), tall = Math.round(metrics.heightPixels / metrics.density);
        int style = Bar.style(service), column = Spot.column(service), row = Spot.row(service);
        int barWidth = Bar.width(style, ring() != null), barHeight = Bar.height(style, ring() != null);
        int left = column == 0 ? EDGE_X : column == 1 ? (screen - barWidth) / 2 : screen - EDGE_X - barWidth;
        boolean meets = left < (screen + width) / 2 + 12 && left + barWidth > (screen - width) / 2 - 12;
        if (style == Bar.EDGE || !meets || row == 0) return EDGE_Y;
        if (row == 2) return EDGE_Y + barHeight + 12;
        return Math.max(8, Math.min(EDGE_Y, (tall - barHeight) / 2 - PanelView.HEIGHT - 8)); // lower, under a tall one
    }

    /** Draws the sound modes again, in the panel and in the bar's round. */
    private void refresh() {
        if (panel != null) panel.set(control().modes(), choice, changing, refused);
        if (ring() == null) return;
        ring().set(control().modes());
        view.invalidate();
    }

    // The badge

    /** Says that a sound mode changed, or didn't: with the bar's own round if it's there, or with one on its own. */
    private void badge(int mode, boolean no) {
        if (ring() == null || fading) {
            badge(mode, no, control().modes());
            return;
        }
        ring().pulse(mode, no);
        refresh();
        appear();
    }

    private void badge(int mode, boolean no, int[] modes) {
        remove();
        BadgeView v = new BadgeView(service);
        v.ring.set(modes);
        v.ring.pulse(mode, no);
        WindowManager.LayoutParams place = place(BadgeView.SIZE, BadgeView.SIZE);
        place.gravity = BadgeView.gravity(service);
        if (BadgeView.spot(service) != BadgeView.BAR) {
            place.x = 0;
            place.y = Math.round(EDGE_Y * density());
        }
        try {
            add(v, place);
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        appear();
    }

    /** Shows the badge as it would be, without changing anything. */
    public void demo() { badge(Speaker.NIGHT, false, new int[] {1, 0}); }

    // Windows

    private WindowManager windows() { return service.getSystemService(WindowManager.class); }

    private float density() { return service.getResources().getDisplayMetrics().density; }

    /** Where the bar goes, for a window of this size in dp. */
    private WindowManager.LayoutParams place(int width, int height) {
        WindowManager.LayoutParams place = new WindowManager.LayoutParams();
        place.width = Math.round(width * density());
        place.height = Math.round(height * density());
        place.format = PixelFormat.TRANSLUCENT;
        place.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        // Only to look at: the app below keeps the keys.
        place.flags = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        place.setTitle(service.getString(R.string.app_name));
        place.gravity = Spot.gravity(service);
        if (Spot.column(service) != 1) place.x = Math.round(EDGE_X * density());
        if (Spot.row(service) != 1) place.y = Math.round(EDGE_Y * density());
        return place;
    }

    private void add(View v, WindowManager.LayoutParams place) {
        v.setAlpha(0);
        windows().addView(v, place);
        view = v;
    }

    private void appear() {
        fading = false;
        fade(view, 1);
        if (panel != null) fade(panel, 1);
        hideIn(panelOpen() ? PANEL_MS : SHOWN_MS);
    }

    private static void fade(View v, int to) {
        v.animate().cancel();
        v.animate().alpha(to).setDuration(FADE_MS);
    }

    private void hideIn(int ms) {
        ui.removeCallbacks(hide);
        ui.postDelayed(hide, ms);
    }

    /** Fades out now, rather than when its time comes. */
    public void close() {
        ui.removeCallbacks(hide);
        fadeOut();
    }

    public void fadeOut() {
        if (view == null) return;
        final View leaving = view;
        fading = true;
        if (panel != null) panel.animate().alpha(0).setDuration(FADE_MS);
        view.animate().alpha(0).setDuration(FADE_MS).withEndAction(new Runnable() {
            @Override public void run() { if (view == leaving) remove(); }
        });
    }

    public void remove() {
        fading = false;
        View[] leaving = {panel, view};
        panel = null;
        view = null;
        for (View v : leaving) {
            if (v == null) continue;
            v.animate().cancel();
            windows().removeViewImmediate(v);
        }
    }
}
