package com.taimo.timeflow7;

import android.content.Context;

final class SnapshotStore {
    private static final String PREFS = "taimo_widget";
    private static final String KEY = "snapshot";

    private SnapshotStore() {
    }

    static void save(Context ctx, String json) {
        Context app = ctx.getApplicationContext();
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, json).apply();
        Widgets.updateAll(app);
    }

    static String loadRaw(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "");
    }
}
