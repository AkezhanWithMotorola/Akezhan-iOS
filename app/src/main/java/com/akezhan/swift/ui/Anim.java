package com.akezhan.swift.ui;

import com.akezhan.swift.F0;

/** withAnimation: what changes in its closure moves there instead of jumping. */
public final class Anim {
    private Anim() {}
    /** The way and the time of the last one; whoever draws a change shortly afterwards takes it. */
    public static volatile Node how;
    public static volatile long at;
    public static void run(Node a, F0<Void> f) { how = a; at = System.nanoTime(); f.call(); }
}
