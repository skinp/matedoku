package com.matedoku.app;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Undo snapshots: board state and hearts as one entry, so the two
 * can never drift out of sync (previously two parallel deques in
 * MainActivity whose sizes had to be maintained by hand).
 * Pure Java so the JVM harness can test it directly.
 */
public final class UndoStack {

    public static final int CAP = GameConfig.UNDO_CAP;

    public static final class Entry {
        public final int[][] state;
        public int hearts;

        public Entry(int[][] state, int hearts) {
            this.state = state;
            this.hearts = hearts;
        }
    }

    private final Deque<Entry> entries = new ArrayDeque<>();

    /** Snapshot a deep copy of {@code state} with the current hearts. */
    public void push(int[][] state, int hearts) {
        int[][] copy = new int[state.length][];
        for (int i = 0; i < state.length; i++) copy[i] = state[i].clone();
        entries.push(new Entry(copy, hearts));
        while (entries.size() > CAP) entries.removeLast();
    }

    public Entry pop() { return entries.pop(); }

    public boolean isEmpty() { return entries.isEmpty(); }

    public int size() { return entries.size(); }

    public void clear() { entries.clear(); }

    /**
     * Failed-hit barrier: a wrong Mate (or timeout strike) can
     * never be undone, and neither can any move before it.
     * Subsequent moves push fresh snapshots and remain undoable
     * back to — but not past — this point.
     */
    public void barrier() { entries.clear(); }

    /** Entries oldest-first, for GameState serialization. */
    public List<Entry> entriesOldestFirst() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) out.add(0, e); // deque head = newest
        return out;
    }

    /** Restore serialized entries (oldest-first), replacing current. */
    public void restoreAll(List<Entry> oldestFirst) {
        entries.clear();
        for (Entry e : oldestFirst) entries.push(e);
        while (entries.size() > CAP) entries.removeLast();
    }

    /**
     * A spent heart is not refundable by undoing an earlier
     * move: cap every snapshot's hearts at the current total.
     */
    public void capHearts(int maxHearts) {
        for (Entry e : entries) e.hearts = Math.min(e.hearts, maxHearts);
    }
}
