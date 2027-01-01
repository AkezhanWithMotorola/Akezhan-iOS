package com.akezhan.swift;

import java.math.BigDecimal;
import java.util.function.Consumer;

/** What the translated code needs everywhere. */
public final class Rt {
    private Rt() {}
    public static final Object[] NONE = {};
    /** Where print writes; the app sends it to the log. */
    public static volatile Consumer<String> out = System.out::print;

    // ---- text ----

    public static String str(Object o) {
        if (o == null) return "nil";
        if (o instanceof Double || o instanceof Float) return real(((Number) o).doubleValue(), o.toString());
        if (o instanceof Class) return name((Class<?>) o);
        if (o instanceof java.util.UUID) return o.toString().toUpperCase(java.util.Locale.ROOT);
        return o.toString();
    }

    /** As Swift shows it within a list: texts in quotes. */
    public static String debug(Object o) {
        if (o instanceof String) return '"' + ((String) o).replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + '"';
        return str(o);
    }

    public static String debugOptional(Object o) { return o == null ? "nil" : "Optional(" + debug(o) + ")"; }

    /** An optional which becomes Any keeps saying that it is one. */
    public static Object optional(Object o) { return o == null ? "nil" : new Optional(o); }

    static final class Optional {
        final Object of;
        Optional(Object of) { this.of = of; }
        @Override public String toString() { return "Optional(" + debug(of) + ")"; }
        @Override public boolean equals(Object o) { return o instanceof Optional && ((Optional) o).of.equals(of); }
        @Override public int hashCode() { return of.hashCode(); }
    }

    private static String real(double d, String s) {
        if (Double.isNaN(d)) return "nan";
        if (Double.isInfinite(d)) return d > 0 ? "inf" : "-inf";
        if (d == 0) return 1 / d < 0 ? "-0.0" : "0.0";
        final double a = Math.abs(d);
        final BigDecimal b = new BigDecimal(s).stripTrailingZeros();
        if (a >= 1e-4 && a < 9007199254740992.0) { final String p = b.toPlainString(); return p.indexOf('.') < 0 ? p + ".0" : p; }
        final String digits = b.unscaledValue().abs().toString();
        final int e = digits.length() - 1 - b.scale();
        return (d < 0 ? "-" : "") + digits.charAt(0) + (digits.length() > 1 ? "." + digits.substring(1) : "") + "e" + (e < 0 ? "-" : "+") + (Math.abs(e) < 10 ? "0" : "") + Math.abs(e);
    }

    public static void print(SwiftArray<Object> all, String between, String end) {
        final StringBuilder b = new StringBuilder();
        boolean first = true;
        for (final Object o : all) { if (!first) b.append(between); first = false; b.append(str(o)); }
        out.accept(b.append(end).toString());
    }

    // ---- values ----

    @SuppressWarnings("unchecked")
    public static <T> T copy(T v) { return v instanceof Value ? ((Value<T>) v).copy() : v; }
    @SuppressWarnings("unchecked")
    public static <T> T cast(Object o) { return (T) o; }

    /** `as?`: null when it is something else. */
    public static <T> T as(Object o, Class<T> to) {
        final Object x = o instanceof Optional ? ((Optional) o).of : o;
        return to.isInstance(x) ? to.cast(x) : null;
    }

    /** The same for a protocol which numbers and strings have, too. */
    public static Object as(Object o, java.util.function.Predicate<Object> to) { final Object x = o instanceof Optional ? ((Optional) o).of : o; return to.test(x) ? x : null; }
    public static Object must(Object o, java.util.function.Predicate<Object> to) { final Object x = as(o, to); if (x == null) throw new ClassCastException("Could not cast " + kind(o)); return x; }

    public static long hash(Object o) { return o == null ? 0 : o.hashCode(); }

    public static <T> T must(Object o, Class<T> to) {
        final T t = as(o, to);
        if (t == null) throw new ClassCastException("Could not cast " + kind(o) + " to " + to.getSimpleName());
        return t;
    }

