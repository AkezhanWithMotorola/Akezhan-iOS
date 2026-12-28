package com.akezhan.swift.ui;

import java.util.Arrays;

/** A line of strokes and curves. */
public final class Trace {
    public byte[] steps = new byte[8]; public double[] at = new double[32]; public int count, used;
    /** What the canvas made of it. */
    public Object made;
    private void add(int kind, double... v) {
        if (count == steps.length) steps = Arrays.copyOf(steps, count * 2);
        if (used + v.length > at.length) at = Arrays.copyOf(at, at.length * 2);
        steps[count++] = (byte) kind; System.arraycopy(v, 0, at, used, v.length); used += v.length; made = null;
    }
    public void move(double x, double y) { add(0, x, y); }
    public void line(double x, double y) { add(1, x, y); }
    public void curve(double ax, double ay, double bx, double by, double x, double y) { add(2, ax, ay, bx, by, x, y); }
    public void close() { add(3); }
}
