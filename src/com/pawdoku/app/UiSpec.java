package com.pawdoku.app;

/**
 * Pure-Java responsive layout spec for the board-first UI (v1.8).
 * No Android deps: MainActivity feeds it the real display size in dp
 * (from DisplayMetrics, so it adapts to any device/aspect/resize) and
 * builds chrome from the returned Layout. The JVM harness verifies
 * the formulas across representative sizes.
 *
 * Sizing model (v1.8 hybrid B+C, Captain's pick): two visual
 * sections. (1) Info bar like proposal B, no card/divider:
 * timer - difficulty pill - grid size (separate) - streak far
 * right; no Daily text (top game pill carries it), no hearts or
 * hit bubbles. (2) Board-attached strip like proposal C directly
 * above the grid, aligned to board width/edges: placed-Mate hit
 * bubbles left, hearts right, tight gap to the board.
 *   unit u = clamp(min(w,h) / 412, 0.85, 1.30)   // 412dp = reference phone
 *   icon button = clamp(56u, 52, 72) dp
 *   top bar     = icon button height
 *   info bar    = clamp(38u, 36, 52) dp  (statusRowDp, kept name)
 *   board strip = clamp(30u, 28, 40) dp  (bubbles left, hearts right)
 *   strip->board gap = clamp(6u, 5, 9) dp (attached, tight)
 *   bottom bar  = clamp(64u, 60, 84) dp
 *   side pad    = clamp(3.5% of min(w,h), 10, 28) dp
 *   section gap = clamp(18u, 14, 26) dp (minimum
 *                 info->strip and board->actions separation)
 *   board (portrait)  = min(w - 2*pad, h - chrome, 660)   // square
 *   board (landscape) = min(h - 2*pad - strip - stripGap,
 *                           w - rail - 2*pad, 660)
 *   rail (landscape)  = clamp(30% of w, 208, 320) dp
 * Top-bar->info gap is present but minimal/modest (Captain:
 * "somewhat minimal, not a giant amount"): fixed
 * clamp(14u, 12, 20)dp, does not share leftover height.
 * Portrait leftover height is split 45/55 (on top of section-gap
 * minimums) between info->strip and board->actions gaps, so the
 * board cluster breathes and the action row anchors near the
 * bottom above the nav inset. MainActivity applies gaps as
 * weighted spacers, so insets shrink them proportionally instead
 * of clipping. 660dp cap stops tablet ballooning. Reference
 * 412x915: board 384dp (93% w), chrome 256dp, gaps 14/142/169.
 */
public final class UiSpec {
    private UiSpec() { }

    public static final int MAX_BOARD_DP = GameConfig.MAX_BOARD_DP;
    public static final int MIN_TOUCH_DP = GameConfig.MIN_TOUCH_DP;

    public static final class Layout {
        public final int widthDp, heightDp;
        public final boolean landscape;
        public final float unit;
        public final int iconButtonDp, topBarDp, statusRowDp, bottomBarDp;
        /** v1.8: board-attached strip (bubbles/hearts) + tight gap. */
        public final int boardStripDp, stripBoardGapDp;
        public final int sidePaddingDp, railDp, boardSideDp;
        public final int sectionGapDp;
        /** Portrait breathing gaps (0 in landscape; rail flexes). */
        public final int topGapDp, statusBoardGapDp, boardBottomGapDp;
        /** Alias reading: info-bar -> board-strip gap. */
        public int infoStripGapDp() { return statusBoardGapDp; }
        public final int timerTextSp, gradeTextSp, modeTextSp, labelTextSp;
        public final int heartsWidthDp, bubblesWidthDp;

