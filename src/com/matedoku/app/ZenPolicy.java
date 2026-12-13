package com.matedoku.app;

/** Zen is an Endless-only modifier (v1.52). */
public final class ZenPolicy {
    private ZenPolicy() {}
    public static boolean allowed(boolean dailyMode, boolean campaignMode) {
        return !dailyMode && !campaignMode;
    }
    public static boolean effective(boolean endlessZenPref,
                             boolean dailyMode, boolean campaignMode) {
        return endlessZenPref && allowed(dailyMode, campaignMode);
    }
}
