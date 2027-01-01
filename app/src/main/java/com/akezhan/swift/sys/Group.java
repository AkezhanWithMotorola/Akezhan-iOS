package com.akezhan.swift.sys;

import com.akezhan.swift.F0;
import java.util.ArrayList;

/** DispatchGroup. */
public final class Group {
    private int inside; private final ArrayList<Runnable> after = new ArrayList<>();
    public synchronized void enter() { inside++; }
    public void leave() {
        final ArrayList<Runnable> now; synchronized (this) { if (inside == 0) throw new IllegalStateException("BUG IN CLIENT OF LIBDISPATCH: Unbalanced call to dispatch_group_leave()"); if (--inside > 0) return; notifyAll(); now = new ArrayList<>(after); after.clear(); }
        for (Runnable r : now) r.run();
    }
    public synchronized void await() { boolean cut = false; while (inside > 0) try { wait(); } catch (InterruptedException e) { cut = true; } if (cut) Thread.currentThread().interrupt(); }
    public void then(Queue q, F0<Void> f) { synchronized (this) { if (inside > 0) { after.add(() -> q.async(f, 0)); return; } } q.async(f, 0); }
    public void runs(Queue q, F0<Void> f) { enter(); q.async(() -> { try { return f.call(); } finally { leave(); } }, 0); }
}