        Layout(int w, int h) {
            widthDp = w;
            heightDp = h;
            landscape = w > h;
            int minDim = Math.min(w, h);
            unit = clamp(minDim / 412f, 0.85f, 1.30f);
            iconButtonDp = clamp(Math.round(56 * unit), 52, 72);
            topBarDp = iconButtonDp;
            statusRowDp = clamp(Math.round(38 * unit), 36, 52);
            boardStripDp = clamp(Math.round(30 * unit), 28, 40);
            stripBoardGapDp = clamp(Math.round(6 * unit), 5, 9);
            bottomBarDp = clamp(Math.round(64 * unit), 60, 84);
            sidePaddingDp = clamp(Math.round(minDim * 0.035f), 10, 28);
            sectionGapDp = clamp(Math.round(18 * unit), 14, 26);
            timerTextSp = clamp(Math.round(17 * unit), 15, 22);
            gradeTextSp = clamp(Math.round(11 * unit), 10, 14);
            modeTextSp = clamp(Math.round(12 * unit), 11, 15);
            labelTextSp = clamp(Math.round(11 * unit), 10, 14);
            topGapDp = landscape ? 0 : clamp(Math.round(14 * unit), 12, 20);
            heartsWidthDp = Math.round(66 * unit);
            bubblesWidthDp = Math.round(104 * unit);
            if (landscape) {
                railDp = clamp(Math.round(w * 0.30f), 208, 320);
                boardSideDp = Math.max(0, Math.min(MAX_BOARD_DP,
                        Math.min(h - 2 * sidePaddingDp - boardStripDp
                                        - stripBoardGapDp,
                                w - railDp - 2 * sidePaddingDp)));
                statusBoardGapDp = boardBottomGapDp = 0;
            } else {
                railDp = 0;
                boardSideDp = Math.max(0, Math.min(MAX_BOARD_DP,
                        Math.min(w - 2 * sidePaddingDp,
                                h - chromeHeightDp())));
                // Top gap stays modest/fixed. Leftover height goes
                // 45% info->strip, 55% board->actions (anchored low).
                int extra = Math.max(0, h - chromeHeightDp() - boardSideDp);
                int infoExtra = Math.round(extra * 0.45f);
                statusBoardGapDp = sectionGapDp + infoExtra;
                boardBottomGapDp = sectionGapDp + (extra - infoExtra);
            }
        }

        /**
         * Portrait fixed chrome: top + modest top gap + info +
         * strip + strip gap + bottom + two minimum section gaps
         * + vertical padding. Leftover beyond this and the board
         * becomes breathing gaps.
         */
        public int chromeHeightDp() {
            return topBarDp + topGapDp + statusRowDp + boardStripDp
                    + stripBoardGapDp + bottomBarDp
                    + 2 * sectionGapDp + 12;
        }

        public double boardHeightFraction() {
            return heightDp <= 0 ? 0 : (double) boardSideDp / heightDp;
        }

        public double boardWidthFraction() {
            return widthDp <= 0 ? 0 : (double) boardSideDp / widthDp;
        }

        /** Bottom-control width: fluid, capped, touch-safe. */
        public int bottomButtonWidthDp(int count) {
            int avail = landscape ? railDp - 16 : widthDp - 2 * sidePaddingDp;
            int each = avail / Math.max(1, count) - 12;
            return clamp(each, 64, Math.round(120 * unit));
        }
    }

    public static Layout layout(int widthDp, int heightDp) {
        return new Layout(Math.max(1, widthDp), Math.max(1, heightDp));
    }

    static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Short grade label for the status pill (colour carries the rest). */
    public static String gradeShort(int grade) {
        switch (grade) {
            case Puzzle.GRADE_EASY: return "EASY";
            case Puzzle.GRADE_MEDIUM: return "MED";
            case Puzzle.GRADE_HARD: return "HARD";
            case Puzzle.GRADE_EXPERT: return "EXPERT";
            case Puzzle.GRADE_MASTER: return "MASTER";
            case Puzzle.GRADE_EXTREME: return "EXTREME";
            default: return "—";
        }
    }

    /**
     * Info-bar size label (v1.34): plain size in Daily/Endless;
     * Campaign appends the ladder position so the level is
     * visible without opening the game menu.
     */
    public static String infoSizeLabel(int size, boolean campaignMode,
                                       int campaignLevel, int totalLevels) {
        String base = size + "\u00D7" + size;
        return campaignMode
                ? base + " \u00B7 Lv " + campaignLevel + "/" + totalLevels
                : base;
    }

    /**
     * Campaign swipe (v1.43, widened v1.47): horizontal swipe on
     * header/info/empty areas outside the board, never the board (board drag paints X).
     * Left = next unlocked level, right = previous. Returns target
     * level, or -1 for no navigation (too short, too vertical, or
     * already at the unlocked boundary).
     */
    public static int campaignSwipeTarget(int level, int unlocked,
                                          float dxDp, float dyDp) {
        if (Math.abs(dxDp) < 48 || Math.abs(dxDp) < 2 * Math.abs(dyDp))
            return -1;
        int target = dxDp < 0 ? level + 1 : level - 1;
        return target >= 1 && target <= unlocked ? target : -1;
    }

    /**
     * Campaign board page-swipe (v1.47): fast, long, mostly-
     * horizontal flick pages prev/next unlocked; slow/short
     * drags remain X paint. Thresholds: >=96dp, |dx| >= 3|dy|,
     * velocity >= 0.35dp/ms, duration <= 600ms.
     */
    public static int campaignPageSwipeTarget(int level, int unlocked,
            float dxDp, float dyDp, long dtMs) {
        if (dtMs <= 0 || dtMs > 600) return -1;
        if (Math.abs(dxDp) < 96 || Math.abs(dxDp) < 3 * Math.abs(dyDp))
            return -1;
        if (Math.abs(dxDp) / dtMs < 0.35f) return -1;
        int target = dxDp < 0 ? level + 1 : level - 1;
        return target >= 1 && target <= unlocked ? target : -1;
    }

