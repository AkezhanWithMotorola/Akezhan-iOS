package com.akezhan.swift.sys;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** UnsafeMutableRawPointer: a place in memory outside of Java's own. Unlike in C, reading beyond its end is an error and not a riddle. */
public final class Pointer {
    private final ByteBuffer all;
    private final int from;
    private Pointer(ByteBuffer all, int from) { this.all = all; this.from = from; }
    public static Pointer allocate(long bytes) { return new Pointer(ByteBuffer.allocateDirect((int) bytes).order(ByteOrder.nativeOrder()), 0); }
    /** The memory of [b], from where it stands. */
    public static Pointer to(ByteBuffer b) { return new Pointer(b.duplicate().order(ByteOrder.nativeOrder()), b.position()); }
    public Pointer moved(long by) { return new Pointer(all, from + (int) by); }
    /** The next [count] bytes. */
    public ByteBuffer part(long count) { final ByteBuffer b = all.duplicate().order(ByteOrder.nativeOrder()); b.position(from); b.limit(from + (int) count); return b; }

    public long byteAt(long i) { return all.get(from + (int) i) & 255; }
    public void byteAt(long i, long v) { all.put(from + (int) i, (byte) v); }
    public long shortAt(long i) { return all.getShort(from + (int) i); }
    public void shortAt(long i, long v) { all.putShort(from + (int) i, (short) v); }
    public int intAt(long i) { return all.getInt(from + (int) i); }
    public void intAt(long i, int v) { all.putInt(from + (int) i, v); }
    public long longAt(long i) { return all.getLong(from + (int) i); }
    public void longAt(long i, long v) { all.putLong(from + (int) i, v); }
    public float floatAt(long i) { return all.getFloat(from + (int) i); }
    public void floatAt(long i, float v) { all.putFloat(from + (int) i, v); }
    public static void copy(Pointer to, Pointer from, long count) { to.part(count).put(from.part(count)); }
    public static void fill(Pointer to, int with, long count) { for (int i = 0; i < count; i++) to.byteAt(i, with); }
    @Override public boolean equals(Object o) { return o instanceof Pointer && ((Pointer) o).all.equals(all) && ((Pointer) o).from == from; }
    @Override public int hashCode() { return from; }
}
