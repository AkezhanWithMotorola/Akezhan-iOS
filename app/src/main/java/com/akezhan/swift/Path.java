package com.akezhan.swift;

/** A key path which reads and writes; a struct lies in a box while it is changed. */
public final class Path<R, V> implements F1<R, V> {
    private final F1<R, V> get;
    private final F2<Ref<R>, V, Void> set;
    public Path(F1<R, V> get, F2<Ref<R>, V, Void> set) { this.get = get; this.set = set; }
    @Override public V call(R r) { return get.call(r); }
    public void set(Ref<R> r, V v) { set.call(r, v); }
}
