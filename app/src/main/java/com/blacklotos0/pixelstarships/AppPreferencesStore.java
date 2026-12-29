package com.blacklotos0.pixelstarships;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

/** Central SharedPreferences access. Existing file names, keys and serialized values are intentionally unchanged. */
final class AppPreferencesStore {
    private final Context context;

    AppPreferencesStore(Context context) { this.context = context.getApplicationContext(); }

    String getString(String file, String key, String fallback) {
        return preferences(file).getString(key, fallback);
    }

    void putString(String file, String key, String value) {
        preferences(file).edit().putString(key, value).apply();
    }

    long getLong(String file, String key, long fallback) {
        return preferences(file).getLong(key, fallback);
    }

    void putLong(String file, String key, long value) {
        preferences(file).edit().putLong(key, value).apply();
    }

    String profileKey(String profile, String key) {
        return "profile:" + profile.trim().toLowerCase(Locale.ROOT) + ":" + key;
    }

    private SharedPreferences preferences(String file) {
        return context.getSharedPreferences(file, Context.MODE_PRIVATE);
    }
}