    public static <T> T force(T v) {
        if (v == null) throw new IllegalStateException("Unexpectedly found nil while unwrapping an Optional value");
        return v;
    }

    public static boolean eq(Object a, Object b) { return a == null ? b == null : a.equals(b) && !(a instanceof Double && ((Double) a).isNaN()); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static int compare(Object a, Object b) {
        if (a instanceof Ordered) return ((Ordered) a).isLess(b) ? -1 : ((Ordered) b).isLess(a) ? 1 : 0;
        if (a instanceof Tup) { final Object[] x = ((Tup) a).parts(), y = ((Tup) b).parts(); for (int i = 0; i < x.length; i++) { final int c = compare(x[i], y[i]); if (c != 0) return c; } return 0; }
        if (a instanceof String) return Str.compare((String) a, (String) b);
        return ((Comparable) a).compareTo(b);
    }

    public static <T> T min(T a, T b) { return compare(b, a) < 0 ? b : a; }
    public static <T> T max(T a, T b) { return compare(b, a) >= 0 ? b : a; }

    @SuppressWarnings("unchecked")
    public static <T> T sum(String op, T a, T b) {
        final char c = op.charAt(0);
        if (a instanceof Long) { final long x = (Long) a, y = (Long) b; return (T) (Object) (c == '+' ? Math.addExact(x, y) : c == '-' ? Math.subtractExact(x, y) : Math.multiplyExact(x, y)); }
        if (a instanceof Integer) { final int x = (Integer) a, y = (Integer) b; return (T) (Object) (c == '+' ? Math.addExact(x, y) : c == '-' ? Math.subtractExact(x, y) : Math.multiplyExact(x, y)); }
        if (a instanceof Float) { final float x = (Float) a, y = (Float) b; return (T) (Object) (c == '+' ? x + y : c == '-' ? x - y : x * y); }
        final double x = (Double) a, y = (Double) b;
        return (T) (Object) (c == '+' ? x + y : c == '-' ? x - y : x * y);
    }

    public static <T> void swap(Ref<T> a, Ref<T> b) { final T t = a.value; a.value = b.value; b.value = t; }
    public static Boolean parseBool(String s) { return s.equals("true") ? Boolean.TRUE : s.equals("false") ? Boolean.FALSE : null; }
    public static void flip(Ref<Boolean> b) { b.value = !b.value; }
    public static boolean chance() { return Math.random() < 0.5; }
    public static void ignore(Object o) { }

    public static String kind(Object o) {
        return o == null ? "nil" : o instanceof Class ? name((Class<?>) o) + ".Type" : name(o.getClass());
    }

    private static String name(Class<?> c) {
        if (c == Long.class || c == long.class) return "Int";
        if (c == Integer.class || c == int.class) return "Int32";
        if (c == boolean.class) return "Bool";
        if (c == SwiftArray.class) return "Array";
        if (c == SwiftDictionary.class) return "Dictionary";
        if (c == SwiftSet.class) return "Set";
        // the class of a case lies in its enum
        return c.getSuperclass() != null && c.getSuperclass() == c.getEnclosingClass() ? c.getSuperclass().getSimpleName() : c.getSimpleName();
    }

    // ---- types which are only known now ----

    /** Calls the static method [name] of a class: `T.make()` within a function which is given T. */
    public static <R> R statics(Class<?> on, String name, Object... args) {
        java.lang.reflect.Method best = null;
        for (Class<?> c = on; c != null && best == null; c = c.getSuperclass()) for (final java.lang.reflect.Method m : c.getDeclaredMethods()) {
            if (!java.lang.reflect.Modifier.isStatic(m.getModifiers()) || m.getParameterCount() != args.length || !(m.getName().equals(name) || m.getName().equals(name + "$" + c.getSimpleName()))) continue;
            boolean fits = true; final Class<?>[] p = m.getParameterTypes();
            for (int i = 0; i < p.length; i++) if (args[i] != null && !p[i].isPrimitive() && !p[i].isInstance(args[i])) fits = false;
            if (fits) { best = m; break; }
        }
        if (best == null) throw new IllegalStateException(name(on) + " has no " + name);
        try { best.setAccessible(true); return cast(best.invoke(null, args)); }
        catch (java.lang.reflect.InvocationTargetException e) { if (e.getTargetException() instanceof RuntimeException) throw (RuntimeException) e.getTargetException(); if (e.getTargetException() instanceof Error) throw (Error) e.getTargetException(); throw new IllegalStateException(e.getTargetException()); }
        catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    // ---- one after the other ----

    public static <E> java.util.Iterator<E> walk(Walker<E> w) {
        return new java.util.Iterator<E>() {
            private E next; private boolean read;
            @Override public boolean hasNext() { if (!read) { next = w.next(); read = true; } return next != null; }
            @Override public E next() { if (!hasNext()) throw new java.util.NoSuchElementException(); read = false; return next; }
        };
    }
    public static <E> Steps<E> steps(Iterable<E> all) { return Steps.of(all); }
    public static <E> Steps<E> steps(Walker<E> w) { return w instanceof Steps ? (Steps<E>) w : new Steps<>(w); }
    public static <E> Steps<E> steps(Steps<E> w) { return w; }
    public static <E> Steps<E> walker(F0<E> f) { return new Steps<>(f::call); }
    public static <E> SwiftArray<E> joined(Seq<? extends Seq<E>> all) { final java.util.ArrayList<E> l = new java.util.ArrayList<>(); for (final Seq<E> s : all) for (final E e : s) l.add(e); return SwiftArray.wrap(l); }
    public static <E> SwiftArray<E> joined(Seq<? extends Seq<E>> all, Seq<E> between) { final java.util.ArrayList<E> l = new java.util.ArrayList<>(); boolean first = true; for (final Seq<E> s : all) { if (!first) for (final E e : between) l.add(e); first = false; for (final E e : s) l.add(e); } return SwiftArray.wrap(l); }
    public static <E> Seq<E> series(E first, F1<E, E> next) {
        return new Seq<E>() { @Override public java.util.Iterator<E> iterator() { final Ref<E> r = new Ref<>(first); return walk(() -> { final E e = r.value; if (e != null) r.value = next.call(e); return e; }); } };
    }

    public static void printTo(SwiftArray<Object> all, Ref<String> to) { final StringBuilder b = new StringBuilder(); for (final Object o : all) b.append(b.length() > 0 ? " " : "").append(str(o)); to.value += b.append('\n'); }

    // ---- the end ----

    public static RuntimeException fatal(String why) { return new IllegalStateException("Fatal error: " + why); }
    public static <T> T never(RuntimeException e) { throw e; }
    public static RuntimeException unreachable() { return new IllegalStateException("Fatal error: no case fits"); }
    public static void check(boolean ok, String why) { if (!ok) throw new IllegalStateException("Fatal error: " + why); }

    // ---- Task ----

    /** A Task runs on a thread of its own; `await` in it simply waits. */
    public static final class Job {
        private final Thread t;
        private Job(F0<Void> f) { t = new Thread(() -> { try { f.call(); } catch (SwiftError e) { if (e.value != STOPPED) throw e; } }, "swift-task"); t.setDaemon(true); }
        public void cancel() { t.interrupt(); }
    }
    private static final Object STOPPED = "CancellationError()";
    public static Job job(F0<Void> f) { final Job j = new Job(f); j.t.start(); return j; }
    public static void sleep(double seconds) { try { Thread.sleep((long) (seconds * 1000)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw SwiftError.of(STOPPED); } }
    public static boolean stopped() { return Thread.currentThread().isInterrupted(); }
}
