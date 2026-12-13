package com.matedoku.app;

/**
 * Overlay rules (v1.23; timeout removed v1.29): the hint has
 * NO auto-fade/countdown — it stays until the banner's explicit
 * X close button, the next board interaction (which still counts
 * as the player's move), or another explicit dismissal. The X
 * clears hint + draft overlays together. Entering
 * Draft clears the hint highlight; asking for a hint while
 * drafting clears ghosts and exits Draft first, so the two
 * overlays never stack confusingly. Draft itself has no pop-up:
 * frame + chip + button badge are the signalling.
 */
public final class OverlayPolicy {
    private OverlayPolicy() { }

    /** Hints never time out (v1.29). */
    public static final boolean HINT_AUTO_DISMISS = false;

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
