package com.matedoku.app;

/**
 * Catppuccin Frappé theme tokens (extracted from MainActivity,
 * refactor v1.22): palette, region colours and grade colours.
 * Pure constants — no Android deps — so the JVM harness can use
 * them. UI classes static-import these names.
 */
final class Theme {
    private Theme() { }

// Catppuccin Frappé palette.
static final int[] REGION_COLORS = {
        0xFFE78284, // red
        0xFFEF9F76, // peach
        0xFFE5C890, // yellow
        0xFFA6D189, // green
        0xFF81C8BE, // teal
        0xFF99D1DB, // sky
        0xFF8CAAEE, // blue
        0xFFCA9EE6, // mauve
        0xFFF4B8E4, // pink
        0xFFBABBF1, // lavender (10th region, v1.24)
};
static final int BG = 0xFF303446;       // base
static final int MANTLE = 0xFF292C3C;
static final int CRUST = 0xFF232634;
static final int SURFACE0 = 0xFF414559;
static final int SURFACE1 = 0xFF51576D;
static final int BLUE = 0xFF8CAAEE;
static final int TEAL = 0xFF81C8BE;
static final int INK = 0xFFC6D0F5;      // text
static final int SUBTEXT = 0xFFA5ADCE;  // subtext0
static final int YELLOW = 0xFFE5C890;
static final int WRONG_X = 0xFF9E2B25;  // deep red, reads on pastel accents


    /** Grade colours, gentle -> alarming: green/teal/yellow/peach/red. */
static int gradeColor(int grade) {
    int[] colors = {SURFACE0, 0xFFA6D189, 0xFF81C8BE,
            0xFFE5C890, 0xFFEF9F76, 0xFFE78284, 0xFFCA9EE6};
    return colors[Math.max(0, Math.min(6, grade))];
}
}
