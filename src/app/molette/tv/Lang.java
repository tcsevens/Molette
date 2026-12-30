// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.Context;
import android.content.res.Configuration;
import java.util.Locale;

/** The language chosen in the settings: the TV's own, French or English. */
public final class Lang {
    public static final String[] ALL = {"", "fr", "en"};

    private Lang() {}

    public static int which(Context c) {
        String now = Prefs.of(c).getString(Prefs.LANGUAGE, "");
        for (int i = 0; i < ALL.length; i++) if (ALL[i].equals(now)) return i;
        return 0;
    }

    static Context wrap(Context c) {
        int which = which(c);
        if (which == 0) return c;
        Configuration chosen = new Configuration(c.getResources().getConfiguration());
        chosen.setLocale(new Locale(ALL[which]));
        return c.createConfigurationContext(chosen);
    }
}
