package com.akezhan.swift;

import java.util.Iterator;

/** a..<b, a...b, a..., ..<b */
public final class SwiftRange<T> extends Seq<T> {
    private final T lower, upper;
    private final boolean closed;
    private SwiftRange(T lower, T upper, boolean closed) { this.lower = lower; this.upper = upper; this.closed = closed; }
    public static <T> SwiftRange<T> open(T a, T b) { Rt.check(Rt.compare(a, b) <= 0, "Range requires lowerBound <= upperBound"); return new SwiftRange<>(a, b, false); }
    public static <T> SwiftRange<T> closed(T a, T b) { Rt.check(Rt.compare(a, b) <= 0, "Range requires lowerBound <= upperBound"); return new SwiftRange<>(a, b, true); }
    public static <T> SwiftRange<T> from(T a) { return new SwiftRange<>(a, null, true); }
    public static <T> SwiftRange<T> to(T b, boolean closed) { return new SwiftRange<>(null, b, closed); }

    public T getLower() { return lower; }
    public T getUpper() { return upper; }
    public boolean isClosed() { return closed; }
    public T lowerBound() { return lower; }
    public T upperBound() { return upper; }
    public boolean has(T v) { if (lower != null && Rt.compare(v, lower) < 0) return false; if (upper == null) return true; final int c = Rt.compare(v, upper); return closed ? c <= 0 : c < 0; }
    @Override public boolean contains(T v) { return has(v); }

    private static long whole(Object o) { if (!(o instanceof Long)) throw new IllegalStateException("only a range of Int can be gone through"); return (Long) o; }
    @Override public long count() { return whole(upper) - whole(lower) + (closed ? 1 : 0); }
    @SuppressWarnings("unchecked")
    @Override public Iterator<T> iterator() {
        final long from = whole(lower), n = count();
        return new Iterator<T>() {
            private long i;
            @Override public boolean hasNext() { return i < n; }
            @Override public T next() { return (T) (Object) (from + i++); }
        };
    }

    @Override public boolean equals(Object o) { return o instanceof SwiftRange && Rt.eq(((SwiftRange<?>) o).lower, lower) && Rt.eq(((SwiftRange<?>) o).upper, upper) && ((SwiftRange<?>) o).closed == closed; }
    @Override public int hashCode() { return java.util.Objects.hash(lower, upper, closed); }
    @Override public String toString() { return (lower == null ? "" : Rt.str(lower)) + (closed ? "..." : "..<") + (upper == null ? "" : Rt.str(upper)); }
}
