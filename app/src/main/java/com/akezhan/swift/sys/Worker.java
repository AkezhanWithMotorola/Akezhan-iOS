package com.akezhan.swift.sys;

import com.akezhan.swift.F0;

/** Thread of Foundation: one that has been cancelled is only told so and goes on until it looks. */
public final class Worker extends Thread {
    private final F0<Void> body;
    private volatile boolean cancelled;
    public Worker(F0<Void> body) { this.body = body; setDaemon(true); }
    @Override public void run() { body.call(); }
    public void cancel() { cancelled = true; }
    public boolean isCancelled() { return cancelled; }
    public boolean isDone() { return getState() == State.TERMINATED; }
    public static void detach(F0<Void> f) { new Worker(f).start(); }
}
