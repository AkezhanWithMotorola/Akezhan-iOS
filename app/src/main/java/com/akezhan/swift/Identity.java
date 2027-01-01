package com.akezhan.swift;

/** ObjectIdentifier: the same only for the very same object. */
public final class Identity implements Ordered {
    private final Object of;
    public Identity(Object of) { this.of = of; }
    @Override public boolean equals(Object o) { return o instanceof Identity && ((Identity) o).of == of; }
    @Override public int hashCode() { return System.identityHashCode(of); }
    @Override public boolean isLess(Object o) { return hashCode() < o.hashCode(); }
}
