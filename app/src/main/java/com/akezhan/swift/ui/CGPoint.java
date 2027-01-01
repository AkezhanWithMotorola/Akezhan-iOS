package com.akezhan.swift.ui;

public final class CGPoint {
    public final double x, y;
    public CGPoint(double x, double y) { this.x = x; this.y = y; }
    @Override public boolean equals(Object o) { return o instanceof CGPoint && ((CGPoint) o).x == x && ((CGPoint) o).y == y; }
    @Override public int hashCode() { return Double.hashCode(x) * 31 + Double.hashCode(y); }
    @Override public String toString() { return "(" + x + ", " + y + ")"; }
}
