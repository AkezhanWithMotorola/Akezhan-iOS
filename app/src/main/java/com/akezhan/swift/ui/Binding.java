package com.akezhan.swift.ui;

import com.akezhan.swift.F0;
import com.akezhan.swift.F1;

import java.util.function.Consumer;

/** A way to a value which lies elsewhere. */
public final class Binding<T> {
    private final F0<T> get; private final Consumer<T> set;
    private Binding(F0<T> get, Consumer<T> set) { this.get = get; this.set = set; }
    public static <T> Binding<T> of(F0<T> get, Consumer<T> set) { return new Binding<>(get, set); }
    /** Binding(get:set:) with two closures of Swift. */
    public static <T> Binding<T> both(F0<T> get, F1<T, Void> set) { return new Binding<>(get, set::call); }
    public T get() { return get.call(); }
    public void set(T v) { set.accept(v); }
}
