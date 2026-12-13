package com.matedoku.app;
import java.util.LinkedHashSet;
import java.util.Set;
/** Endless master RNG stream (v1.30): one master seed persisted for app lifecycle, global board index, seen board hashes rejected. Pure Java. */
public final class EndlessRng {
    public long masterSeed; public long nextIndex;
    public final Set<Long> seen = new LinkedHashSet<>();
    public EndlessRng(long masterSeed, long nextIndex, String seenEncoded) {
        this.masterSeed=masterSeed; this.nextIndex=Math.max(0,nextIndex);
        if (seenEncoded!=null) for(String s:seenEncoded.split(",")) if(!s.isEmpty()) try{seen.add(Long.parseUnsignedLong(s,16));}catch(Exception ignored){}
    }
    public static long splitmix64(long z){z=(z^(z>>>30))*0xBF58476D1CE4E5B9L;z=(z^(z>>>27))*0x94D049BB133111EBL;return z^(z>>>31);}
    public long seedFor(long index){return splitmix64(masterSeed ^ GameConfig.ENDLESS_SEED_TAG ^ (index*0x9E3779B97F4A7C15L));}
    public long drawIndex(){return nextIndex++;}
    public boolean markSeen(long hash){return seen.add(hash);}
    public boolean isSeen(long hash){return seen.contains(hash);}
    public String encodeSeen(){StringBuilder sb=new StringBuilder();for(long h:seen){if(sb.length()>0)sb.append(',');sb.append(Long.toUnsignedString(h,16));}return sb.toString();}
    public void reset(long newMaster){masterSeed=newMaster;nextIndex=0;seen.clear();}
}
