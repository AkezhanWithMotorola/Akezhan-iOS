package com.akezhan.swift.sys;

import com.akezhan.swift.F0;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** DispatchQueue. The one of the main thread is given by the app: [main] and [here]. */
public final class Queue {
    /** Who runs something on the main thread after so many seconds. */
    public interface Main { void run(Runnable work, double after); boolean here(); }
    public static volatile Main main = null;
    public static final Queue MAIN = new Queue((ScheduledExecutorService) null);
    public static final Queue CROWD = new Queue(threads("swift", 4));

    private final ScheduledExecutorService line;
    private Queue(ScheduledExecutorService line) { this.line = line; }
    /** One after the other. */
    public Queue(String label) { this(threads(label, 1)); }
    private static ScheduledExecutorService threads(String name, int n) { return Executors.newScheduledThreadPool(n, r -> { final Thread t = new Thread(r, name); t.setDaemon(true); return t; }); }

    public static boolean isMain() { final Main m = main; return m != null && m.here(); }
    public void async(F0<Void> f, double after) {
        if (line != null) { line.schedule(f::call, (long) (after * 1e9), TimeUnit.NANOSECONDS); return; }
        final Main m = main; if (m == null) CROWD.async(f, after); else m.run(f::call, after);
    }
    public <R> R sync(F0<R> f) {
        if (line == null && isMain()) return f.call();
        final Object[] got = new Object[1]; final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        async(() -> { try { got[0] = f.call(); } finally { done.countDown(); } return null; }, 0);
        try { done.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        @SuppressWarnings("unchecked") final R r = (R) got[0]; return r;
    }
}
