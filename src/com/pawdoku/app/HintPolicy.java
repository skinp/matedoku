package com.pawdoku.app;

/**
 * Hint charging decision, extracted from MainActivity so the
 * heart-accounting rules are unit-testable on the JVM.
 *
 * Order matters and matches the shipped behaviour exactly:
 * no target first, then the free re-tap of an already-glowing hint
 * (even in Zen, where it must not count as another hint), then
 * free Zen hints, then the last-heart confirmation, otherwise a
 * straight one-heart charge.
 */
public final class HintPolicy {
    private HintPolicy() { }

    public static final int NO_TARGET = 0;        // every Mate placed
    public static final int ALREADY_SHOWING = 1;  // free, no double-charge
    public static final int FREE_ZEN = 2;         // free, counts as a hint
    public static final int LAST_HEART_CONFIRM = 3;
    public static final int CHARGE_HEART = 4;

    public static int decide(boolean hasTarget, boolean alreadyShowing,
                             boolean zen, int hearts) {
        if (!hasTarget) return NO_TARGET;
        if (alreadyShowing) return ALREADY_SHOWING;
        if (zen) return FREE_ZEN;
        if (hearts <= 1) return LAST_HEART_CONFIRM;
        return CHARGE_HEART;
    }
}
