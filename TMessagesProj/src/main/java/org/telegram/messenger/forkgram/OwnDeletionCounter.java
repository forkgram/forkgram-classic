package org.telegram.messenger.forkgram;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

// [classic] #161: one operation per search, migration lookup and deletion request; UI-thread only.
public final class OwnDeletionCounter {
    private int pending = 1;
    private long confirmed;
    private boolean success = true;
    private final HashMap<Long, HashSet<Integer>> seen = new HashMap<>();

    public ArrayList<Integer> reserve(long peer, List<Integer> ids) {
        HashSet<Integer> set = seen.get(peer);
        if (set == null) seen.put(peer, set = new HashSet<>());
        ArrayList<Integer> unique = new ArrayList<>();
        for (int id : ids) {
            if (id > 0 && set.add(id)) unique.add(id);
        }
        return unique;
    }

    public void begin() {
        if (pending == 0) throw new IllegalStateException("Deletion already completed");
        pending++;
    }

    public boolean finish(boolean acknowledged, int count) {
        if (pending == 0) throw new IllegalStateException("Deletion already completed");
        success &= acknowledged;
        if (acknowledged) confirmed += count;
        return --pending == 0;
    }

    public long confirmed() { return confirmed; }
    public boolean success() { return success; }
}
