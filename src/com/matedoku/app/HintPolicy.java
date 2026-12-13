package com.matedoku.app;

/**
 * Hint budget decision, v1.16. Pure Java so the JVM harness can
 * test the accounting rules directly.
 *
 * Hints have their own budget, separate from hearts: hearts are
 * lost only to wrong Mates (and the opt-in timer strike), never
 * to hints, and a hint can never fail or restart the board.
 * Each board attempt gets {@link #BUDGET} hint ladders; one
 * credit buys a whole ladder (nudge -> elimination -> reveal
 * for the same deduction), so escalating a ladder already paid
 * for is always free — even with the budget exhausted. Zen mode
 * has unlimited ladders (they still count as hints, so a Zen
 * solve with hints is not clean).
 *
 * Migration: attempts saved before v1.16 counted hint taps in
 * the same counter. Those hints count toward the budget as-is
 * (possibly already over it — hintsLeft clamps at 0) and hearts
 * already spent on old hints are not refunded.
 */
public final class HintPolicy {
    private HintPolicy() { }

    /** Hint ladders per board attempt (Zen: unlimited). */
    public static final int BUDGET = GameConfig.HINT_BUDGET;

    public static final int NO_TARGET = 0;        // every Mate placed
    public static final int ALREADY_REVEALED = 1; // step 3 showing, free
    public static final int ESCALATE_FREE = 2;    // same ladder, next step
    public static final int FREE_ZEN = 3;         // new ladder, Zen
    public static final int BUDGET_EXHAUSTED = 4; // new ladder, no credit
    public static final int USE_CREDIT = 5;       // new ladder, 1 credit

    /**
     * Bubble swipe (v1.54): swiping left/right on the hint
     * bubble only moves between the paid ladder's stages.
     * Left = next stage, right = previous; clamped at 1..3,
     * never wraps, never charges (one credit bought the ladder).
     * Returns +1 / -1, or 0 when the gesture is not a clear
     * mostly-horizontal swipe past the threshold.
     */
    public static int swipeDirection(float dx, float dy,
                                     float threshold) {
        if (Math.abs(dx) < threshold) return 0;
        if (Math.abs(dx) <= 1.5f * Math.abs(dy)) return 0;
        return dx < 0 ? 1 : -1;
    }

    /** Stage after a swipe delta, clamped to 1..3 (no wrap). */
    public static int clampStep(int step) {
        return Math.max(1, Math.min(3, step));
    }

    /** Credits left; legacy over-budget counts clamp to 0. */
    public static int hintsLeft(int hintsUsed) {
        return Math.max(0, BUDGET - Math.max(0, hintsUsed));
    }

    /**
     * Order matters: no deduction first, then free escalation /
     * already-revealed for the ladder already paid for (even in
     * Zen, where it must not count again, and even with no
     * credits left), then Zen, then the budget.
     */
    public static int decide(boolean hasDeduction,
                             boolean sameDeduction, int currentStep,
                             boolean zen, int hintsUsed) {
        if (!hasDeduction) return NO_TARGET;
        if (sameDeduction && currentStep >= 3) return ALREADY_REVEALED;
        if (sameDeduction && currentStep >= 1) return ESCALATE_FREE;
        if (zen) return FREE_ZEN;
        if (hintsLeft(hintsUsed) <= 0) return BUDGET_EXHAUSTED;
        return USE_CREDIT;
    }
}
