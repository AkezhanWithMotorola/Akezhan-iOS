package com.akezhan.swift;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;

/** Array of Swift: a copy costs nothing until one of the two is changed. */
public final class SwiftArray<E> extends Seq<E> implements Value<SwiftArray<E>> {
    private ArrayList<E> a;
    private boolean shared;
    /** The place of the first part: 0 but in a slice. */
    private long base;

    public SwiftArray() { a = new ArrayList<>(); }
    private SwiftArray(ArrayList<E> a, boolean shared, long base) { this.a = a; this.shared = shared; this.base = base; }
    static <E> SwiftArray<E> wrap(ArrayList<E> a) { return new SwiftArray<>(a, false, 0); }

    @SafeVarargs
    public static <E> SwiftArray<E> of(E... all) { final ArrayList<E> l = new ArrayList<>(all.length); Collections.addAll(l, all); return wrap(l); }
    public static <E> SwiftArray<E> from(Seq<E> all) { return wrap(all.list()); }
    /** For Kotlin and Java, which bring lists of their own. */
    public static <E> SwiftArray<E> from(Iterable<? extends E> all) { final ArrayList<E> l = new ArrayList<>(); for (final E e : all) l.add(e); return wrap(l); }
    public static <E> SwiftArray<E> repeat(E e, long n) { final ArrayList<E> l = new ArrayList<>((int) n); for (long i = 0; i < n; i++) l.add(Rt.copy(e)); return wrap(l); }
    public static <X, Y> SwiftArray<Tup.Two<X, Y>> zip(Seq<X> a, Seq<Y> b) { final ArrayList<Tup.Two<X, Y>> l = new ArrayList<>(); final Iterator<X> i = a.iterator(); final Iterator<Y> j = b.iterator(); while (i.hasNext() && j.hasNext()) l.add(new Tup.Two<>(i.next(), j.next())); return wrap(l); }
    public static SwiftArray<Long> stride(long a, long b, long by, boolean last) { Rt.check(by != 0, "Stride size must not be zero"); final ArrayList<Long> l = new ArrayList<>(); for (long i = a; by > 0 ? (i < b || last && i == b) : (i > b || last && i == b); i += by) l.add(i); return wrap(l); }
    public static SwiftArray<Double> stride(double a, double b, double by, boolean last) { Rt.check(by != 0, "Stride size must not be zero"); final ArrayList<Double> l = new ArrayList<>(); double v = a; for (long n = 1; by > 0 ? (v < b || last && v == b) : (v > b || last && v == b); n++) { l.add(v); v = a + n * by; } return wrap(l); }

    @Override public SwiftArray<E> copy() { shared = true; return new SwiftArray<>(a, true, base); }
    private ArrayList<E> mine() { if (shared) { a = new ArrayList<>(a); shared = false; } return a; }
    private int at(long i) { final long n = i - base; if (n < 0 || n >= a.size()) throw new IndexOutOfBoundsException("Index out of range"); return (int) n; }

    @Override public long count() { return a.size(); }
    @Override int hint() { return a.size(); }
    @Override public boolean isEmpty() { return a.isEmpty(); }
    @Override public E first() { return a.isEmpty() ? null : a.get(0); }
    public E last() { return a.isEmpty() ? null : a.get(a.size() - 1); }
    @Override ArrayList<E> list() { return new ArrayList<>(a); }
    /** Goes through the list as it is now, even when somebody changes it meanwhile. */
    @Override public Iterator<E> iterator() {
        shared = true;
        final ArrayList<E> l = a;
        return new Iterator<E>() {
            private int i;
            @Override public boolean hasNext() { return i < l.size(); }
            @Override public E next() { return l.get(i++); }
        };
    }
    public java.util.List<E> toList() { return new ArrayList<>(a); }

    public long startIndex() { return base; }
    public long endIndex() { return base + a.size(); }
    public SwiftRange<Long> indices() { return SwiftRange.open(base, base + a.size()); }
    public E get(long i) { return a.get(at(i)); }
    public void set(long i, E e) { final int n = at(i); mine().set(n, e); }
    SwiftArray<E> part(long from, long to) { return new SwiftArray<>(new ArrayList<>(a.subList((int) from, (int) to)), false, base + from); }
    public SwiftArray<E> slice(SwiftRange<Long> r) {
        final long from = r.getLower() == null ? base : r.getLower(); long to = r.getUpper() == null ? endIndex() : r.getUpper(); if (r.getUpper() != null && r.isClosed()) to++;
        if (from < base || to > endIndex() || from > to) throw new IndexOutOfBoundsException("Range out of bounds");
        return part(from - base, to - base);
    }
    public SwiftArray<E> plus(Seq<? extends E> o) { final ArrayList<E> l = new ArrayList<>(a); for (final E e : o) l.add(e); return wrap(l); }

