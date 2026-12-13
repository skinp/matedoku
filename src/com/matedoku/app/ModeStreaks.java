package com.matedoku.app;
/** Per-mode streak rules v1.46: Daily consecutive days (GameState),
 * Campaign/Endless any solve +1, abandon/restart after first Mate breaks. */
public final class ModeStreaks {
    public static final String CAMPAIGN="campaignStreak", CAMPAIGN_BEST="campaignBestStreak";
    public static final String ENDLESS="endlessStreak", ENDLESS_BEST="endlessBestStreak";
    private ModeStreaks(){}
    public static int afterSolve(int cur){ return Math.max(0,cur)+1; }
    public static int afterBreak(int cur, boolean matePlaced){ return matePlaced?0:Math.max(0,cur); }
    public static String label(boolean daily, boolean campaign){
        return daily?"Daily streak":campaign?"Campaign streak":"Endless streak"; }
}
