package com.akezhan.swift;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Dictionary of Swift. It keeps the order in which keys came; Swift promises none. */
public final class SwiftDictionary<K, V> extends Seq<Tup.Two<K, V>> implements Value<SwiftDictionary<K, V>> {
    private LinkedHashMap<K, V> a;
    private boolean shared;

    public SwiftDictionary() { a = new LinkedHashMap<>(); }
    private SwiftDictionary(LinkedHashMap<K, V> a, boolean shared) { this.a = a; this.shared = shared; }
    public SwiftDictionary<K, V> with(K k, V v) { a.put(k, v); return this; }
    public static <K, V> SwiftDictionary<K, V> unique(Seq<Tup.Two<K, V>> all) { final SwiftDictionary<K, V> d = new SwiftDictionary<>(); for (final Tup.Two<K, V> t : all) { Rt.check(!d.a.containsKey(t._0), "Duplicate values for key: '" + t._0 + "'"); d.a.put(t._0, t._1); } return d; }
    public static <K, V> SwiftDictionary<K, V> unique(Seq<Tup.Two<K, V>> all, F2<V, V, V> f) { final SwiftDictionary<K, V> d = new SwiftDictionary<>(); for (final Tup.Two<K, V> t : all) d.a.put(t._0, d.a.containsKey(t._0) ? f.call(d.a.get(t._0), t._1) : t._1); return d; }
    public static <K, E> SwiftDictionary<K, SwiftArray<E>> grouping(Seq<E> all, F1<E, K> by) { final SwiftDictionary<K, SwiftArray<E>> d = new SwiftDictionary<>(); for (final E e : all) d.a.computeIfAbsent(by.call(e), k -> new SwiftArray<>()).append(e); return d; }

    @Override public SwiftDictionary<K, V> copy() { shared = true; return new SwiftDictionary<>(a, true); }
    private LinkedHashMap<K, V> mine() { if (shared) { a = new LinkedHashMap<>(a); shared = false; } return a; }
    @Override public long count() { return a.size(); }
    @Override int hint() { return a.size(); }
    @Override public Iterator<Tup.Two<K, V>> iterator() {
        shared = true;
        final Iterator<Map.Entry<K, V>> i = a.entrySet().iterator();
        return new Iterator<Tup.Two<K, V>>() {
            @Override public boolean hasNext() { return i.hasNext(); }
            @Override public Tup.Two<K, V> next() { final Map.Entry<K, V> e = i.next(); return new Tup.Two<>(e.getKey(), e.getValue()); }
        };
    }

    public SwiftArray<K> keys() { return SwiftArray.from(a.keySet()); }
    public SwiftArray<V> values() { return SwiftArray.from(a.values()); }
    public V get(K k) { return a.get(k); }
    public V get(K k, V otherwise) { final V v = a.get(k); return v == null ? otherwise : v; }
    // an index is the place in the order; Swift has something quicker behind it, but nobody goes through a large one this way
    public Tup.Two<K, V> at(long i) { long n = 0; for (final Map.Entry<K, V> e : a.entrySet()) if (n++ == i) return new Tup.Two<>(e.getKey(), e.getValue()); throw new IndexOutOfBoundsException("Index out of range"); }
    public Long indexOf(K k) { long n = 0; for (final K x : a.keySet()) { if (Rt.eq(x, k)) return n; n++; } return null; }
    public Long firstIndexWhere(F1<Tup.Two<K, V>, Boolean> f) { long n = 0; for (final Tup.Two<K, V> t : this) { if (f.call(t)) return n; n++; } return null; }
    public Tup.Two<K, V> removeAt(long i) { final Tup.Two<K, V> t = at(i); mine().remove(t._0); return t; }
    public Tup.Two<K, V> popFirst() { return a.isEmpty() ? null : removeAt(0); }
    public void mergePairs(Seq<Tup.Two<K, V>> o, F2<V, V, V> f) { final LinkedHashMap<K, V> m = mine(); for (final Tup.Two<K, V> e : o) m.put(e._0, m.containsKey(e._0) ? f.call(m.get(e._0), e._1) : e._1); }
    /** nil takes the key away. */
    public void set(K k, V v) { if (v == null) mine().remove(k); else mine().put(k, v); }
    public V updateValueForKey(V v, K k) { return mine().put(k, v); }
    public V removeValueForKey(K k) { return mine().remove(k); }
    public void removeAll() { a = new LinkedHashMap<>(); shared = false; }
    public void mergeUniquingKeysWith(SwiftDictionary<K, V> o, F2<V, V, V> f) { final LinkedHashMap<K, V> m = mine(); for (final Map.Entry<K, V> e : new LinkedHashMap<>(o.a).entrySet()) m.put(e.getKey(), m.containsKey(e.getKey()) ? f.call(m.get(e.getKey()), e.getValue()) : e.getValue()); }
    public SwiftDictionary<K, V> mergingUniquingKeysWith(SwiftDictionary<K, V> o, F2<V, V, V> f) { final SwiftDictionary<K, V> d = copy(); d.mergeUniquingKeysWith(o, f); return d; }
    public <R> SwiftDictionary<K, R> mapValues(F1<V, R> f) { final SwiftDictionary<K, R> d = new SwiftDictionary<>(); for (final Map.Entry<K, V> e : a.entrySet()) d.a.put(e.getKey(), f.call(e.getValue())); return d; }
    public <R> SwiftDictionary<K, R> compactMapValues(F1<V, R> f) { final SwiftDictionary<K, R> d = new SwiftDictionary<>(); for (final Map.Entry<K, V> e : a.entrySet()) { final R r = f.call(e.getValue()); if (r != null) d.a.put(e.getKey(), r); } return d; }
    public SwiftDictionary<K, V> filterPairs(F1<Tup.Two<K, V>, Boolean> f) { final SwiftDictionary<K, V> d = new SwiftDictionary<>(); for (final Tup.Two<K, V> t : this) if (f.call(t)) d.a.put(t._0, t._1); return d; }

    @Override public boolean equals(Object o) { return o instanceof SwiftDictionary && ((SwiftDictionary<?, ?>) o).a.equals(a); }
    @Override public int hashCode() { return a.hashCode(); }
    @Override public String toString() { if (a.isEmpty()) return "[:]"; final StringBuilder b = new StringBuilder("["); for (final Map.Entry<K, V> e : a.entrySet()) b.append(b.length() > 1 ? ", " : "").append(Rt.debug(e.getKey())).append(": ").append(Rt.debug(e.getValue())); return b.append(']').toString(); }
}
