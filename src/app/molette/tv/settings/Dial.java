// SPDX-License-Identifier: MIT
package app.molette.tv.settings;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import app.molette.tv.IconView;
import app.molette.tv.Look;
import app.molette.tv.MainActivity;
import app.molette.tv.Prefs;
import app.molette.tv.R;
import app.molette.tv.SpeakerControl;
import app.molette.tv.speaker.Speaker;

/** The speaker itself, live: its volume as a dial, its name, and buttons for the volume, mute and the sound modes. */
public final class Dial extends LinearLayout {
    /** Marks the + and the −, on which holding OK keeps going. */
    public static final String HOLDABLE = "volume";
    private static final int WIDTH = 328, REPEAT_MS = 150;

    private final Ui ui;
    private Navigator navigator;
    private final LinearLayout on, activate; // whether the service is on, or how to turn it on
    private final Hero hero;
    private final TextView room, state, refused;
    private final LinearLayout keys, modes;
    private final LinearLayout helpers; // when the speaker can't be found
    private final View[] chips = new View[2]; // one for each sound mode

    public Dial(Context c, Ui ui) {
        super(c);
        this.ui = ui;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);

        on = new LinearLayout(c);
        on.setGravity(Gravity.CENTER);
        on.addView(new IconView(c, IconView.CHECK, ColorStateList.valueOf(Look.GOOD)), ui.size(18, 18));
        ui.text(on, c.getString(R.string.access_on), 14, Look.REGULAR, Look.GOOD).setPadding(ui.dp(7), 0, 0, 0);
        addView(on, Ui.wrap());
        activate = activate();
        addView(activate, ui.below(WIDTH, 0));

        hero = new Hero(c);
        LayoutParams round = ui.size(208, 190);
        round.topMargin = ui.dp(10);
        addView(hero, round);
        room = ui.text(this, "", 20, Look.MEDIUM, Look.TEXT);
        room.setGravity(Gravity.CENTER);
        ui.spaceAbove(room, 8);
        state = ui.text(this, "", 14, Look.REGULAR, Look.SOFT);
        state.setGravity(Gravity.CENTER);

        keys = new LinearLayout(c);
        keys.setBaselineAligned(false);
        volumeKey("−", R.string.lower, -1);
        key(keys, c.getString(R.string.mute), R.string.mute_spoken, new Runnable() {
            @Override public void run() { if (Page.control() != null) Page.control().toggleMute(); }
        });
        volumeKey("+", R.string.raise, 1);
        addView(keys, ui.below(WIDTH, 14));

        modes = new LinearLayout(c);
        chip(Speaker.NIGHT, IconView.MOON, R.string.night);
        chip(Speaker.VOICE, IconView.VOICE, R.string.voice);
        addView(modes, ui.below(WIDTH, 8));
        refused = ui.text(this, c.getString(R.string.refused_why), 13, Look.REGULAR, Look.WARM);
        ui.spaceAbove(refused, 6);

