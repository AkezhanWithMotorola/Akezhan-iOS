package com.akezhan.swift;

import java.util.Iterator;

/** AnyIterator: gives one after the other and can be gone through itself. */
public final class Steps<E> extends Seq<E> implements Walker<E> {
    private final Walker<E> of;
    public Steps(Walker<E> of) { this.of = of; }
    public static <E> Steps<E> of(Iterable<E> all) { final Iterator<E> i = all.iterator(); return new Steps<>(() -> i.hasNext() ? i.next() : null); }
    @Override public E next() { return of.next(); }
    @Override public Iterator<E> iterator() { return Rt.walk(this); }
}
