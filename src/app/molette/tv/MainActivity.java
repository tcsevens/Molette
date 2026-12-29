// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.List;

/** The settings: the live volume on the left, and one short list at a time on the right. */
public final class MainActivity extends Activity {
    private static final int MOST = 10; // steps per press
    private static final int HOME = 0, SPEAKER = 1, ADDRESS = 2, POSITION = 3, STYLE = 4, LOG = 5, ACCESS = 6, DISPLAY = 7,
            BUTTONS = 8, ABOUT = 9, LICENCE = 10, PRIVACY = 11, SEARCH = 12, RING = 13, LIMIT = 14, KEY = 15; // and one for each of KEYS after that
    private static final int LANGUAGE = 5; // its row in Display
    private static final String HOMEPAGE = "github.com/tcsevens/Molette", SUPPORT = "ko-fi.com/tcsevens";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ColorStateList title = colors(Look.ON_FOCUS, Look.TEXT), soft = colors(Look.ON_FOCUS_SOFT, Look.SOFT);
    private float d;
    private int page, search; // search counts, so that only the latest one is shown
    private final int[] rows = new int[KEY + 4]; // the row last used on each page
    private Hero hero;
    private TextView room, state, note, active, chipsNote;
    private LinearLayout list, dial, activate, keys, modes, helpers;
    private LimitView scales;
    private TextView limitValue, limitDone;
    private View limitApply, limitRemove;
    private int limit, limitWas;
    private final View[] chips = new View[2];
    private FrameLayout side; // beside the list: any page's picture
    private View picture;
    private FrameLayout stage; // in place of the dial while choosing a style
    private VolumeView sample;
    private TextView caption; // under the small TV
    private boolean aside; // the small TV shows the round on its own
    private boolean switching; // to another language
    private boolean tryMute; // the small TV shows what happens on mute
    private LogServer server;
    private boolean serviceOn;
    private String shownName;

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            update();
            handler.postDelayed(this, 200);
        }
    };

    @Override protected void attachBaseContext(Context base) { super.attachBaseContext(Lang.wrap(base)); }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (switching) out.putBoolean("switching", true);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Journal.open(new java.io.File(getFilesDir(), "journal.txt"));
        Speaker.finder = new Mdns(this);
        d = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setBackground(new Glow());
        root.setPadding(dp(48), dp(27), dp(48), dp(27));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        LinearLayout ok = new LinearLayout(this);
        ok.setGravity(Gravity.CENTER);
        ok.addView(new IconView(this, IconView.CHECK, ColorStateList.valueOf(Look.GOOD)), new LinearLayout.LayoutParams(dp(18), dp(18)));
        active = text(ok, getString(R.string.access_on), 14, Look.REGULAR, Look.GOOD);
        active.setPadding(dp(7), 0, 0, 0);
        left.addView(ok, wrap());
        activate = activate();
        left.addView(activate, new LinearLayout.LayoutParams(dp(328), -2));
        hero = new Hero(this);
        LinearLayout.LayoutParams round = new LinearLayout.LayoutParams(dp(208), dp(190));
        round.topMargin = dp(10);
        left.addView(hero, round);
        room = text(left, "", 20, Look.MEDIUM, Look.TEXT);
        room.setGravity(Gravity.CENTER);
        ((LinearLayout.LayoutParams) room.getLayoutParams()).topMargin = dp(8);
        state = text(left, "", 14, Look.REGULAR, Look.SOFT);
        state.setGravity(Gravity.CENTER);
        keys = new LinearLayout(this);
        keys.setBaselineAligned(false);
        key(keys, "−", getString(R.string.lower), new Runnable() { @Override public void run() { VolumeService.running.step(-1); } });
        holdable(keys.getChildAt(keys.getChildCount() - 1), -1);
        key(keys, getString(R.string.mute), getString(R.string.mute_spoken), new Runnable() { @Override public void run() { VolumeService.running.toggleMute(); } });
        key(keys, "+", getString(R.string.raise), new Runnable() { @Override public void run() { VolumeService.running.step(1); } });
        holdable(keys.getChildAt(keys.getChildCount() - 1), 1);
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(dp(328), -2);
        under.topMargin = dp(14);
        left.addView(keys, under);
        modes = new LinearLayout(this);
        chip(modes, Speaker.NIGHT, IconView.MOON, R.string.night);
        chip(modes, Speaker.VOICE, IconView.VOICE, R.string.voice);
        under = new LinearLayout.LayoutParams(dp(328), -2);
        under.topMargin = dp(8);
        left.addView(modes, under);
        chipsNote = text(left, "", 13, Look.REGULAR, Look.SOFT);
        ((LinearLayout.LayoutParams) chipsNote.getLayoutParams()).topMargin = dp(6);
        helpers = new LinearLayout(this);
        key(helpers, getString(R.string.see_list), getString(R.string.by_hand), new Runnable() { @Override public void run() { go(SEARCH); } });
        key(helpers, getString(R.string.enter_ip), getString(R.string.enter_ip), new Runnable() { @Override public void run() { go(ADDRESS); } });
        under = new LinearLayout.LayoutParams(dp(328), -2);
        under.topMargin = dp(18);
        left.addView(helpers, under);
        dial = left;
        stage = new FrameLayout(this);
        stage.setBackground(sky());
        stage.setVisibility(View.GONE);
        side = new FrameLayout(this);
        side.addView(left, new FrameLayout.LayoutParams(-1, -1));
        side.addView(stage, new FrameLayout.LayoutParams(-1, -1));
        root.addView(side, new LinearLayout.LayoutParams(0, -1, 4));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, -1, 5);
        right.leftMargin = dp(48);
        root.addView(scroll, right);
        setContentView(root);
        serviceOn = VolumeService.running != null;
        rows[DISPLAY] = saved != null && saved.getBoolean("switching") ? LANGUAGE : 0;
        if (rows[DISPLAY] > 0) display(); else if (VolumeService.enabled(this)) home(); else access();
        // The window gives focus to its first button when it opens.
        list.post(new Runnable() { @Override public void run() { if (page == HOME) focus(0); else if (page == DISPLAY) focus(rows[DISPLAY]); else if (page == ACCESS) focus(list.getChildCount() - 3); } });
    }

    private void update() {
        VolumeService s = VolumeService.running;
        Speaker speaker = s == null ? null : s.speaker();
        boolean on = s != null, connected = speaker != null;
        boolean showsMute = VolumeService.showsMute(this);
        if (sample != null) {
            sample.set(connected && s.volume >= 0 ? s.volume : 32, tryMute ? showsMute : connected && s.muted && showsMute);
            sample.setVisibility(tryMute && !showsMute ? View.INVISIBLE : View.VISIBLE);
        }
        if (sample != null && sample.ring() != null && connected) sample.ring().set(s.modes);
        if (caption != null) caption.setText(getString(page == RING ? aside ? R.string.ring_alone_why : VolumeService.holdsOk(this) ? R.string.ring_bar_why : R.string.preview : !tryMute ? R.string.preview : showsMute ? R.string.preview_mute : R.string.preview_no_mute));
        hero.set(connected ? s.volume : -1, connected && s.muted);
        boolean seeking = on && !connected, late = seeking && s.late(), fixed = !host().isEmpty();
        hero.seek(seeking, late);
        room.setText(connected ? speaker.name : getString(!seeking ? R.string.app_name : fixed ? late ? R.string.no_answer : R.string.connecting : late ? R.string.not_found : R.string.searching));
        keys.setVisibility(seeking ? View.GONE : View.VISIBLE);
        modes.setVisibility(seeking ? View.GONE : View.VISIBLE);
        helpers.setVisibility(late ? View.VISIBLE : View.GONE);
        ((View) active.getParent()).setVisibility(on ? View.VISIBLE : View.GONE);
        activate.setVisibility(on ? View.GONE : View.VISIBLE);
        state.setVisibility(seeking ? View.VISIBLE : View.GONE);
        if (seeking) state.setText(getString(late ? R.string.late : fixed ? R.string.moment : R.string.patience));
        if (page == LIMIT) updateLimit();
        if (page == SPEAKER && limitWas != limitRow()) {
            View had = getWindow().getDecorView().findFocus();
            int at = list.indexOfChild(list.getFocusedChild()) - 1;
            speaker();
            if (at >= 0) focus(at); else if (had != null) had.requestFocus();
        }
        for (int i = 0; i < 2; i++) {
            boolean has = connected && s.modes[i] >= 0;
            if (connected != chips[i].isEnabled()) able(chips[i], connected);
            chips[i].setAlpha(has ? 1 : 0.4f);
            chips[i].setActivated(connected && s.modes[i] == 1);
        }
        boolean refused = connected && s.refused();
        chipsNote.setVisibility(refused ? View.VISIBLE : View.INVISIBLE);
        chipsNote.setTextColor(Look.WARM);
        chipsNote.setText(getString(R.string.refused_why));
        String name = connected ? speaker.name : null;
        boolean changed = on != serviceOn || !TextUtils.equals(name, shownName);
        serviceOn = on;
        shownName = name;
        if (page == ACCESS && on) home(); // just turned on: carry on
        else if (changed && page == HOME) home();
    }

    // Pages

    /** Opens a page, with the row last used on it. */
    private void go(int to) {
        switch (to) {
            case SPEAKER: speaker(); break;
            case SEARCH: speakers(); break;
            case ADDRESS: address(); break;
            case POSITION: position(); break;
            case STYLE: styles(); break;
            case LOG: log(); break;
            case ACCESS: access(); break;
            case DISPLAY: display(); break;
            case RING: ring(); break;
            case LIMIT: limit(); break;
            case BUTTONS: buttons(); break;
            case ABOUT: aboutPage(); break;
            case LICENCE: read(LICENCE, R.string.licence, getString(R.string.licence_text)); break;
            case PRIVACY: read(PRIVACY, R.string.privacy, getString(R.string.privacy_text)); break;
            case HOME: home(); break;
            default: button(to);
        }
    }

    private static int above(int page) {
        if (page >= KEY) return BUTTONS;
        switch (page) {
            case ADDRESS: case SEARCH: case LIMIT: return SPEAKER;
            case STYLE: case POSITION: case RING: return DISPLAY;
            case LOG: case LICENCE: case PRIVACY: return ABOUT;
            default: return HOME;
        }
    }

    private void home() {
        View had = getCurrentFocus();
        boolean stay = had != null && had.getParent() != list && had.isShown() && page == HOME;
        open(HOME, getString(R.string.settings), null);
        VolumeService s = VolumeService.running;
        Speaker speaker = s == null ? null : s.speaker();
        String at = speaker != null && speaker.sonos ? "  ·  " + speaker.address : "";
        String fixed = host();
        section(IconView.SPEAKER, getString(R.string.speaker), fixed.isEmpty() ? getString(R.string.automatic) + (s != null && speaker == null ? "  ·  " + getString(R.string.looking) : at) : picked() ? getString(R.string.by_hand) + "  ·  " + (speaker != null ? speaker.name : fixed.startsWith("http") ? getString(R.string.other_brand) : fixed) : getString(R.string.ip) + "  ·  " + fixed, SPEAKER);
        section(IconView.SCREEN, getString(R.string.display), getResources().getStringArray(R.array.styles)[Bar.style(this)] + "  ·  " + Spot.label(this), DISPLAY);
        section(IconView.REMOTE, getString(R.string.buttons), getString(R.string.buttons_about), BUTTONS);
        section(IconView.HEART, getString(R.string.about), getString(R.string.version, version()), ABOUT);
        if (!stay) focus(rows[HOME]);
    }

    private void section(int icon, String name, String about, int to) {
        LinearLayout row = (LinearLayout) link(name, about, null, to);
        row.setMinimumHeight(dp(84));
        FrameLayout tile = new FrameLayout(this);
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_selected}, shape(0xFFEADCCB));
        back.addState(new int[0], shape(0x1AFFFFFF));
        tile.setBackground(back);
        tile.addView(new IconView(this, icon, title), new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(48), dp(48));
        p.rightMargin = dp(18);
        row.addView(tile, 0, p);
    }

    /** A row that opens another page. */
    private View link(String name, String about, String value, final int to) {
        final int from = page, at = list.getChildCount() - 1;
        return row(name, about, value, new Runnable() {
            @Override public void run() {
                rows[from] = at;
                go(to);
            }
        });
    }

    private void display() {
        open(DISPLAY, getString(R.string.display), null);
        preview();
        link(getString(R.string.style), null, getResources().getStringArray(R.array.styles)[Bar.style(this)], STYLE);
        link(getString(R.string.position), null, Spot.label(this), POSITION);
        toggle(getString(R.string.number), null, "number", R.string.shown, R.string.hidden);
        if (without(0) && without(1)) locked(getString(R.string.ring), null, R.string.exclusive);
        else link(getString(R.string.ring), null, getString(VolumeService.prefs(this).getBoolean("hint", true) ? R.string.shown : R.string.hidden), RING);
        toggle(getString(R.string.mute), getString(R.string.show_mute), "showMute", R.string.yes, R.string.no).setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View row, boolean focused) {
                row.setSelected(focused);
                tryMute = focused && page == DISPLAY;
                update();
            }
        });
        row(getString(R.string.language), null, getResources().getStringArray(R.array.languages)[Lang.which(this)], new Runnable() {
            @Override public void run() {
                String next = Lang.ALL[(Lang.which(MainActivity.this) + 1) % Lang.ALL.length];
                VolumeService.prefs(MainActivity.this).edit().putString("lang", next).apply();
                if (VolumeService.running != null) VolumeService.running.language();
                switching = true;
                recreate();
            }
        });
        focus(rows[DISPLAY]);
    }

    /** The round for the sound modes, in the bar and on its own. */
    private void ring() {
        open(RING, getString(R.string.ring), getString(R.string.ring_why));
        preview();
        final SharedPreferences prefs = VolumeService.prefs(this);
        View inBar = toggle(getString(R.string.ring_bar), null, "hint", R.string.shown, R.string.hidden);
        View holdOk = toggle(getString(R.string.hold_ok), getString(R.string.hold_ok_why), VolumeService.OK_HOLD, R.string.on, R.string.off);
        final int[] spots = {R.string.top, R.string.bottom, R.string.at_bar};
        final TextView[] value = new TextView[2];
        View[] alone = new View[3];
        alone[0] = row(getString(R.string.ring_alone), null, getString(spots[BadgeView.spot(this)]), new Runnable() {
            @Override public void run() {
                int next = (BadgeView.spot(MainActivity.this) + 1) % spots.length;
                prefs.edit().putInt("ringSpot", next).apply();
                value[0].setText(getString(spots[next]));
                preview();
            }
        });
        value[0] = (TextView) alone[0].getTag();
        alone[1] = row(getString(R.string.clear), null, BadgeView.clear(this) + " %", new Runnable() {
            @Override public void run() {
                int next = BadgeView.CLEAR[0];
                for (int c : BadgeView.CLEAR) if (c > BadgeView.clear(MainActivity.this)) { next = c; break; }
                prefs.edit().putInt("ringClear", next).apply();
                value[1].setText(next + " %");
                preview();
            }
        });
        value[1] = (TextView) alone[1].getTag();
        alone[2] = row(getString(R.string.demo), getString(R.string.demo_why), null, new Runnable() {
            @Override public void run() {
                if (VolumeService.running == null) say(getString(R.string.service_first), Look.WARM); else VolumeService.running.demo();
            }
        });
        for (final View v : alone) {
            v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View row, boolean focused) {
                    row.setSelected(focused);
                    if (!focused || page != RING || aside) return;
                    aside = true;
                    preview();
                }
            });
        }
        for (View v : new View[] {inBar, holdOk}) {
            v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View row, boolean focused) {
                    row.setSelected(focused);
                    if (!focused || page != RING || !aside) return;
                    aside = false;
                    preview();
                }
            });
        }
        focus(0);
    }

    private View toggle(String name, String about, final String key, final int yes, final int no) {
        final TextView[] value = new TextView[1];
        View row = row(name, about, getString(VolumeService.prefs(this).getBoolean(key, true) ? yes : no), new Runnable() {
            @Override public void run() {
                boolean now = !VolumeService.prefs(MainActivity.this).getBoolean(key, true);
                VolumeService.prefs(MainActivity.this).edit().putBoolean(key, now).apply();
                value[0].setText(getString(now ? yes : no));
                preview();
            }
        });
        value[0] = (TextView) row.getTag();
        return row;
    }

    /** The bar as it is now, on a small TV. */
    private void preview() {
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER);
        FrameLayout tv = new FrameLayout(this);
        GradientDrawable sky = sky();
        sky.setStroke(dp(5), 0xFF4E3743);
        tv.setBackground(sky);
        tv.setPadding(dp(5), dp(5), dp(5), dp(5));
        int style = Bar.style(this);
        boolean left = Spot.column(this) == 0, edge = style == Bar.EDGE;
        boolean ring = VolumeService.prefs(this).getBoolean("hint", true) && (page == RING || VolumeService.running != null && VolumeService.running.hasModes());
        sample = new VolumeView(this, style, Bar.number(this), left, !edge, ring);
        if (ring && page == RING && VolumeService.holdsOk(this)) sample.ring().loop();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(edge ? dp(Bar.width(style)) : dp(Bar.width(style, ring) * 0.42f), edge ? -1 : dp(Bar.height(style, ring) * 0.42f),
                edge ? left ? Gravity.LEFT : Gravity.RIGHT : Spot.gravity(this));
        if (edge) p.topMargin = p.bottomMargin = dp(8); else p.leftMargin = p.rightMargin = p.topMargin = p.bottomMargin = dp(9);
        if (page == RING && aside) {
            BadgeView badge = new BadgeView(this);
            badge.ring.set(new int[] {1, 0});
            p = new FrameLayout.LayoutParams(dp(30), dp(30), BadgeView.gravity(this));
            p.leftMargin = p.rightMargin = p.topMargin = p.bottomMargin = dp(9);
            tv.addView(badge, p);
            sample = null;
        } else tv.addView(sample, p);
        all.addView(tv, new LinearLayout.LayoutParams(dp(340), dp(196)));
        View foot = new View(this);
        foot.setBackground(shape(0xFF4E3743));
        LinearLayout.LayoutParams under = new LinearLayout.LayoutParams(dp(90), dp(6));
        under.topMargin = dp(12);
        all.addView(foot, under);
        caption = text(all, "", 14, Look.REGULAR, Look.SOFT);
        caption.setGravity(Gravity.CENTER);
        ((LinearLayout.LayoutParams) caption.getLayoutParams()).topMargin = dp(18);
        beside(all);
        update();
    }

    private GradientDrawable sky() {
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0xFF2B4A6F, 0xFFC58D77, 0xFF22384F});
        sky.setCornerRadius(dp(14));
        return sky;
    }

    private void setStep(TextView shown, int to) {
        to = Math.max(1, Math.min(MOST, to));
        VolumeService.prefs(this).edit().putInt("step", to).apply();
        shown.setText("‹  +" + to + "  ›");
    }

    private void buttons() {
        open(BUTTONS, getString(R.string.buttons), getString(R.string.buttons_why));
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER);
        holder.addView(new RemoteView(this), new LinearLayout.LayoutParams(dp(RemoteView.WIDTH), dp(RemoteView.HEIGHT)));
        beside(holder);
        final TextView[] value = new TextView[1];
        View perPress = row(getString(R.string.step), getString(R.string.limit_keys), "", new Runnable() {
            @Override public void run() { setStep(value[0], step() >= MOST ? 1 : step() + 1); }
        });
        value[0] = (TextView) perPress.getTag();
        setStep(value[0], step());
        perPress.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, KeyEvent e) {
                if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                if (e.getAction() == KeyEvent.ACTION_DOWN) setStep(value[0], step() + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1));
                return true;
            }
        });
        VolumeService s = VolumeService.running;
        for (int i = 0; i < 4; i++) {
            if (i > 1 && without(i - 2)) {
                locked(getString(ROLES[i]), null, R.string.exclusive);
                continue;
            }
            boolean has = VolumeService.prefs(this).contains(VolumeService.KEYS[i]);
            link(getString(ROLES[i]), null, has ? VolumeService.keyName(this, VolumeService.KEYS[i]) : getString(R.string.pick), KEY + i);
        }
        focus(rows[BUTTONS]);
        if (list.getFocusedChild() == null) focus(0);
    }

    private void aboutPage() {
        open(ABOUT, getString(R.string.about), null);
        LinearLayout all = new LinearLayout(this);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.icon);
        all.addView(icon, new LinearLayout.LayoutParams(dp(132), dp(132)));
        ((LinearLayout.LayoutParams) text(all, getString(R.string.app_name), 28, Look.MEDIUM, Look.TEXT).getLayoutParams()).topMargin = dp(20);
        text(all, getString(R.string.version, version()), 16, Look.REGULAR, Look.SOFT);
        TextView what = text(all, getString(R.string.tagline), 15, Look.REGULAR, Look.SOFT);
        what.setGravity(Gravity.CENTER);
        what.setMaxWidth(dp(280));
        ((LinearLayout.LayoutParams) what.getLayoutParams()).topMargin = dp(14);
        beside(all);

        LinearLayout card = new LinearLayout(this);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(Look.CARD));
        ImageView code = new ImageView(this);
        code.setBackgroundColor(0xFFFFFFFF);
        code.setImageBitmap(picture("https://" + HOMEPAGE, 132));
        code.setContentDescription(HOMEPAGE);
        card.addView(code, new LinearLayout.LayoutParams(dp(132), dp(132)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(18), 0, 0, 0);
        text(words, getString(R.string.help, getString(R.string.app_name)), 18, Look.MEDIUM, Look.TEXT);
        TextView how = text(words, getString(R.string.help_how), 14, Look.REGULAR, Look.SOFT);
        ((LinearLayout.LayoutParams) how.getLayoutParams()).topMargin = dp(5);
        ((LinearLayout.LayoutParams) text(words, HOMEPAGE + "\n" + SUPPORT, 14, Look.REGULAR, Look.TEXT).getLayoutParams()).topMargin = dp(7);
        card.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        list.addView(card, below());
        link(getString(R.string.log), getString(R.string.log_about), null, LOG);
        link(getString(R.string.licence), null, "MIT", LICENCE);
        link(getString(R.string.privacy), null, null, PRIVACY);
        focus(Math.max(1, rows[ABOUT]));
    }

    private void read(int which, int name, String words) {
        open(which, getString(name), words);
        row(getString(R.string.back), null, null, new Runnable() { @Override public void run() { onBackPressed(); } });
        focus(0);
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException never) {
            return "?";
        }
    }

    /** The three ways to choose the speaker. */
    private void speaker() {
        open(SPEAKER, getString(R.string.speaker), null);
        final String fixed = host();
        VolumeService s = VolumeService.running;
        String name = now(s) == null ? "" : now(s).name + "  ";
        row(getString(R.string.automatic), getString(R.string.automatic_why), fixed.isEmpty() ? name + "✓" : "", choose("", false));
        link(getString(R.string.by_hand), getString(R.string.by_hand_why), !fixed.isEmpty() && picked() ? name + "✓" : "", SEARCH);
        link(getString(R.string.ip), getString(R.string.ip_what), !fixed.isEmpty() && !picked() ? fixed + "  ✓" : "", ADDRESS);
        int now = s == null ? -1 : s.limit;
        limitWas = limitRow();
        View more = now > 0 && now(s) != null && now(s).withoutUpnp() ? locked(getString(R.string.limit), now == 100 ? getString(R.string.limit_off) : now + " %", R.string.limit_upnp)
                : now < 0 ? locked(getString(R.string.limit), getString(R.string.limit_what), now(s) == null ? R.string.service_wait : now(s).sonos ? R.string.unavailable : R.string.sonos_only)
                : link(getString(R.string.limit), getString(R.string.limit_what), now == 100 ? getString(R.string.limit_off) : now + " %", LIMIT);
        ((LinearLayout.LayoutParams) more.getLayoutParams()).topMargin = dp(18);
        focus(fixed.isEmpty() ? 0 : picked() ? 1 : 2);
    }

    /** What the row of the limit depends on. */
    private static int limitRow() {
        VolumeService s = VolumeService.running;
        return now(s) == null ? -2 : now(s).withoutUpnp() ? 1000 + s.limit : s.limit;
    }

    private static Speaker now(VolumeService s) { return s == null ? null : s.speaker(); }

    /** How loud 100 is, kept by the speaker. Nothing changes before Apply. */
    private void limit() {
        open(LIMIT, getString(R.string.limit), getString(R.string.limit_why));
        scales = new LimitView(this);
        beside(scales);
        VolumeService s = VolumeService.running;
        if (s != null) s.limitRefused = false;
        limit = s == null || s.limit < 0 ? 100 : s.limit < 100 ? s.limit : s.volume <= 15 ? 25 : 50;
        View pick = row(getString(R.string.limit_row), getString(R.string.limit_keys), "", new Runnable() { @Override public void run() { setLimit(limit >= 100 ? 5 : limit + 5); } });
        pick.setOnKeyListener(new View.OnKeyListener() {
            @Override public boolean onKey(View v, int code, KeyEvent e) {
                if (code != KeyEvent.KEYCODE_DPAD_LEFT && code != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                if (e.getAction() == KeyEvent.ACTION_DOWN) setLimit(limit + (code == KeyEvent.KEYCODE_DPAD_LEFT ? -5 : 5));
                return true;
            }
        });
        limitValue = (TextView) pick.getTag();
        limitValue.setTextSize(20);
        limitApply = row(getString(R.string.limit_apply), null, "", new Runnable() {
            @Override public void run() { if (VolumeService.running != null) VolumeService.running.setLimit(limit); }
        });
        limitRemove = row(getString(R.string.limit_remove), null, "", new Runnable() {
            @Override public void run() {
                setLimit(100);
                if (VolumeService.running != null) VolumeService.running.setLimit(100);
            }
        });
        limitDone = text(list, "", 14, Look.REGULAR, Look.SOFT);
        limitDone.setLineSpacing(dp(3), 1);
        limitDone.setMinLines(2);
        limitDone.setPadding(dp(4), dp(12), dp(4), 0);
        updateLimit();
        focus(0);
    }

    private void setLimit(int to) {
        limit = Math.max(5, Math.min(100, to));
        if (VolumeService.running != null) VolumeService.running.limitRefused = false;
        updateLimit();
    }

    private void updateLimit() {
        VolumeService s = VolumeService.running;
        boolean noUpnp = now(s) != null && now(s).withoutUpnp(), can = now(s) != null && !noUpnp && s.limit > 0, done = can && !s.limiting && s.limit == limit;
        int now = can ? s.limit : 100, volume = can ? Math.max(0, s.volume) : 0;
        scales.set(Speaker.same(volume, now, 100), Speaker.same(volume, now, limit), limit);
        limitValue.setText("‹  " + limit + " %  ›");
        ((TextView) limitApply.getTag()).setText(can && s.limiting ? "…" : done ? getString(R.string.limit_ok) : "");
        if (limitApply.isEnabled() != can) able(limitApply, can);
        // Not while it has the focus, which would jump away.
        boolean off = can && (now < 100 || limitRemove.isFocused());
        if (limitRemove.isEnabled() != off) able(limitRemove, off);
        boolean refused = can && s.limitRefused, lower = volume * now > limit * 100;
        limitDone.setText(getString(noUpnp ? R.string.limit_upnp : !can ? R.string.no_answer : refused ? R.string.refused_why : done ? limit == 100 ? R.string.limit_none_now : R.string.limit_kept : lower ? R.string.limit_lower : R.string.limit_all));
        limitDone.setTextColor(!can || refused || lower && !done ? Look.WARM : done ? Look.GOOD : Look.SOFT);
    }

    /** Whether the fixed speaker comes from the list of those found, rather than from an address typed in. */
    private boolean picked() { return VolumeService.prefs(this).getBoolean("picked", false); }

    private void speakers() {
        speakers(null);
        final int mine = search;
        new Thread("search") {
            @Override public void run() {
                final List<Speaker> found = Speaker.list(true);
                handler.post(new Runnable() {
                    @Override public void run() { if (page == SEARCH && mine == search) speakers(found); }
                });
            }
        }.start();
    }

    /** Found is null while still searching. */
    private void speakers(List<Speaker> found) {
        open(SEARCH, getString(R.string.by_hand), found == null ? getString(R.string.looking) : found.isEmpty() ? getString(R.string.none_found)
                : getString(R.string.choose_fixes));
        if (found == null) {
            row(getString(R.string.back), null, null, new Runnable() { @Override public void run() { speaker(); } });
        } else {
            for (Speaker p : found) {
                row(p.name, p.sonos ? p.address + (p.withoutUpnp() ? "  ·  " + getString(R.string.no_upnp) : "") + (p.forTv() ? "  ·  " + getString(R.string.for_tv) : "") : p.model + "  ·  " + getString(R.string.experimental), p.address.equals(host()) ? "✓" : "", choose(p.address, true));
            }
            row(getString(R.string.again), null, null, new Runnable() { @Override public void run() { speakers(); } });
        }
        focus(0);
    }

    private Runnable choose(final String host, final boolean picked) {
        return new Runnable() {
            @Override public void run() {
                VolumeService.prefs(MainActivity.this).edit().putString("host", host).putBoolean("picked", picked).apply();
                if (VolumeService.running != null) VolumeService.running.choose();
                home();
            }
        };
    }

    private void address() {
        open(ADDRESS, getString(R.string.ip), getString(R.string.ip_why));
        final EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        field.setText(host().startsWith("http") ? "" : host());
        field.setHint("192.168.1.50");
        field.setSelection(field.length());
        field.setTextSize(24);
        field.setTypeface(Look.REGULAR);
        field.setTextColor(Look.TEXT);
        field.setHintTextColor(Look.FAINT);
        GradientDrawable box = shape(Look.CARD);
        box.setStroke(dp(2), Look.FOCUS);
        StateListDrawable frame = new StateListDrawable();
        frame.addState(new int[] {android.R.attr.state_focused}, box);
        frame.addState(new int[0], shape(Look.CARD));
        field.setBackground(frame);
        field.setPadding(dp(20), dp(14), dp(20), dp(14));
        list.addView(field, below());
        final Runnable save = new Runnable() { @Override public void run() { check(field.getText().toString().trim()); } };
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int action, KeyEvent e) {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                save.run();
                return false; // the keyboard still closes
            }
        });
        row(getString(R.string.check), null, null, save);
        field.requestFocus();
    }

    /** Saves the address only if a speaker answers there. */
    private void check(final String host) {
        if (!Speaker.isAddress(host)) {
            say(getString(R.string.ip_bad), Look.WARM);
            return;
        }
        say(getString(R.string.checking), Look.SOFT);
        final int mine = ++search;
        new Thread("check") {
            @Override public void run() {
                boolean answers = false;
                try {
                    Speaker there = Speaker.open(host);
                    answers = there.volume() >= 0;
                    there.close();
                } catch (IOException silent) {
                    // Said below.
                }
                final boolean ok = answers;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (page != ADDRESS || mine != search) return;
                        if (ok) choose(host, false).run(); else say(getString(R.string.ip_none), Look.WARM);
                    }
                });
            }
        }.start();
    }

    private void position() {
        open(POSITION, getString(R.string.position), getString(R.string.position_why));
        final TextView[] label = new TextView[1];
        ScreenView screen = new ScreenView(this, new Runnable() {
            @Override public void run() {
                label[0].setText(Spot.label(MainActivity.this));
                if (VolumeService.running != null) VolumeService.running.moved();
            }
        }, new Runnable() { @Override public void run() { display(); } });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(368), dp(207));
        p.topMargin = dp(8);
        list.addView(screen, p);
        label[0] = text(list, Spot.label(this), 18, Look.MEDIUM, Look.TEXT);
        ((LinearLayout.LayoutParams) label[0].getLayoutParams()).topMargin = dp(14);
        screen.requestFocus();
        if (VolumeService.running != null) VolumeService.running.moved();
    }

    private void styles() {
        open(STYLE, getString(R.string.style), null);
        int now = Bar.style(this);
        String[] names = getResources().getStringArray(R.array.styles);
        LinearLayout line = null;
        View chosen = null;
        for (int i = 0; i < names.length; i++) {
            if (i % 3 == 0) {
                line = new LinearLayout(this);
                LinearLayout.LayoutParams p = below();
                if (i == 0) p.topMargin = 0;
                list.addView(line, p);
            }
            final int style = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER);
            card.setPadding(dp(8), dp(10), dp(8), dp(8));
            pressable(card, new Runnable() {
                @Override public void run() {
                    VolumeService.prefs(MainActivity.this).edit().putInt("style", style).apply();
                    display();
                }
            });
            // A dark tile of its own, since a card in focus is white.
            FrameLayout tile = new FrameLayout(this);
            GradientDrawable dark = shape(0xFF4A5670);
            dark.setCornerRadius(dp(8));
            tile.setBackground(dark);
            tile.setPadding(dp(6), dp(5), dp(6), dp(5));
            VolumeView small = new VolumeView(this, i, Bar.number(this), false, true, false);
            small.set(48, false);
            tile.addView(small, new FrameLayout.LayoutParams(-1, -1));
            card.addView(tile, new LinearLayout.LayoutParams(-1, dp(76)));
            TextView name = text(card, names[i] + (i == now ? "  ✓" : ""), 13, Look.MEDIUM, 0);
            name.setSingleLine(true);
            ((LinearLayout.LayoutParams) name.getLayoutParams()).topMargin = dp(5);
            name.setTextColor(title);
            card.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override public void onFocusChange(View v, boolean focused) {
                    v.setSelected(focused);
                    if (focused) stage(style);
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            if (i % 3 != 0) p.leftMargin = dp(8);
            line.addView(card, p);
            if (i == now) chosen = card;
        }
        stage(now);
        chosen.requestFocus();
    }

    /** Shows a style at its real size. */
    private void stage(int style) {
        stage.removeAllViews();
        boolean left = Spot.column(this) == 0;
        sample = new VolumeView(this, style, Bar.number(this), left, false, false);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(dp(Bar.width(style)), dp(Bar.height(style)), Gravity.CENTER);
        if (style == Bar.EDGE) {
            p.height = -1;
            p.topMargin = p.bottomMargin = dp(14);
            p.gravity = left ? Gravity.LEFT : Gravity.RIGHT;
        }
        stage.addView(sample, p);
        update();
    }

    private void log() {
        open(LOG, getString(R.string.log), getString(R.string.log_why));
        final int mine = search;
        final String all = report() + "\n" + Journal.all();
        final ImageView code = new ImageView(this);
        code.setBackgroundColor(0xFFFFFFFF);
        code.setContentDescription(getString(R.string.log_code));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(196), dp(196));
        p.topMargin = dp(8);
        list.addView(code, p);
        final TextView link = text(list, "", 13, Look.REGULAR, Look.SOFT);
        ((LinearLayout.LayoutParams) link.getLayoutParams()).topMargin = dp(8);
        row(getString(R.string.log_clear), null, null, new Runnable() {
            @Override public void run() {
                Journal.clear();
                aboutPage();
            }
        });
        row(getString(R.string.done), null, null, new Runnable() { @Override public void run() { aboutPage(); } });
        list.getChildAt(list.getChildCount() - 1).requestFocus();
        new Thread("log") {
            @Override public void run() {
                LogServer opened = null;
                try {
                    opened = new LogServer(all, getString(R.string.page_title, getString(R.string.app_name) + " " + version()), getString(R.string.page_note),
                            getString(R.string.page_get), getString(R.string.page_copy), getString(R.string.page_copied), getString(R.string.page_select),
                            getString(R.string.page_mail), getString(R.string.page_mail_start), getString(R.string.page_mail_cut));
                } catch (IOException offline) {
                    // Said below.
                }
                final LogServer ready = opened;
                handler.post(new Runnable() {
                    @Override public void run() {
                        if (page != LOG || mine != search) {
                            if (ready != null) ready.close();
                            return;
                        }
                        if (ready == null) {
                            say(getString(R.string.log_offline), Look.WARM);
                            return;
                        }
                        server = ready;
                        code.setImageBitmap(picture(ready.url, 196));
                        link.setText(ready.url);
                    }
                });
            }
        }.start();
    }

    /** What's needed to understand a report. */
    private String report() {
        VolumeService s = VolumeService.running;
        Speaker speaker = s == null ? null : s.speaker();
        return getString(R.string.app_name) + " " + version() + "\n" + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android " + android.os.Build.VERSION.RELEASE
                + ", " + java.util.Locale.getDefault() + "\nService: " + (s != null ? "running" : VolumeService.enabled(this) ? "on, not running" : "off")
                + "\nSpeaker: " + (speaker == null ? "none" : speaker.model + ", " + speaker.address + (speaker.withoutUpnp() ? ", local API" : ", UPnP") + ", modes " + s.modes[0] + "/" + s.modes[1]) + ", " + (host().isEmpty() ? "automatic" : "fixed address")
                + "\nStyle " + Bar.style(this) + ", place " + Spot.column(this) + "/" + Spot.row(this) + ", number " + Bar.number(this) + ", mute " + VolumeService.showsMute(this) + ", step " + step()
                + "\nButtons: " + keys() + "\n";
    }

    private String keys() {
        StringBuilder b = new StringBuilder();
        for (String key : VolumeService.KEYS) b.append(key).append(' ').append(VolumeService.prefs(this).getInt(key, 0)).append("  ");
        return b.toString().trim();
    }

    private Bitmap picture(String text, int width) {
        boolean[][] dark = QrCode.encode(text);
        int edge = 4, size = dark.length + 2 * edge, each = Math.max(1, dp(width) / size);
        Bitmap b = Bitmap.createBitmap(size * each, size * each, Bitmap.Config.ARGB_8888);
        b.eraseColor(0xFFFFFFFF);
        for (int y = 0; y < dark.length * each; y++) {
            for (int x = 0; x < dark.length * each; x++) {
                if (dark[y / each][x / each]) b.setPixel(edge * each + x, edge * each + y, 0xFF000000);
            }
        }
        return b;
    }

    private void stopServing() {
        if (server != null) server.close();
        server = null;
    }

    /** Explains how to turn the service on, then opens the TV's own page for it. */
    private void access() {
        open(ACCESS, getString(R.string.access), getString(VolumeService.enabled(this) ? R.string.access_stuck : R.string.access_why, getString(R.string.app_name)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(368), dp(207));
        p.topMargin = dp(6);
        list.addView(new GuideView(this), p);
        row(getString(R.string.access_go), getString(R.string.access_path), null, new Runnable() {
            @Override public void run() {
                try {
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                } catch (ActivityNotFoundException e) {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                }
            }
        });
        row(getString(R.string.later), null, null, new Runnable() { @Override public void run() { home(); } });
        focus(list.getChildCount() - 3);
    }

    private static final int[] ROLES = {R.string.role_mute, R.string.role_power, R.string.night, R.string.voice},
            WHY = {R.string.mute_why, R.string.power_why, R.string.mode_why, R.string.mode_why},
            DOES = {R.string.mute_has, R.string.power_has, R.string.night_has, R.string.voice_has};

    /** Chooses the button for one of KEYS. */
    private void button(final int which) {
        final int role = which - KEY;
        final String key = VolumeService.KEYS[role];
        final boolean has = VolumeService.prefs(this).contains(key);
        open(which, getString(ROLES[role]), has ? getString(DOES[role], VolumeService.keyName(this, key)) : getString(WHY[role]));
        if (role == 1) note.append("\n\n" + getString(R.string.power_real));
        row(getString(has ? R.string.choose_other : R.string.choose), null, null, new Runnable() { @Override public void run() { learn(which, key); } });
        if (has) {
            row(getString(R.string.remove), getString(R.string.remove_why), null, new Runnable() {
                @Override public void run() {
                    VolumeService.prefs(MainActivity.this).edit().remove(key).apply();
                    buttons();
                }
            });
        }
        if (role == 1) {
            row(getString(R.string.power_test), getString(R.string.power_test_why), null, new Runnable() {
                @Override public void run() {
                    if (VolumeService.running == null) say(getString(R.string.service_first), Look.WARM);
                    else if (!VolumeService.running.sleep()) say(getString(R.string.power_no), Look.WARM);
                }
            });
        }
        focus(0);
    }

    private final Runnable tooLate = new Runnable() {
        @Override public void run() {
            stopLearning();
            if (page >= KEY) say(getString(page == KEY + 1 ? R.string.power_none : R.string.learn_none), Look.WARM);
        }
    };

    private void learn(final int which, String key) {
        final VolumeService s = VolumeService.running;
        if (s == null) {
            say(getString(R.string.service_first), Look.WARM);
            return;
        }
        say(getString(R.string.learn_now), Look.TEXT);
        handler.removeCallbacks(tooLate);
        handler.postDelayed(tooLate, 10000);
        s.learnFor = key;
        s.learner = new VolumeService.Learner() {
            @Override public void learned(boolean done) {
                if (!done) {
                    say(getString(R.string.learn_needed), Look.WARM);
                    return;
                }
                handler.removeCallbacks(tooLate);
                button(which);
            }
        };
    }

    private void stopLearning() {
        handler.removeCallbacks(tooLate);
        if (VolumeService.running != null) VolumeService.running.learner = null;
    }

    @Override public void onBackPressed() {
        if (page == HOME) super.onBackPressed(); else go(above(page));
    }

    @Override protected void onResume() {
        super.onResume();
        View focused = getCurrentFocus();
        onVolume = focused != null && "volume".equals(focused.getTag());
        handler.post(refresh);
    }

    @Override protected void onPause() {
        if (page == LOG) aboutPage();
        handler.removeCallbacks(refresh);
        stopLearning();
        onVolume = false;
        super.onPause();
    }

    // Pieces

    private String host() { return VolumeService.prefs(this).getString("host", ""); }

    private int step() { return VolumeService.prefs(this).getInt("step", 2); }

    private int dp(float v) { return Math.round(v * d); }

    private static LinearLayout.LayoutParams wrap() { return new LinearLayout.LayoutParams(-2, -2); }

    private LinearLayout.LayoutParams below() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        return p;
    }

    /** The first child of every page is its heading. */
    private void open(int to, String name, String about) {
        page = to;
        dial.setVisibility(to == STYLE ? View.GONE : View.VISIBLE);
        if (picture != null) side.removeView(picture);
        picture = null;
        stage.setVisibility(to == STYLE ? View.VISIBLE : View.GONE);
        sample = null;
        caption = null;
        tryMute = aside = false;
        stopServing();
        search++;
        list.removeAllViews();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(dp(4), 0, dp(4), dp(8));
        if (to != HOME) {
            int up = above(to);
            text(head, "‹  " + getString(up == HOME ? R.string.home : up == SPEAKER ? R.string.speaker : up == DISPLAY ? R.string.display : up == BUTTONS ? R.string.buttons : R.string.about), 14, Look.REGULAR, Look.SOFT);
        }
        text(head, name, 28, Look.MEDIUM, Look.TEXT);
        note = text(head, "", 14, Look.REGULAR, Look.SOFT);
        note.setLineSpacing(dp(3), 1);
        ((LinearLayout.LayoutParams) note.getLayoutParams()).topMargin = dp(6);
        if (about == null) note.setVisibility(View.GONE); else note.setText(about);
        list.addView(head);
    }

    /** Puts a picture where the dial is, until the next page. */
    private void beside(View v) {
        if (picture != null) side.removeView(picture);
        picture = v;
        dial.setVisibility(View.GONE);
        side.addView(v, new FrameLayout.LayoutParams(-1, -1));
    }

    private void say(String what, int color) {
        note.setVisibility(View.VISIBLE);
        note.setText(what);
        note.setTextColor(color);
    }

    /** Grays out what this speaker can't do. */
    /** Whether the speaker is known not to have this sound mode. */
    static boolean without(int mode) {
        VolumeService s = VolumeService.running;
        return now(s) != null && s.modes[mode] < 0;
    }

    /** A gray row for what this speaker can't do: it leads nowhere, and pressing it only says why. */
    private View locked(String name, String about, final int why) {
        View row = row(name, about, null, new Runnable() {
            @Override public void run() {
                notice(why);
                if (why == R.string.limit_upnp && VolumeService.running != null) VolumeService.running.reconnect(); // it may be on again
            }
        });
        row.setAlpha(0.4f);
        return row;
    }

    private void notice(int what) { Toast.makeText(this, getString(what), Toast.LENGTH_SHORT).show(); }

    private static void able(View v, boolean yes) {
        v.setEnabled(yes);
        v.setFocusable(yes);
        v.setAlpha(yes ? 1 : 0.4f);
    }

    private void focus(int row) {
        View v = list.getChildAt(row + 1);
        if (v != null) v.requestFocus();
    }

    /** Returns the row, whose tag is the view with its value. */
    private View row(String name, String about, String value, final Runnable action) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(20), dp(7), dp(20), dp(7));
        pressable(row, action);
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        text(words, name, 18, Look.MEDIUM, 0).setTextColor(title);
        if (about != null) text(words, about, 13, Look.REGULAR, 0).setTextColor(soft);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        TextView v = text(row, value == null ? "" : value, 16, Look.REGULAR, 0);
        v.setPadding(dp(16), 0, 0, 0);
        v.setTextColor(soft);
        row.setTag(v);
        list.addView(row, below());
        return row;
    }

    private void key(LinearLayout to, String sign, String spoken, final Runnable action) {
        TextView v = text(to, sign, sign.length() > 1 ? 15 : 24, Look.MEDIUM, 0);
        v.setTextColor(title);
        v.setGravity(Gravity.CENTER);
        v.setContentDescription(spoken);
        pressable(v, new Runnable() {
            @Override public void run() { if (VolumeService.running != null) action.run(); }
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(48), 1);
        if (to.getChildCount() > 1) p.leftMargin = dp(8);
        v.setLayoutParams(p);
    }

    /** A sound mode, on or off. Gray for a speaker without it. */
    private void chip(LinearLayout to, final int mode, int icon, int name) {
        ColorStateList ink = new ColorStateList(new int[][] {{android.R.attr.state_selected}, {android.R.attr.state_activated}, {}}, new int[] {Look.ON_FOCUS, Look.ON_TEXT, Look.TEXT});
        LinearLayout chip = new LinearLayout(this);
        chip.setGravity(Gravity.CENTER_VERTICAL);
        chip.setPadding(dp(10), 0, dp(4), 0);
        pressable(chip, new Runnable() {
            @Override public void run() {
                if (without(mode)) notice(R.string.exclusive);
                else if (VolumeService.running != null) VolumeService.running.toggleMode(mode, false);
            }
        });
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_focused, android.R.attr.state_activated}, shape(Look.ON_TEXT));
        back.addState(new int[] {android.R.attr.state_focused}, shape(Look.FOCUS));
        back.addState(new int[] {android.R.attr.state_activated}, shape(Look.ON));
        back.addState(new int[0], shape(Look.CARD));
        chip.setBackground(back);
        chip.addView(new IconView(this, icon, ink), new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView words = text(chip, getString(name), 13, Look.MEDIUM, 0);
        words.setTextColor(ink);
        words.setPadding(dp(8), 0, 0, 0);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(52), 1);
        if (to.getChildCount() > 0) p.leftMargin = dp(8);
        to.addView(chip, p);
        chips[mode] = chip;
        able(chip, false);
    }

    /** Stands out, since nothing works without it. */
    private LinearLayout activate() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(60));
        row.setPadding(dp(18), dp(8), dp(12), dp(8));
        pressable(row, new Runnable() { @Override public void run() { access(); } });
        GradientDrawable ring = shape(Look.WARM);
        ring.setStroke(dp(3), Look.FOCUS);
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_focused}, ring);
        back.addState(new int[0], shape(Look.WARM));
        row.setBackground(back);
        row.addView(new IconView(this, IconView.WARN, ColorStateList.valueOf(Look.ON_FOCUS)), new LinearLayout.LayoutParams(dp(26), dp(26)));
        LinearLayout words = new LinearLayout(this);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(dp(14), 0, 0, 0);
        text(words, getString(R.string.access_turn_on), 17, Look.MEDIUM, Look.ON_FOCUS);
        text(words, getString(R.string.access_needed), 13, Look.REGULAR, Look.ON_FOCUS);
        row.addView(words, wrap());
        return row;
    }

    static boolean onVolume; // the app's own + or − has the focus, so holding OK belongs to it

    /** Holding OK on + or − keeps going, faster and faster, like the remote's own buttons. */
    private void holdable(View v, final int direction) {
        v.setTag("volume");
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View on, boolean focused) {
                on.setSelected(focused);
                onVolume = focused;
            }
        });
        v.setOnKeyListener(new View.OnKeyListener() {
            private boolean going;
            private long last;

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
                if (VolumeService.running == null) return false;
                if (!going || e.getEventTime() - last >= 150) {
                    last = e.getEventTime();
                    VolumeService.running.stepHeld(direction, e.getEventTime() - e.getDownTime());
                }
                going = true;
                return true;
            }
        });
    }

    private void pressable(View v, final Runnable action) {
        StateListDrawable back = new StateListDrawable();
        back.addState(new int[] {android.R.attr.state_focused}, shape(Look.FOCUS));
        back.addState(new int[0], shape(Look.CARD));
        v.setBackground(back);
        v.setFocusable(true);
        // Unlike focus, being selected reaches every text inside.
        v.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View on, boolean focused) { on.setSelected(focused); }
        });
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View clicked) { action.run(); }
        });
    }

    private GradientDrawable shape(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(14));
        return g;
    }

    private static ColorStateList colors(int focused, int usual) {
        return new ColorStateList(new int[][] {{android.R.attr.state_selected}, {}}, new int[] {focused, usual});
    }

    private TextView text(LinearLayout to, String s, int size, Typeface face, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTypeface(face);
        t.setTextColor(color);
        to.addView(t, wrap());
        return t;
    }
}
