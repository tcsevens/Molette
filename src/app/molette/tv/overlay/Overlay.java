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
import app.molette.tv.speaker.Format;
import app.molette.tv.speaker.Speaker;
import java.util.ArrayList;
import java.util.List;

/**
 * What's drawn over the film: the volume bar, the panel of the two sound modes that opens from it, or a badge on its own
 * when a button changed a mode. The notification for a new sound format is in {@link FormatNote}.
 * Each is a window of its own, that never takes the keys: {@link app.molette.tv.Keys} does.
 * Everything here is on the main thread.
 */
public final class Overlay implements SpeakerControl.Display {
    /** How long OK has to be held on the bar to open the panel. */
    public static final int HOLD_OK_MS = 500;
    private static final int SHOWN_MS = 2000, PANEL_MS = 7000, FADE_MS = 180;
    private static final int BAR_X = 24, EDGE_Y = 27; // how far from the edges of the screen, in dp

    private final VolumeService service;
    private final Handler ui;
    private final FormatNote note;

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
        note = new FormatNote(service, this, ui);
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

    @Override public void formatChanged(boolean news) {
        Format format = control().format();
        if (format != null && bar() != null && bar().hasLogo()) bar().format(format);
        if (news && Prefs.isOn(service, Prefs.FORMAT_NOTE)) note.show(format);
    }

    /** Shows the notification for the format of now, or an example. */
    public void demoFormat() { note.show(control().format() == null ? Format.ATMOS : control().format()); }

    // The bar

    /** Shows the bar, or updates it if it's there. */
    private void show() {
        if (control().volume() < 0) return;
        boolean withRing = control().hasModes() && Prefs.isOn(service, Prefs.RING_IN_BAR);
        Format format = Prefs.isOn(service, Prefs.FORMAT_IN_BAR) ? control().format() : null;
        if (bar() == null || (ring() != null) != withRing || bar().hasLogo() != (format != null)) remove();
        try {
            if (view == null) addBar(withRing, format);
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        bar().set(control().volume(), control().muted() && Prefs.showsMute(service));
        appear();
    }

    private void addBar(boolean withRing, Format format) {
        int style = Bar.style(service);
        boolean left = Spot.BAR.column(service) == 0, withLogo = format != null;
        WindowManager.LayoutParams place = place(Bar.width(style, withRing, withLogo), Bar.height(style, withRing, withLogo));
        if (style == Bar.EDGE) { // always along a side
            place.gravity = Gravity.TOP | (left ? Gravity.LEFT : Gravity.RIGHT);
            place.height = WindowManager.LayoutParams.MATCH_PARENT;
            place.x = place.y = 0;
        }
        add(new VolumeView(service, style, Bar.number(service), left, false, withRing, format), place);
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
            note.makeRoom();
            refresh();
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
        }
    }

    /** How far from the bottom the panel has to be, not to cover the bar. All in dp. */
    private int panelBottom(int width) {
        DisplayMetrics metrics = service.getResources().getDisplayMetrics();
        int screen = Math.round(metrics.widthPixels / metrics.density), tall = Math.round(metrics.heightPixels / metrics.density);
        int style = Bar.style(service), column = Spot.BAR.column(service), row = Spot.BAR.row(service);
        boolean withRing = ring() != null, withLogo = bar().hasLogo();
        int barWidth = Bar.width(style, withRing, withLogo), barHeight = Bar.height(style, withRing, withLogo);
        int left = column == 0 ? BAR_X : column == 1 ? (screen - barWidth) / 2 : screen - BAR_X - barWidth;
        boolean meets = left < (screen + width) / 2 + 12 && left + barWidth > (screen - width) / 2 - 12;
        if (style == Bar.EDGE || !meets) return EDGE_Y;
        if (row == 2) return EDGE_Y + barHeight + 12;
        int under = row == 0 ? tall - EDGE_Y - barHeight : (tall - barHeight) / 2;
        return Math.max(2, Math.min(EDGE_Y, under - PanelView.HEIGHT - 8)); // lower, under a tall one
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

    WindowManager windows() { return service.getSystemService(WindowManager.class); }

    private float density() { return service.getResources().getDisplayMetrics().density; }

    /** What's on the screen, apart from the notification. */
    List<View> shown() {
        List<View> all = new ArrayList<>();
        if (view != null) all.add(view);
        if (panel != null) all.add(panel);
        return all;
    }

    /** Where the bar goes, for a window of this size in dp. */
    private WindowManager.LayoutParams place(int width, int height) { return place(width, height, Spot.BAR, BAR_X); }

    /** A window of this size, in one of the nine places, this far from the left or right edge. All in dp. */
    WindowManager.LayoutParams place(int width, int height, Spot spot, int edge) {
        WindowManager.LayoutParams place = new WindowManager.LayoutParams();
        place.width = Math.round(width * density());
        place.height = Math.round(height * density());
        place.format = PixelFormat.TRANSLUCENT;
        place.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        // Only to look at: the app below keeps the keys.
        place.flags = WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        place.setTitle(service.getString(R.string.app_name));
        place.gravity = spot.gravity(service);
        if (spot.column(service) != 1) place.x = Math.round(edge * density());
        if (spot.row(service) != 1) place.y = Math.round(EDGE_Y * density());
        return place;
    }

    private void add(View v, WindowManager.LayoutParams place) {
        v.setAlpha(0);
        windows().addView(v, place);
        view = v;
        note.makeRoom();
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

    /** The service stops. */
    public void removeAll() {
        note.remove();
        remove();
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
