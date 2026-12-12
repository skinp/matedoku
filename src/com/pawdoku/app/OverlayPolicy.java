package com.pawdoku.app;

/**
 * Transient overlay rules (v1.23, owner feedback): hint highlight
 * is never permanent. It auto-fades, dismisses on the next board
 * interaction without consuming that action, and one tap on the
 * hint banner clears hint + draft overlays together. Entering
 * Draft clears the hint highlight; asking for a hint while
 * drafting clears ghosts and exits Draft first, so the two
 * overlays never stack confusingly. Draft itself has no pop-up:
 * frame + chip + button badge are the signalling.
 */
public final class OverlayPolicy {
    private OverlayPolicy() { }

    /**
     * Hint highlight/banner auto-dismiss delay. 15 s (v1.26, owner
     * feedback: 6 s is too short to study a deduction; board-tap
     * dismissal is the primary exit, this is only a backstop).
     * Matches the web build.
     */
    public static final long HINT_FADE_MS = 15000;

    /** Board tap/drag/draft-toggle dismisses a visible hint. */
    public static boolean dismissHintOnBoardInteraction(boolean hintVisible) {
        return hintVisible;
    }

    /** Entering Draft clears any hint highlight. */
    public static boolean clearHintOnEnterDraft(boolean enteringDraft) {
        return enteringDraft;
    }

    /** Hint while drafting: clear ghosts + exit Draft first. */
    public static boolean clearDraftOnHint(boolean draftMode, int ghosts) {
        return draftMode || ghosts > 0;
    }

    /** One banner tap clears hint and draft overlays together. */
    public static boolean bannerTapClearsAll(boolean hintVisible,
                                             boolean draftMode, int ghosts) {
        return hintVisible && (draftMode || ghosts > 0);
    }
}
