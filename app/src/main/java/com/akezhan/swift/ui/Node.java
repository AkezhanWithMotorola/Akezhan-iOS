package com.akezhan.swift.ui;

import com.akezhan.swift.F0;
import com.akezhan.swift.F1;
import com.akezhan.swift.F2;
import com.akezhan.swift.Seq;

import java.util.Arrays;

/** A view, style or colour of the system: what it is and what it was given. Whoever draws it knows the rest. */
public final class Node implements View {
    public final String kind;
    public final Object[] args;
    /** What a modifier changes. */
    public final View of;

    private Node(String kind, View of, Object[] args) { this.kind = kind; this.of = of; this.args = args == null ? new Object[] {null} : args; } // a lone null is an argument, too
    public static Node of(String kind, Object... args) { return new Node(kind, null, args); }
    public static Node mod(View of, String kind, Object... args) { return new Node(kind, of, args); }
    public static Node color(String name) { return of("Color", name); }

    /** ForEach over things which know their id. */
    public static <E> Node each(Seq<E> all, Content1<E> f) { return each(all, Node::id, f); }
    public static <E> Node each(Seq<E> all, F1<E, ?> id, Content1<E> f) { return of("ForEach", all, id, f); }
    private static Object id(Object e) {
        if (e instanceof Known) return ((Known) e).getId();
        try { return e.getClass().getMethod("getId").invoke(e); } catch (ReflectiveOperationException x) { throw new IllegalStateException(e.getClass().getSimpleName() + " has no id", x); }
    }
    public interface Known { Object getId(); }

    /** onChange is told the old and the new value or nothing. */
    public static <T> F2<T, T, Void> change(F2<T, T, Void> f) { return f; }
    public static <T> F2<T, T, Void> change(F0<Void> f) { return (a, b) -> f.call(); }

    @SuppressWarnings("unchecked")
    public <T> T arg(int i) { return i < args.length ? (T) args[i] : null; }
    @Override public View getBody() { return this; }
    @Override public boolean equals(Object o) { return o instanceof Node && ((Node) o).kind.equals(kind) && Arrays.equals(((Node) o).args, args) && java.util.Objects.equals(((Node) o).of, of); }
    @Override public int hashCode() { return kind.hashCode() * 31 + Arrays.hashCode(args); }
    @Override public String toString() { return kind; }
}
