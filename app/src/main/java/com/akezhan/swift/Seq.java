package com.akezhan.swift;

import java.util.ArrayList;
import java.util.Collections;

/** What can be gone through: a list, a set, a dictionary, a range. */
public abstract class Seq<E> implements Iterable<E> {
    public long count() { long n = 0; for (final E ignored : this) n++; return n; }
    /** How many there will be, as far as that is known without going through all of them. */
    int hint() { return 10; }
    public boolean isEmpty() { return !iterator().hasNext(); }
    public E first() { for (final E e : this) return e; return null; }

    ArrayList<E> list() { final ArrayList<E> l = new ArrayList<>(hint()); for (final E e : this) l.add(e); return l; }

    public <R> SwiftArray<R> map(F1<E, R> f) { final ArrayList<R> l = new ArrayList<>(hint()); for (final E e : this) l.add(f.call(e)); return SwiftArray.wrap(l); }
    public <R> SwiftArray<R> compactMap(F1<E, R> f) { final ArrayList<R> l = new ArrayList<>(); for (final E e : this) { final R r = f.call(e); if (r != null) l.add(r); } return SwiftArray.wrap(l); }
    public <R> SwiftArray<R> flatMap(F1<E, ? extends Seq<R>> f) { final ArrayList<R> l = new ArrayList<>(); for (final E e : this) for (final R r : f.call(e)) l.add(r); return SwiftArray.wrap(l); }
    public SwiftArray<E> filter(F1<E, Boolean> f) { final ArrayList<E> l = new ArrayList<>(); for (final E e : this) if (f.call(e)) l.add(e); return SwiftArray.wrap(l); }
    public void forEach(F1<E, Void> f) { for (final E e : this) f.call(e); }
    public <R> R reduce(R first, F2<R, E, R> f) { R r = first; for (final E e : this) r = f.call(r, e); return r; }
    public <R> R reduceInto(R first, F2<Ref<R>, E, Void> f) { final Ref<R> r = new Ref<>(Rt.copy(first)); for (final E e : this) f.call(r, e); return r.value; }
    public boolean contains(E x) { for (final E e : this) if (Rt.eq(e, x)) return true; return false; }
    public boolean containsWhere(F1<E, Boolean> f) { for (final E e : this) if (f.call(e)) return true; return false; }
    public boolean allSatisfy(F1<E, Boolean> f) { for (final E e : this) if (!f.call(e)) return false; return true; }
    public E firstWhere(F1<E, Boolean> f) { for (final E e : this) if (f.call(e)) return e; return null; }
    public long countWhere(F1<E, Boolean> f) { long n = 0; for (final E e : this) if (f.call(e)) n++; return n; }
    public SwiftArray<E> sorted() { final ArrayList<E> l = list(); l.sort(Rt::compare); return SwiftArray.wrap(l); }
    public SwiftArray<E> sortedBy(F2<E, E, Boolean> less) { final ArrayList<E> l = list(); l.sort((a, b) -> less.call(a, b) ? -1 : less.call(b, a) ? 1 : 0); return SwiftArray.wrap(l); }
    public E min() { return minBy((a, b) -> Rt.compare(a, b) < 0); }
    public E max() { return maxBy((a, b) -> Rt.compare(a, b) < 0); }
    public E minBy(F2<E, E, Boolean> less) { E m = null; for (final E e : this) if (m == null || less.call(e, m)) m = e; return m; }
    public E maxBy(F2<E, E, Boolean> less) { E m = null; for (final E e : this) if (m == null || !less.call(e, m)) m = e; return m; }
    public SwiftArray<Tup.Two<Long, E>> enumerated() { final ArrayList<Tup.Two<Long, E>> l = new ArrayList<>(); long i = 0; for (final E e : this) l.add(new Tup.Two<>(i++, e)); return SwiftArray.wrap(l); }
    public SwiftArray<E> reversed() { final ArrayList<E> l = list(); Collections.reverse(l); return SwiftArray.wrap(l); }
    public SwiftArray<E> shuffled() { final ArrayList<E> l = list(); Collections.shuffle(l); return SwiftArray.wrap(l); }
    public E randomElement() { final long n = count(); if (n == 0) return null; long i = (long) (Math.random() * n); for (final E e : this) if (i-- == 0) return e; return null; }
    public boolean elementsEqual(Seq<E> o) { return list().equals(o.list()); }

    /** A slice keeps the places which its parts had. */
    private SwiftArray<E> cut(long a, long b) { final SwiftArray<E> s = this instanceof SwiftArray ? (SwiftArray<E>) this : SwiftArray.from(this); return s.part(a, b); }
    public SwiftArray<E> prefix(long n) {
        if (this instanceof SwiftArray) return cut(0, Math.min(n, count()));
        final ArrayList<E> l = new ArrayList<>(); if (n > 0) for (final E e : this) { l.add(e); if (l.size() >= n) break; } // what has no end is not gone through
        return SwiftArray.wrap(l);
    }
    public boolean lexicographic(Seq<E> o) { final java.util.Iterator<E> i = iterator(), j = o.iterator(); while (i.hasNext()) { if (!j.hasNext()) return false; final int c = Rt.compare(i.next(), j.next()); if (c != 0) return c < 0; } return j.hasNext(); }
    public boolean starts(Seq<E> o, F2<E, E, Boolean> f) { final java.util.Iterator<E> i = iterator(); for (final E e : o) if (!i.hasNext() || !f.call(i.next(), e)) return false; return true; }
    public <R> boolean elementsEqualBy(Seq<R> o, F2<E, R, Boolean> f) { final java.util.Iterator<E> i = iterator(); final java.util.Iterator<R> j = o.iterator(); while (i.hasNext() && j.hasNext()) if (!f.call(i.next(), j.next())) return false; return !i.hasNext() && !j.hasNext(); }
    public boolean startsWith(Seq<E> o) { final java.util.Iterator<E> i = iterator(); for (final E e : o) if (!i.hasNext() || !Rt.eq(i.next(), e)) return false; return true; }
    public SwiftArray<E> suffix(long n) { final long c = count(); return cut(Math.max(0, c - n), c); }
    public SwiftArray<E> dropFirst(long n) { final long c = count(); return cut(Math.min(n, c), c); }
    public SwiftArray<E> dropLast(long n) { return cut(0, Math.max(0, count() - n)); }
    public SwiftArray<E> prefixWhile(F1<E, Boolean> f) { final ArrayList<E> l = new ArrayList<>(); for (final E e : this) { if (!f.call(e)) break; l.add(e); } return SwiftArray.wrap(l); }
    public SwiftArray<E> dropWhile(F1<E, Boolean> f) { long n = 0; for (final E e : this) { if (!f.call(e)) break; n++; } return cut(n, count()); }
}
