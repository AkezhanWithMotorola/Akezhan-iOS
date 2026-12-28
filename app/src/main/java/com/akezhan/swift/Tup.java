package com.akezhan.swift;

import java.util.Arrays;

/** Tuples. They stay as they are: `pair.0 = 1` makes a new one. */
public abstract class Tup {
    abstract Object[] parts();

    @Override public boolean equals(Object o) { return o instanceof Tup && Arrays.equals(parts(), ((Tup) o).parts()); }
    @Override public int hashCode() { return Arrays.hashCode(parts()); }
    @Override public String toString() {
        final StringBuilder b = new StringBuilder("(");
        for (final Object p : parts()) b.append(b.length() > 1 ? ", " : "").append(Rt.debug(p));
        return b.append(')').toString();
    }

    public static final class Two<A, B> extends Tup {
        public final A _0;
        public final B _1;
        public Two(A a, B b) { _0 = a; _1 = b; }
        @Override Object[] parts() { return new Object[] { _0, _1 }; }
    }

    public static final class Three<A, B, C> extends Tup {
        public final A _0;
        public final B _1;
        public final C _2;
        public Three(A a, B b, C c) { _0 = a; _1 = b; _2 = c; }
        @Override Object[] parts() { return new Object[] { _0, _1, _2 }; }
    }

    public static final class Four<A, B, C, D> extends Tup {
        public final A _0;
        public final B _1;
        public final C _2;
        public final D _3;
        public Four(A a, B b, C c, D d) { _0 = a; _1 = b; _2 = c; _3 = d; }
        @Override Object[] parts() { return new Object[] { _0, _1, _2, _3 }; }
    }

    public static final class Five<A, B, C, D, E> extends Tup {
        public final A _0;
        public final B _1;
        public final C _2;
        public final D _3;
        public final E _4;
        public Five(A a, B b, C c, D d, E e) { _0 = a; _1 = b; _2 = c; _3 = d; _4 = e; }
        @Override Object[] parts() { return new Object[] { _0, _1, _2, _3, _4 }; }
    }

    public static final class Six<A, B, C, D, E, F> extends Tup {
        public final A _0;
        public final B _1;
        public final C _2;
        public final D _3;
        public final E _4;
        public final F _5;
        public Six(A a, B b, C c, D d, E e, F f) { _0 = a; _1 = b; _2 = c; _3 = d; _4 = e; _5 = f; }
        @Override Object[] parts() { return new Object[] { _0, _1, _2, _3, _4, _5 }; }
    }
}
