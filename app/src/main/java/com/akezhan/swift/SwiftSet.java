package com.akezhan.swift;

import java.util.Iterator;
import java.util.LinkedHashSet;

/** Set of Swift. It keeps the order in which things came; Swift promises none. */
public final class SwiftSet<E> extends Seq<E> implements Value<SwiftSet<E>> {
    private LinkedHashSet<E> a;
    private boolean shared;

    public SwiftSet() { a = new LinkedHashSet<>(); }
    private SwiftSet(LinkedHashSet<E> a, boolean shared) { this.a = a; this.shared = shared; }
    @SafeVarargs
    public static <E> SwiftSet<E> of(E... all) { final LinkedHashSet<E> l = new LinkedHashSet<>(); java.util.Collections.addAll(l, all); return new SwiftSet<>(l, false); }
    public static <E> SwiftSet<E> from(Seq<E> all) { return new SwiftSet<>(new LinkedHashSet<>(all.list()), false); }

    @Override public SwiftSet<E> copy() { shared = true; return new SwiftSet<>(a, true); }
    private LinkedHashSet<E> mine() { if (shared) { a = new LinkedHashSet<>(a); shared = false; } return a; }
    @Override public long count() { return a.size(); }
    @Override int hint() { return a.size(); }
    @Override public Iterator<E> iterator() { shared = true; return a.iterator(); }
    @Override public boolean contains(E e) { return a.contains(e); }

    public Tup.Two<Boolean, E> insert(E e) { final boolean is = a.contains(e); if (!is) mine().add(e); return new Tup.Two<>(!is, e); }
    public E updateWith(E e) { final E old = remove(e); mine().add(e); return old; }
    public E popFirst() { return a.isEmpty() ? null : remove(a.iterator().next()); }
    public void formIntersection(Seq<E> o) { mine().retainAll(new LinkedHashSet<>(o.list())); }
    public E remove(E e) { return a.contains(e) && mine().remove(e) ? e : null; }
    public void removeAll() { a = new LinkedHashSet<>(); shared = false; }
    public void formUnion(Seq<E> o) { mine().addAll(o.list()); }
    public void subtract(Seq<E> o) { mine().removeAll(new LinkedHashSet<>(o.list())); }
    public SwiftSet<E> union(Seq<E> o) { final SwiftSet<E> s = copy(); s.formUnion(o); return s; }
    public SwiftSet<E> intersection(Seq<E> o) { final LinkedHashSet<E> l = new LinkedHashSet<>(a); l.retainAll(new LinkedHashSet<>(o.list())); return new SwiftSet<>(l, false); }
    public SwiftSet<E> subtracting(Seq<E> o) { final SwiftSet<E> s = copy(); s.subtract(o); return s; }
    public SwiftSet<E> symmetricDifference(Seq<E> o) { final SwiftSet<E> x = from(o); return subtracting(x).union(x.subtracting(this)); }
    public boolean isSubsetOf(Seq<E> o) { return as(o).containsAll(a); }
    private static <E> java.util.Set<E> as(Seq<E> o) { return o instanceof SwiftSet ? ((SwiftSet<E>) o).a : new LinkedHashSet<>(o.list()); }
    public boolean isSupersetOf(Seq<E> o) { return a.containsAll(as(o)); }
    public boolean isDisjointWith(Seq<E> o) { return java.util.Collections.disjoint(a, as(o)); }

    @Override public boolean equals(Object o) { return o instanceof SwiftSet && ((SwiftSet<?>) o).a.equals(a); }
    @Override public int hashCode() { return a.hashCode(); }
    @Override public String toString() { return SwiftArray.from(this).toString(); }
}