    public void append(E e) { mine().add(e); }
    public void appendContentsOf(Seq<E> all) { mine().addAll(all.list()); }
    public void insertAt(E e, long i) { if (i == endIndex()) { append(e); return; } final int n = at(i); mine().add(n, e); }
    public void insertContentsOfAt(Seq<E> all, long i) { final int n = i == endIndex() ? a.size() : at(i); mine().addAll(n, all.list()); }
    public E removeAt(long i) { final int n = at(i); return mine().remove(n); }
    public void removeAtOffsets(SwiftArray<Long> all) { final SwiftArray<Long> l = all.sorted().reversed(); for (final long i : l) removeAt(i); }
    public void moveFromOffsetsToOffset(SwiftArray<Long> all, long to) {
        final ArrayList<E> moved = new ArrayList<>(); long at = to;
        for (final long i : all.sorted()) { moved.add(get(i)); if (i < to) at--; }
        removeAtOffsets(all); mine().addAll((int) (at - base), moved);
    }
    public E removeFirst() { Rt.check(!a.isEmpty(), "Can't remove first element from an empty collection"); return mine().remove(0); }
    public E removeLast() { Rt.check(!a.isEmpty(), "Can't remove last element from an empty collection"); return mine().remove(a.size() - 1); }
    public void removeFirst(long n) { Rt.check(n <= a.size(), "Can't remove more items from a collection than it contains"); mine().subList(0, (int) n).clear(); }
    public void removeLast(long n) { Rt.check(n <= a.size(), "Can't remove more items from a collection than it contains"); mine().subList((int) (a.size() - n), a.size()).clear(); }
    public E popLast() { return a.isEmpty() ? null : removeLast(); }
    public void removeAll() { a = new ArrayList<>(); shared = false; }
    public void removeAllWhere(F1<E, Boolean> f) { final ArrayList<E> l = new ArrayList<>(); for (final E e : a) if (!f.call(e)) l.add(e); a = l; shared = false; }
    public void sort() { mine().sort(Rt::compare); }
    public void sortBy(F2<E, E, Boolean> less) { mine().sort((x, y) -> less.call(x, y) ? -1 : less.call(y, x) ? 1 : 0); }
    public void reverse() { Collections.reverse(mine()); }
    public void shuffle() { Collections.shuffle(mine()); }
    public void swapAt(long i, long j) { Collections.swap(mine(), at(i), at(j)); }
    public void reserveCapacity(long n) { mine().ensureCapacity((int) n); }

    public Long firstIndexOf(E x) { for (int i = 0; i < a.size(); i++) if (Rt.eq(a.get(i), x)) return base + i; return null; }
    public Long lastIndexOf(E x) { for (int i = a.size() - 1; i >= 0; i--) if (Rt.eq(a.get(i), x)) return base + i; return null; }
    public Long firstIndexWhere(F1<E, Boolean> f) { for (int i = 0; i < a.size(); i++) if (f.call(a.get(i))) return base + i; return null; }
    public Long lastIndexWhere(F1<E, Boolean> f) { for (int i = a.size() - 1; i >= 0; i--) if (f.call(a.get(i))) return base + i; return null; }
    public E lastWhere(F1<E, Boolean> f) { for (int i = a.size() - 1; i >= 0; i--) if (f.call(a.get(i))) return a.get(i); return null; }
    public SwiftArray<SwiftArray<E>> splitSeparator(E by, long most, boolean omit) { return split(e -> Rt.eq(e, by), most, omit); }
    public SwiftArray<SwiftArray<E>> splitWhere(F1<E, Boolean> by) { return split(by, Long.MAX_VALUE, true); }
    SwiftArray<SwiftArray<E>> split(F1<E, Boolean> by, long most, boolean omit) {
        final SwiftArray<SwiftArray<E>> all = new SwiftArray<>(); int from = 0;
        for (int i = 0; i < a.size() && all.a.size() < most; i++) if (by.call(a.get(i))) { if (i > from || !omit) all.append(part(from, i)); from = i + 1; }
        if (from < a.size() || !omit) all.append(part(from, a.size()));
        return all;
    }
    public E popFirst() { if (a.isEmpty()) return null; base++; return mine().remove(0); }
    public void replace(SwiftRange<Long> r, Seq<E> with) { final SwiftArray<E> s = slice(r); final int from = (int) (s.base - base); final ArrayList<E> l = mine(); l.subList(from, from + s.a.size()).clear(); l.addAll(from, with.list()); }
    /** Those for which [f] holds go to the end. */
    public long partitionBy(F1<E, Boolean> f) { final ArrayList<E> x = new ArrayList<>(), y = new ArrayList<>(); for (final E e : a) (f.call(e) ? y : x).add(e); final long n = base + x.size(); x.addAll(y); a = x; shared = false; return n; }

    @Override public boolean equals(Object o) { return o instanceof SwiftArray && ((SwiftArray<?>) o).a.equals(a); }
    @Override public int hashCode() { return a.hashCode(); }
    @Override public String toString() { final StringBuilder b = new StringBuilder("["); for (final E e : a) b.append(b.length() > 1 ? ", " : "").append(Rt.debug(e)); return b.append(']').toString(); }
}
