package com.matedoku.app;

/**
 * Central technique taxonomy: the one readable table mapping
 * every solving technique to its stable id, display name,
 * grade tier, hint-pipeline order and plain description.
 *
 * Ids are persisted in saved hint state, so never renumber an
 * existing entry; append new techniques with fresh ids.
 * Grade tiers mirror Puzzle.GRADE_* (Easy=1 .. Extreme=6);
 * grade 0 means "not a graded technique" (blocked-unit guard
 * and the honest nudge fallback). Deep contradiction is
 * grader-only: the hint pipeline deliberately does not search
 * it, so such boards fall back to NUDGE rather than faking a
 * chain. One stall grades Master, repeated stalls Extreme.
 *
 * HintLadder.PIPELINE runs detectors in pipelineOrder;
 * Puzzle.grade() runs its own tier loop over a fresh board.
 * The two share this taxonomy and Candidates helpers, but not
 * detector bodies: the grader is frozen with board generation
 * (changing it would re-deal Daily/Campaign boards), while
 * hint detectors work on the player's current marks and may
 * recognise strictly more (e.g. general Hall subsets).
 */
public enum Technique {
    BLOCKED(1, "Blocked unit", 0, 10, true,
            "a unit with no candidate left: a mark is wrong"),
    SINGLE_ROW(2, "Row single", 1, 20, true,
            "one candidate left in a row"),
    SINGLE_COL(3, "Column single", 1, 21, true,
            "one candidate left in a column"),
    SINGLE_REGION(4, "Colour single", 1, 22, true,
            "one candidate left in a colour"),
    POINTING(5, "Pointing", 2, 30, true,
            "a colour confined to one line claims that line"),
    LOCKING(6, "Locking", 2, 31, true,
            "a line confined to one colour claims that colour"),
    SUBSET(7, "Subset", 3, 40, true,
            "k lines/colours claim each other (Hall subset), "
                    + "no lookahead"),
    ARC(8, "Arc consistency", 4, 50, true,
            "a candidate that would strand a row or colour"),
    NUDGE(9, "Nudge", 0, 60, true,
            "honest fallback: no technique claimed"),
    DEEP_CONTRADICTION(10, "Deep contradiction", 5, 70, false,
            "multi-step hypotheticals (Master; repeated = Extreme)");

    public final int id;
    public final String displayName;
    /** Puzzle.GRADE_* tier, or 0 when ungraded. */
    public final int grade;
    /** Hint detector search order, simplest first. */
    public final int pipelineOrder;
    /** True when HintLadder has a detector for this technique. */
    public final boolean hintDetector;
    public final String description;

    Technique(int id, String displayName, int grade,
              int pipelineOrder, boolean hintDetector,
              String description) {
        this.id = id;
        this.displayName = displayName;
        this.grade = grade;
        this.pipelineOrder = pipelineOrder;
        this.hintDetector = hintDetector;
        this.description = description;
    }

    public static Technique byId(int id) {
        for (Technique t : values())
            if (t.id == id) return t;
        return NUDGE;
    }

    /** Hint techniques in declared pipeline order. */
    public static Technique[] hintPipeline() {
        java.util.List<Technique> out = new java.util.ArrayList<>();
        for (Technique t : values())
            if (t.hintDetector) out.add(t);
        out.sort(java.util.Comparator.comparingInt(
                t -> t.pipelineOrder));
        return out.toArray(new Technique[0]);
    }
}