        helpers = new LinearLayout(c);
        key(helpers, c.getString(R.string.see_list), R.string.by_hand, new Runnable() {
            @Override public void run() { navigator.openSearch(); }
        });
        key(helpers, c.getString(R.string.enter_ip), R.string.enter_ip, new Runnable() {
            @Override public void run() { navigator.openAddress(); }
        });
        addView(helpers, ui.below(WIDTH, 18));
    }

    /** For the buttons that open a page. */
    public void setNavigator(Navigator navigator) { this.navigator = navigator; }

    /** Follows the speaker. */
    public void update() {
        SpeakerControl control = Page.control();
        Speaker speaker = Page.speaker();
        boolean connected = speaker != null, seeking = control != null && !connected, late = seeking && control.late();
        on.setVisibility(control != null ? VISIBLE : GONE);
        activate.setVisibility(control != null ? GONE : VISIBLE);
        hero.set(connected ? control.volume() : -1, connected && control.muted());
        hero.seek(seeking, late);
        room.setText(connected ? speaker.name : string(seeking ? searchTitle(late) : R.string.app_name));
        state.setVisibility(seeking ? VISIBLE : GONE);
        if (seeking) state.setText(string(late ? R.string.late : isFixed() ? R.string.moment : R.string.patience));
        keys.setVisibility(seeking ? GONE : VISIBLE);
        modes.setVisibility(seeking ? GONE : VISIBLE);
        helpers.setVisibility(late ? VISIBLE : GONE);
        for (int i = 0; i < chips.length; i++) {
            int mode = connected ? control.modes()[i] : -1;
            if (connected != chips[i].isEnabled()) Ui.able(chips[i], connected);
            Ui.dim(chips[i], mode < 0);
            chips[i].setActivated(mode == 1);
        }
        refused.setVisibility(connected && control.refused() ? VISIBLE : INVISIBLE);
    }

    private boolean isFixed() { return !Prefs.host(getContext()).isEmpty(); }

    private int searchTitle(boolean late) {
        if (isFixed()) return late ? R.string.no_answer : R.string.connecting;
        return late ? R.string.not_found : R.string.searching;
    }

    private String string(int id) { return getContext().getString(id); }

    // Its buttons

    private TextView key(LinearLayout to, String sign, int spoken, Runnable action) {
        TextView v = ui.text(to, sign, sign.length() > 1 ? 15 : 24, Look.MEDIUM, ui.title);
        v.setGravity(Gravity.CENTER);
        v.setContentDescription(string(spoken));
        ui.pressable(v, action);
        LayoutParams p = new LayoutParams(0, ui.dp(48), 1);
        if (to.getChildCount() > 1) p.leftMargin = ui.dp(8);
        v.setLayoutParams(p);
        return v;
    }

    private void volumeKey(String sign, int spoken, final int direction) {
        View v = key(keys, sign, spoken, new Runnable() {
            @Override public void run() { if (Page.control() != null) Page.control().step(direction); }
        });
        v.setTag(HOLDABLE);
        v.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override public void onFocusChange(View on, boolean focused) {
                on.setSelected(focused);
                MainActivity.onVolume = focused;
            }
        });
        v.setOnKeyListener(new Holding(direction));
    }

    /** Holding OK keeps going, faster and faster, like the remote's own buttons. */
    private static final class Holding implements OnKeyListener {
        private final int direction;
        private boolean going;
        private long last;

        Holding(int direction) { this.direction = direction; }

        @Override public boolean onKey(View on, int code, KeyEvent e) {
            if (code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER) return false;
            if (e.getAction() == KeyEvent.ACTION_UP) {
                boolean was = going;
                going = false;
                if (was) on.setPressed(false);
                return was; // otherwise a simple press
            }
            if (e.getRepeatCount() == 0) {
                going = false;
                return false;
            }
            if (Page.control() == null) return false;
            if (!going || e.getEventTime() - last >= REPEAT_MS) {
                last = e.getEventTime();
                Page.control().stepHeld(direction, e.getEventTime() - e.getDownTime());
            }
            going = true;
            return true;
        }
    }

    /** A sound mode, on or off. Gray for a speaker without it. */
    private void chip(final int mode, int icon, int name) {
        int focused = android.R.attr.state_focused, selected = android.R.attr.state_selected, activated = android.R.attr.state_activated;
        ColorStateList ink = new ColorStateList(new int[][] {{selected}, {activated}, {}},
                new int[] {Look.ON_FOCUS, Look.ON_TEXT, Look.TEXT});
        LinearLayout chip = new LinearLayout(getContext());
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(ui.dp(10), 0, ui.dp(4), 0);
        ui.pressable(chip, new Runnable() {
            @Override public void run() {
                if (Page.lacks(mode)) Toast.makeText(getContext(), string(R.string.exclusive), Toast.LENGTH_SHORT).show();
                else if (Page.control() != null) Page.control().toggleMode(mode, false);
            }
        });
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {focused, activated}, ui.shape(Look.ON_TEXT));
        back.addState(new int[] {focused}, ui.shape(Look.FOCUS));
        back.addState(new int[] {activated}, ui.shape(Look.ON));
        back.addState(new int[0], ui.shape(Look.CARD));
        chip.setBackground(back);
        chip.addView(new IconView(getContext(), icon, ink), ui.size(22, 22));
        ui.text(chip, string(name), 13, Look.MEDIUM, ink).setPadding(ui.dp(8), 0, 0, 0);
        LayoutParams p = new LayoutParams(0, ui.dp(52), 1);
        if (modes.getChildCount() > 0) p.leftMargin = ui.dp(8);
        modes.addView(chip, p);
        chips[mode] = chip;
        Ui.able(chip, false);
    }

    /** Stands out, since nothing works without it. */
    private LinearLayout activate() {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(60));
        row.setPadding(ui.dp(18), ui.dp(8), ui.dp(12), ui.dp(8));
        ui.pressable(row, new Runnable() { @Override public void run() { navigator.openAccess(); } });
        row.setBackground(Ui.whenFocused(ui.shape(Look.WARM, 3, Look.FOCUS), ui.shape(Look.WARM)));
        row.addView(new IconView(getContext(), IconView.WARN, ColorStateList.valueOf(Look.ON_FOCUS)), ui.size(26, 26));
        LinearLayout words = ui.column();
        words.setPadding(ui.dp(14), 0, 0, 0);
        ui.text(words, string(R.string.access_turn_on), 17, Look.MEDIUM, Look.ON_FOCUS);
        ui.text(words, string(R.string.access_needed), 13, Look.REGULAR, Look.ON_FOCUS);
        row.addView(words, Ui.wrap());
        return row;
    }
}
