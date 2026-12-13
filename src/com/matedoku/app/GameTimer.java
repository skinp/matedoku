package com.matedoku.app;

/**
 * Par clock + attempt elapsed time. Pure Java so the harness can test
 * the engagement rules directly.
 *
 * Engagement contract: time only advances inside {@link #tick}, which
 * the UI calls only while the board is on screen and being played.
 * {@link #pause} freezes everything (backgrounded app, open dialog,
 * switching boards): no countdown, no overtime accrual, and crucially
 * no expiry event can fire while paused — a timeout strike/restart
 * can only happen on a tick during active play. {@link #resume}
 * re-bases the clock so the paused interval never counts.
 * Elapsed/remaining/overtime survive pause/resume and can be encoded
 * per board so switching away and back preserves them.
 */
public class GameTimer {

    public static final int EVENT_NONE = 0;
    public static final int EVENT_SOFT_EXPIRY = 1;   // par passed, overtime
    public static final int EVENT_HARD_EXPIRY = 2;   // restart the board
    public static final int EVENT_STRIKE_EXPIRY = 3; // lose a heart, refill

    public long parMs;
    public long remainingMs;
    public long elapsedMs;
    public boolean overtime;
    private long lastTickMs;
    private boolean engaged;

    public void reset(long parMs, long now) {
        this.parMs = parMs;
        this.remainingMs = parMs;
        this.elapsedMs = 0;
        this.overtime = false;
        this.lastTickMs = now;
        // A fresh clock starts disengaged; the caller resumes it
        // only if the board is actually being played right now
        // (not behind a dialog, not manually paused, ...).
        this.engaged = false;
    }

    /** Restore a preserved per-board timer state. */
    public void restore(long parMs, long elapsedMs, long remainingMs,
                        boolean overtime, long now) {
        this.parMs = parMs;
        this.elapsedMs = elapsedMs;
        this.remainingMs = remainingMs;
        this.overtime = overtime;
        this.lastTickMs = now;
        this.engaged = false; // caller resumes if actively playing
    }

    /** Zero elapsed only (fresh attempt accounting, clock kept). */
    public void clearElapsed() { elapsedMs = 0; }

    /** Freeze: nothing advances and no expiry fires until resume. */
    public void pause(long now) {
        engaged = false;
        lastTickMs = now;
    }

    /** Resume active play; the paused interval is never counted. */
    public void resume(long now) {
        engaged = true;
        lastTickMs = now;
    }

    public boolean isEngaged() { return engaged; }

    /**
     * Advance the clock to {@code now}. Call only while actively
     * engaged with this board. Zen mode accrues elapsed time (for
     * stats) but never counts down or expires.
     * timerMode: 0 soft par, 1 hard limit, 2 timeout strike.
     * Returns an EVENT_* code; expiry events fire exactly once per
     * par window (strike mode: caller refills via {@link #refill}).
     */
    public int tick(long now, boolean zen, int timerMode) {
        if (!engaged) { lastTickMs = now; return EVENT_NONE; }
        long dt = Math.max(0, now - lastTickMs);
        lastTickMs = now;
        elapsedMs += dt;
        if (zen || parMs <= 0) return EVENT_NONE;
        remainingMs -= dt;
        if (remainingMs > 0 || overtime) return EVENT_NONE;
        if (timerMode == 0) {
            overtime = true;
            return EVENT_SOFT_EXPIRY;
        }
        // Hard/strike: mark overtime so the event can't re-fire before
        // the caller restarts (hard) or refills (strike).
        overtime = true;
        return timerMode == 1 ? EVENT_HARD_EXPIRY : EVENT_STRIKE_EXPIRY;
    }

    /** Strike mode: fresh par window after a timeout heart. */
    public void refill(long now) {
        remainingMs = parMs;
        overtime = false;
        lastTickMs = now;
    }

    public String encodeState() {
        return elapsedMs + ":" + remainingMs + ":" + (overtime ? 1 : 0);
    }

    /** Parse encodeState output into {elapsed, remaining, overtime01} or null. */
    public static long[] decodeState(String s) {
        if (s == null) return null;
        try {
            String[] f = s.split(":");
            if (f.length != 3) return null;
            return new long[]{Long.parseLong(f[0]), Long.parseLong(f[1]),
                    Long.parseLong(f[2])};
        } catch (Exception e) {
            return null;
        }
    }

    // ---- per-board state map codec -------------------------------------
    // Persisted format (unchanged): "key=elapsed:remaining:overtime"
    // entries joined by ';', insertion order kept, capped at
    // MAX_SAVED_STATES with the eldest evicted first.

    public static final int MAX_SAVED_STATES = GameConfig.MAX_SAVED_TIMER_STATES;

    /** Decode the persisted map; malformed entries are skipped. */
    public static java.util.Map<String, String> decodeStates(String saved) {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        if (saved != null && !saved.isEmpty()) {
            for (String entry : saved.split(";")) {
                int eq = entry.indexOf('=');
                if (eq > 0) map.put(entry.substring(0, eq),
                        entry.substring(eq + 1));
            }
        }
        return map;
    }

    /** Encode, evicting eldest entries beyond the cap. */
    public static String encodeStates(java.util.Map<String, String> map) {
        while (map.size() > MAX_SAVED_STATES)
            map.remove(map.keySet().iterator().next());
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : map.entrySet()) {
            if (sb.length() > 0) sb.append(';');
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.toString();
    }
}
