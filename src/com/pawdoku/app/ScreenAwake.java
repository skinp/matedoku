package com.pawdoku.app;

/**
 * Keep-screen-awake decision, v1.14. Pure Java so the JVM harness
 * can test it directly; MainActivity is only wiring.
 *
 * Captain's report: the screen dimmed after ~15 s untouched while
 * thinking over a board, unlike other games. The fix is
 * WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON on the activity
 * window (and on each open sheet/dialog window, which are separate
 * windows). That flag is window-scoped — it only holds the screen
 * on while that window is visible, needs no WAKE_LOCK (or any)
 * permission, and dies with the window — but MainActivity still
 * clears it explicitly on pause so a paused/backgrounded (or
 * multi-window, partially obscured) activity never holds the
 * screen, and re-applies it on resume and on toggle.
 *
 * Setting defaults ON; the player can turn it off in Settings to
 * get the normal system screen timeout back.
 */
public final class ScreenAwake {
    private ScreenAwake() { }

    /** SharedPreferences key (same "pawdoku" prefs file as always). */
    public static final String PREF_KEY = "keepScreenAwake";

    /** Default for a fresh install / pre-v1.14 upgrade: on. */
    public static final boolean DEFAULT_ENABLED = GameConfig.DEFAULT_KEEP_SCREEN_AWAKE;

    /**
     * Should FLAG_KEEP_SCREEN_ON be set right now? Only while the
     * setting is on AND the activity is resumed (foreground play,
     * sheets included — a dialog does not pause the activity).
     * Paused/backgrounded always clears, whatever the setting.
     */
    public static boolean shouldKeepScreenOn(boolean enabled,
                                             boolean activityResumed) {
        return enabled && activityResumed;
    }
}
