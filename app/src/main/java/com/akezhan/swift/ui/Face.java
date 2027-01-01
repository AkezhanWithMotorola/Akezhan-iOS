package com.akezhan.swift.ui;

import java.util.Objects;

/** How letters look. */
public final class Face {
    public final double size; public final long weight; public final String design; public final boolean slants, digits, under, through;
    private final int hash;
    /** What the phone made of it. */
    public Object made;
    public Face(double size, long weight, String design, boolean slants, boolean digits, boolean under, boolean through) {
        this.size = size; this.weight = weight; this.design = design; this.slants = slants; this.digits = digits; this.under = under; this.through = through;
        hash = Objects.hash(size, weight, design, slants, digits, under, through);
    }
    @Override public boolean equals(Object o) {
        if (!(o instanceof Face)) return false;
        final Face f = (Face) o;
        return f.hash == hash && f.size == size && f.weight == weight && f.design.equals(design) && f.slants == slants && f.digits == digits && f.under == under && f.through == through;
    }
    @Override public int hashCode() { return hash; }
}
