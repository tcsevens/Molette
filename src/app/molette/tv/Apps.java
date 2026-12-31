// SPDX-License-Identifier: MIT
package app.molette.tv;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The other apps on the box, one of which a button can open. An app is known by its package name. */
public final class Apps {
    private Apps() {}

    /** The package names of those that can be opened, in the order of their names. */
    public static List<String> all(Context c) {
        PackageManager packages = c.getPackageManager();
        final Map<String, String> names = new HashMap<>();
        for (String kind : new String[] {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo each : packages.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(kind), 0)) {
                String app = each.activityInfo.packageName;
                if (!app.equals(c.getPackageName()) && !names.containsKey(app)) names.put(app, name(c, app));
            }
        }
        List<String> all = new ArrayList<>(names.keySet());
        final Collator order = Collator.getInstance();
        Collections.sort(all, new Comparator<String>() {
            @Override public int compare(String one, String other) { return order.compare(names.get(one), names.get(other)); }
        });
        return all;
    }

    /** The one chosen, or null without, or if it's gone from the box. */
    public static String chosen(Context c) {
        String app = Prefs.of(c).getString(Prefs.APP, null);
        return app == null || opener(c, app) == null ? null : app;
    }

    public static String name(Context c, String app) {
        try {
            return c.getPackageManager().getApplicationInfo(app, 0).loadLabel(c.getPackageManager()).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return app;
        }
    }

    static void open(Context c, String app) {
        try {
            c.startActivity(opener(c, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Journal.add("Can't open the app: " + e);
        }
    }

    /** Null if it can't be opened. */
    private static Intent opener(Context c, String app) {
        Intent onTv = c.getPackageManager().getLeanbackLaunchIntentForPackage(app);
        return onTv != null ? onTv : c.getPackageManager().getLaunchIntentForPackage(app);
    }
}
