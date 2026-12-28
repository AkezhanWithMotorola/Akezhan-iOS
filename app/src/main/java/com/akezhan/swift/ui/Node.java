package com.akezhan.swift.ui;

import com.akezhan.swift.F0;
import com.akezhan.swift.F1;
import com.akezhan.swift.F2;
import com.akezhan.swift.Seq;
import com.akezhan.swift.SwiftArray;
import com.akezhan.swift.SwiftRange;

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

    // ---- for whoever draws it ----

    public Object any(long i) { return i < args.length ? args[(int) i] : null; }
    public String text(long i) { final Object a = any(i); return a instanceof String ? (String) a : null; }
    public Double number(long i) { final Object a = any(i); return a instanceof Number ? (Double) ((Number) a).doubleValue() : null; }
    public Long whole(long i) { final Object a = any(i); return a instanceof Number ? (Long) ((Number) a).longValue() : null; }
    public boolean flag(long i) { return Boolean.TRUE.equals(any(i)); }
    public Node node(long i) { final Object a = any(i); return a instanceof Node ? (Node) a : null; }
    /** A text is a view, too, and so is what stands in braces. */
    public View view(long i) { final Object a = any(i); return a instanceof String ? of("Text", a) : a instanceof Content0 ? Views.of((Content0) a) : (View) a; }
    public Content0 views(long i) { final Object a = any(i); return a instanceof Content0 ? (Content0) a : null; }
    @SuppressWarnings("unchecked") private <T> T is(long i) { return (T) any(i); }
    public F0<Void> act(long i) { return is(i); }
    public F2<Object, Object, Void> hears(long i) { return is(i); }
    public F1<Boolean, Void> tells(long i) { return is(i); }
    public F1<SwiftArray<Long>, Void> place(long i) { return is(i); }
    public F1<Drag, Void> drags(long i) { return is(i); }
    public Binding<Boolean> bools(long i) { return is(i); }
    public Binding<Double> numbers(long i) { return is(i); }
    public Binding<String> texts(long i) { return is(i); }
    public Binding<Object> anys(long i) { return is(i); }
    public SwiftArray<Node> nodes(long i) { return is(i); }
    public double low(long i) { final SwiftRange<?> r = is(i); return ((Number) r.lowerBound()).doubleValue(); }
    public double high(long i) { final SwiftRange<?> r = is(i); return ((Number) r.upperBound()).doubleValue(); }

    private SwiftArray<Object> all;
    private SwiftArray<Object> all() { if (all == null) { final Seq<Object> s = is(0); all = s instanceof SwiftArray ? (SwiftArray<Object>) s : SwiftArray.from((Iterable<Object>) s); } return all; }
    public long many() { return all().count(); }
    public Object who(long n) { final F1<Object, Object> f = is(1); return f.call(all().get(n)); }
    public SwiftArray<Views.Item> each(long n) { return with(2, all().get(n)); }
    public SwiftArray<Views.Item> with(Object given) { return with(0, given); }
    private SwiftArray<Views.Item> with(int i, Object given) { final Content1<Object> c = is(i); final Views b = new Views(); c.build(b, given); return SwiftArray.from((Iterable<Views.Item>) b.items); }
    /** The same modifier upon another view. */
    public Node again(View v) { return new Node(kind, v, args); }
    /** A ViewModifier around a view. */
    public View dress(View v) { return ((ViewModifier) any(0)).bodyContent(v); }

    @Override public View getBody() { return this; }
    @Override public boolean equals(Object o) { return o instanceof Node && ((Node) o).kind.equals(kind) && Arrays.equals(((Node) o).args, args) && java.util.Objects.equals(((Node) o).of, of); }
    @Override public int hashCode() { return kind.hashCode() * 31 + Arrays.hashCode(args); }
    @Override public String toString() { return kind; }
}
