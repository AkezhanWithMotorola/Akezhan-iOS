package com.akezhan.swift.ui;

import com.akezhan.swift.F0;

/** A value which is watched: whoever has read it is drawn anew when it changes. */
public class State<T> {
    /** Where the value lies. The app puts snapshot state of Compose here; without it a plain field does. */
    public interface Box<T> { T get(); void set(T v); }
    public interface Maker { <T> Box<T> make(T first); }
    public static volatile Maker maker = new Maker() {
        @Override public <T> Box<T> make(T first) { return new Box<T>() { private volatile T v = first; @Override public T get() { return v; } @Override public void set(T n) { v = n; } }; }
    };

    private Box<T> box;
    private F0<T> later;

    protected State() { }
    public static <T> State<T> of(T first) { final State<T> s = new State<>(); s.box = maker.make(first); return s; }
    /** @StateObject: made once, when it is first asked for. */
    public static <T> State<T> later(F0<T> f) { final State<T> s = new State<>(); s.later = f; return s; }

    private synchronized Box<T> box() { if (box == null) { box = maker.make(later.call()); later = null; } return box; }
    public T get() { return box().get(); }
    public void set(T v) { box().set(v); }
    public Binding<T> binding() { return Binding.of(this::get, v -> set(v)); }
}
