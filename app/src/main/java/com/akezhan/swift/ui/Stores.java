package com.akezhan.swift.ui;

/** @AppStorage: what stays when the app is closed. The app says where. */
public final class Stores {
    private Stores() {}
    public interface Shelf { Object read(String key); void write(String key, Object v); }
    public static volatile Shelf shelf;

    @SuppressWarnings("unchecked")
    public static <T> State<T> state(String key, T first) {
        final Shelf s = shelf; final Object old = s == null ? null : s.read(key);
        final State<T> inner = State.of(old != null && (first == null || first.getClass().isInstance(old)) ? (T) old : first);
        return new State<T>() {
            @Override public T get() { return inner.get(); }
            @Override public void set(T v) { inner.set(v); if (shelf != null) shelf.write(key, v); }
        };
    }
}
