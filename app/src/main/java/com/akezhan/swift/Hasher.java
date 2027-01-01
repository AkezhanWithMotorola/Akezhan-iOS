package com.akezhan.swift;

public final class Hasher {
    private int h = 17;
    public void combine(Object o) { h = h * 31 + (o == null ? 0 : o.hashCode()); }
    public long end() { return h; }
    @Override public int hashCode() { return h; }
}
