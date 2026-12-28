package com.akezhan.swift.ui;

public final class CGSize {
    public static final CGSize zero = new CGSize(0, 0);
    public final double width, height;
    public CGSize(double width, double height) { this.width = width; this.height = height; }
    @Override public boolean equals(Object o) { return o instanceof CGSize && ((CGSize) o).width == width && ((CGSize) o).height == height; }
    @Override public int hashCode() { return Double.hashCode(width) * 31 + Double.hashCode(height); }
    @Override public String toString() { return "(" + width + ", " + height + ")"; }
}
