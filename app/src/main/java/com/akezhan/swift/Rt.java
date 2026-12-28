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
        if (o == null) return "nil";
        if (o instanceof Long) return "Int";
        if (o instanceof Integer) return "Int32";
        if (o instanceof Boolean) return "Bool";
        if (o instanceof SwiftArray) return "Array";
        if (o instanceof SwiftDictionary) return "Dictionary";
        if (o instanceof SwiftSet) return "Set";
        final Class<?> c = o.getClass(); // the class of a case lies in its enum
        return c.getSuperclass() != null && c.getSuperclass() == c.getEnclosingClass() ? c.getSuperclass().getSimpleName() : c.getSimpleName();
    }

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
