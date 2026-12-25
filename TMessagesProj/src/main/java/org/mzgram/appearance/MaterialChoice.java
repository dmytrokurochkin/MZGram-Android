package org.mzgram.appearance;

import android.content.SharedPreferences;

import org.telegram.messenger.BuildConfig;
import org.telegram.messenger.MessagesController;

/**
 * When the look window opens by itself: after the first login and after every update,
 * until "Don't show again" is on.
 */
public final class MaterialChoice {

    private static final String PREF_NEVER = "mz_look_never";
    /** The build the window was last closed on. */
    private static final String PREF_BUILD = "mz_look_build";

    private MaterialChoice() {
    }

    private static SharedPreferences prefs() {
        return MessagesController.getGlobalMainSettings();
    }

    private static String build() {
        return BuildConfig.VERSION_NAME + "/" + BuildConfig.VERSION_CODE;
    }

    public static boolean isDue() {
        return !isNever() && !build().equals(prefs().getString(PREF_BUILD, null));
    }

    static void markSeen() {
        prefs().edit().putString(PREF_BUILD, build()).apply();
    }

    static boolean isNever() {
        return prefs().getBoolean(PREF_NEVER, false);
    }

    static void setNever(boolean never) {
        prefs().edit().putBoolean(PREF_NEVER, never).apply();
    }
}
