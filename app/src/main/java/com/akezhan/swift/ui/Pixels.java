package com.akezhan.swift.ui;

/** Points of 0xAABBGGRR, the alpha multiplied in. */
public final class Pixels {
    public final long width, height; public final int[] at;
    public boolean fresh = true;
    /** What the canvas made of them. */
    public Object made;
    public Pixels(long width, long height) { this.width = width; this.height = height; at = new int[(int) (width * height)]; }
    public void changed() { fresh = true; }
    public void wipe() { java.util.Arrays.fill(at, 0); fresh = true; }
}
