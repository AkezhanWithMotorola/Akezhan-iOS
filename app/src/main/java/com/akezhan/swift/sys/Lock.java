package com.akezhan.swift.sys;

import com.akezhan.swift.F0;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

/** NSLock, NSRecursiveLock and NSCondition. */
public final class Lock extends ReentrantLock {
    private final Condition called = newCondition();
    public void await() { called.awaitUninterruptibly(); }
    public boolean await(double seconds) {
        try { return called.await((long) (seconds * 1e9), TimeUnit.NANOSECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }
    public void one() { called.signal(); }
    public void all() { called.signalAll(); }
    public <R> R with(F0<R> f) { lock(); try { return f.call(); } finally { unlock(); } }
}
