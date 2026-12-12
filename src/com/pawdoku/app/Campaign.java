package com.pawdoku.app;
/** Deterministic campaign ramp (v1.31): 120 levels, size bands of 20, grade pref rises within/across bands. */
public final class Campaign {
    public static final int TOTAL_LEVELS=120;
    public static int clampLevel(int l){return Math.max(1,Math.min(TOTAL_LEVELS,l));}
    public static int sizeFor(int level){return Puzzle.sizeForLevel(clampLevel(level));}
    public static int gradePrefFor(int level){level=clampLevel(level);int band=(level-1)/20;int within=((level-1)%20)/5;return Math.min(6,1+within+band/2);}
    public static Puzzle boardFor(int level){level=clampLevel(level);return Puzzle.forLevel(level,gradePrefFor(level));}
    public static int starsFor(boolean clean,int hints,int heartsLost){return clean?3:(hints==0&&heartsLost==0?3:hints<=1&&heartsLost==0?2:1);}
    public static String starsLabel(int n){return n>=3?"\u2605\u2605\u2605":n==2?"\u2605\u2605\u2606":n==1?"\u2605\u2606\u2606":"\u2606\u2606\u2606";}
    public static int[] decodeStars(String s){int[] a=new int[TOTAL_LEVELS+1];if(s!=null)for(int i=0;i<Math.min(s.length(),TOTAL_LEVELS);i++){char c=s.charAt(i);if(c>='0'&&c<='3')a[i+1]=c-'0';}return a;}
    public static String encodeStars(int[] a){StringBuilder sb=new StringBuilder();for(int i=1;i<=TOTAL_LEVELS;i++)sb.append((char)('0'+Math.max(0,Math.min(3,a[i]))));return sb.toString();}
}
