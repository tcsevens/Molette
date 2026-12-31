// SPDX-License-Identifier: MIT
package app.molette.tv.overlay;

import android.graphics.Rect;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import app.molette.tv.Journal;
import app.molette.tv.VolumeService;
import app.molette.tv.speaker.Format;

/** The small notification for a new sound format. It has a window and a time of its own, and makes room for the bar. */
final class FormatNote {
    private static final int SHOWN_MS = 3500, FADE_MS = 250;
    private static final int EDGE_X = 48, GAP = 12; // in dp

    private final VolumeService service;
    private final Overlay overlay;
    private final Handler ui;
    private NoteView view; // or null

    private final Runnable hide = new Runnable() {
        @Override public void run() { fadeOut(); }
    };

    FormatNote(VolumeService service, Overlay overlay, Handler ui) {
        this.service = service;
        this.overlay = overlay;
        this.ui = ui;
    }

    void show(Format format) {
        remove();
        NoteView v = new NoteView(service, format);
        v.setAlpha(0);
        try {
            overlay.windows().addView(v, place(v));
        } catch (RuntimeException e) {
            Journal.add("Can't draw: " + e);
            return;
        }
        view = v;
        v.animate().alpha(1).setDuration(FADE_MS);
        ui.postDelayed(hide, SHOWN_MS);
    }

    /** Something else was put on the screen: moves if it's in the way. */
    void makeRoom() {
        if (view != null) overlay.windows().updateViewLayout(view, place(view));
    }

    private WindowManager.LayoutParams place(NoteView v) {
        WindowManager.LayoutParams place = overlay.place(v.width(NoteView.HEIGHT), NoteView.HEIGHT, Spot.FORMAT, EDGE_X);
        DisplayMetrics metrics = service.getResources().getDisplayMetrics();
        Rect screen = new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
        Rect taken = new Rect();
        for (int tries = 0; tries < 2; tries++) { // away from one thing, it may meet another
            boolean meets = false;
            for (View other : overlay.shown()) {
                Rect theirs = area((WindowManager.LayoutParams) other.getLayoutParams(), screen);
                if (!Rect.intersects(theirs, area(place, screen))) continue;
                taken.union(theirs);
                meets = true;
            }
            if (!meets) break;
            avoid(taken, place, screen);
        }
        return place;
    }

    /** Where a window is, in pixels. */
    private static Rect area(WindowManager.LayoutParams p, Rect screen) {
        Rect area = new Rect();
        int height = p.height == WindowManager.LayoutParams.MATCH_PARENT ? screen.height() : p.height;
        Gravity.apply(p.gravity, p.width, height, screen, p.x, p.y, area);
        return area;
    }

    /** Goes beside what's taken from a side of the screen. In the middle it goes below or above, or beside if it's too tall. */
    private void avoid(Rect taken, WindowManager.LayoutParams place, Rect screen) {
        int gap = Math.round(GAP * service.getResources().getDisplayMetrics().density);
        int column = Spot.FORMAT.column(service), need = place.height + 2 * gap;
        boolean below = screen.bottom - taken.bottom >= need, above = taken.top >= need;
        if (column == 0) place.x = taken.right + gap;
        else if (column == 2) place.x = screen.right - taken.left + gap;
        else if (below || above) {
            place.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
            place.y = below && (Spot.FORMAT.row(service) < 2 || !above) ? taken.bottom + gap : taken.top - gap - place.height;
        } else place.x = taken.right + gap + place.width / 2 - screen.centerX();
    }

    private void fadeOut() {
        final NoteView leaving = view;
        if (leaving == null) return;
        leaving.animate().alpha(0).setDuration(FADE_MS).withEndAction(new Runnable() {
            @Override public void run() { if (view == leaving) remove(); }
        });
    }

    void remove() {
        ui.removeCallbacks(hide);
        View leaving = view;
        view = null;
        if (leaving == null) return;
        leaving.animate().cancel();
        overlay.windows().removeViewImmediate(leaving);
    }
}