    /**
     * First endless level of each board-size band (see
     * Puzzle.sizeForLevel). The game sheet's size selector jumps to
     * this level, preserving the existing level/size semantics.
     */
    public static int firstLevelForSize(int size) {
        switch (size) {
            case 5: return 1;
            case 6: return 21;
            case 7: return 41;
            case 8: return 61;
            case 9: return 81;
            case 10: return 101;
            default: return 1;
        }
    }

    /**
     * Endless new-grid staging (v1.20): size/difficulty chips only
     * stage a selection; nothing deals until Create is tapped.
     * Target level for the staged selection: a size change jumps
     * to that size band's first board, a difficulty-only change
     * redeals the current level at the new preference, and no
     * change deals the next board at the same settings.
     */
    public static int newGridTargetLevel(int currentLevel,
                                         int currentSize,
                                         int stagedSize,
                                         int currentDiff,
                                         int stagedDiff) {
        if (stagedSize != currentSize)
            return firstLevelForSize(stagedSize);
        if (stagedDiff != currentDiff) return currentLevel;
        return currentLevel + 1;
    }

    /**
     * Chip-row layout for sheet selectors (v1.12). The v1.11 row
     * forced every chip into one equal-weight row with wrap-content
     * height, so "Expert"/"Master" broke mid-word ("Exper/t") and
     * heights went uneven on phone widths. This spec decides, from
     * the available sheet width and the longest label, whether the
     * chips fit one row at a readable size or wrap cleanly into
     * balanced rows (6 difficulty chips -> 3+3 on phones). Chips
     * are single-line with one fixed height in every row, so labels
     * can never break or clip and rows always align.
     *
     * Text model: bold label glyphs average ~0.60em; a chip needs
     * longestChars * 0.60 * textSp + 12dp padding. The caller
     * passes font-scale-adjusted available width, so large system
     * fonts wrap earlier instead of squeezing.
     */
    public static final class ChipLayout {
        public final int columns, rows, textSp, chipHeightDp, chipWidthDp;
        ChipLayout(int columns, int rows, int textSp, int chipWidthDp) {
            this.columns = columns;
            this.rows = rows;
            this.textSp = textSp;
            this.chipHeightDp = 44;
            this.chipWidthDp = chipWidthDp;
        }
    }

    /** Width one chip needs for its longest label at textSp. */
    public static int chipMinWidthDp(int longestChars, int textSp) {
        return (int) Math.ceil(Math.max(1, longestChars) * 0.60 * textSp) + 12;
    }

    public static ChipLayout chipLayout(int availableDp, int count,
                                        int longestChars) {
        int avail = Math.max(120, availableDp);
        int n = Math.max(1, count);
        // Prefer one row, shrinking text 14 -> 12sp before wrapping;
        // never below 12sp (readability floor — wrap instead).
        for (int sp = 14; sp >= 12; sp--) {
            int need = chipMinWidthDp(longestChars, sp);
            if (n * need + (n - 1) * 6 <= avail)
                return new ChipLayout(n, 1, sp,
                        (avail - (n - 1) * 6) / n);
        }
        // Wrap into the fewest balanced rows that fit at 13sp
        // (12sp if even that is too wide, e.g. very narrow sheet).
        for (int sp = 13; sp >= 12; sp--) {
            int need = chipMinWidthDp(longestChars, sp);
            int cols = Math.max(1, (avail + 6) / (need + 6));
            if (cols >= 2 || sp == 12) {
                cols = Math.min(cols, n);
                // Balance rows (6 -> 3+3, 5 -> 3+2, 3 -> 2+1).
                int rows = (n + cols - 1) / cols;
                cols = (n + rows - 1) / rows;
                return new ChipLayout(cols, rows, sp,
                        (avail - (cols - 1) * 6) / cols);
            }
        }
        return new ChipLayout(1, n, 12, avail); // unreachable
    }

    /** Hearts to draw filled, clamped to the 0..3 the game allows. */
    public static int filledHearts(int hearts) {
        return Math.max(0, Math.min(3, hearts));
    }

    /** Progress bubbles filled, clamped to board size. */
    public static int filledBubbles(int placed, int size) {
        return Math.max(0, Math.min(Math.max(0, size), placed));
    }
}
