package com.matedoku.app;
import java.util.*;
/** Progress export format: header + type:key=value lines, escaped. */
final class ProgressBackup {
    static final String HEADER = "MATEDOKU-BACKUP-1";
    static String encode(Map<String, ?> prefs) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        List<String> keys = new ArrayList<>(prefs.keySet());
        Collections.sort(keys);
        for (String k : keys) {
            Object v = prefs.get(k);
            char t = v instanceof Integer ? 'I' : v instanceof Long ? 'L'
                : v instanceof Boolean ? 'B' : v instanceof Float ? 'F' : 'S';
            sb.append(t).append(':').append(esc(k)).append('=')
              .append(esc(String.valueOf(v))).append('\n');
        }
        return sb.toString();
    }
    static Map<String, Object> decode(String text) {
        if (text == null || !text.startsWith(HEADER))
            throw new IllegalArgumentException("Not a Matedoku backup");
        Map<String, Object> out = new LinkedHashMap<>();
        for (String line : text.split("\n")) {
            if (line.length() < 3 || line.charAt(1) != ':') continue;
            int eq = line.indexOf('=', 2);
            if (eq < 0) continue;
            String k = unesc(line.substring(2, eq));
            String v = unesc(line.substring(eq + 1));
            switch (line.charAt(0)) {
                case 'I': out.put(k, Integer.parseInt(v)); break;
                case 'L': out.put(k, Long.parseLong(v)); break;
                case 'B': out.put(k, Boolean.parseBoolean(v)); break;
                case 'F': out.put(k, Float.parseFloat(v)); break;
                default: out.put(k, v);
            }
        }
        if (out.isEmpty()) throw new IllegalArgumentException("Empty backup");
        return out;
    }
    private static String esc(String s) {
        return s.replace("\\", "\\\\").replace("\n", "\\n").replace("=", "\\e");
    }
    private static String unesc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                sb.append(n == 'n' ? '\n' : n == 'e' ? '=' : n);
            } else sb.append(c);
        }
        return sb.toString();
    }
}
