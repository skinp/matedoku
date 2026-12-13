package com.matedoku.app;

/**
 * Version label formatting. The values come from the installed
 * package (AndroidManifest versionName/versionCode via
 * PackageManager) — the manifest stays the single source, this
 * class only formats. Pure Java for the JVM harness.
 */
public final class AppVersion {
    private AppVersion() { }

    /** e.g. "Matedoku 1.28 (29)"; blank name/code degrade cleanly. */
    public static String label(String versionName, long versionCode) {
        String name = versionName == null ? "" : versionName.trim();
        if (name.isEmpty() && versionCode <= 0) return "Matedoku";
        if (name.isEmpty()) return "Matedoku (" + versionCode + ")";
        if (versionCode <= 0) return "Matedoku " + name;
        return "Matedoku " + name + " (" + versionCode + ")";
    }
}
