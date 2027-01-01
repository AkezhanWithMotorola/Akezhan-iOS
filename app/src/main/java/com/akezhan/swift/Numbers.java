package com.akezhan.swift;

import java.util.concurrent.ThreadLocalRandom;

public final class Numbers {
    private Numbers() {}

    /** Int(3.7): the part before the point; a number which is too large stops the program as in Swift. */
    public static long whole(double d) {
        if (!(d > -9.223372036854777E18 && d < 9.223372036854775807E18)) throw new ArithmeticException("Double value cannot be converted to Int because it is infinite, NaN or too large");
        return (long) d;
    }

    public static Long parseInt(String s, long radix) {
        if (s.isEmpty() || s.equals("+") || s.equals("-")) return null;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) > 127) return null;
        try { return Long.parseLong(s, (int) radix); } catch (NumberFormatException e) { return null; }
    }

    public static Double parseDouble(String s) {
        if (s.isEmpty() || s.charAt(0) <= ' ' || s.charAt(s.length() - 1) <= ' ' || "dDfF".indexOf(s.charAt(s.length() - 1)) >= 0 && !s.startsWith("0x") && !s.endsWith("inf")) return null;
        switch (s) { case "inf": case "+inf": return Double.POSITIVE_INFINITY; case "-inf": return Double.NEGATIVE_INFINITY; case "nan": return Double.NaN; default: }
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return null; }
    }

    /** A half goes away from zero. */
    public static double round(double d) { return d < 0 ? -Math.floor(-d + 0.5 - (frac(-d) < 0.5 && -d + 0.5 == Math.floor(-d + 0.5) ? 0.5 : 0)) : Math.floor(d + 0.5 - (frac(d) < 0.5 && d + 0.5 == Math.floor(d + 0.5) ? 0.5 : 0)); }
    private static double frac(double d) { return d - Math.floor(d); }

    public static double round(double d, String rule) {
        switch (rule) {
            case "up": return Math.ceil(d);
            case "down": return Math.floor(d);
            case "toward": return d < 0 ? Math.ceil(d) : Math.floor(d);
            case "even": return Math.rint(d);
            default: return round(d);
        }
    }

    public static double hypot(double a, double b) { return Math.sqrt(a * a + b * b); }

    @SuppressWarnings("unchecked")
    public static <T> T random(SwiftRange<T> r) {
        final ThreadLocalRandom n = ThreadLocalRandom.current();
        if (r.getLower() instanceof Long) { final long a = (Long) r.getLower(), b = (Long) r.getUpper(); return (T) (Object) (r.isClosed() ? (b == Long.MAX_VALUE ? n.nextLong(a, b) : n.nextLong(a, b + 1)) : n.nextLong(a, b)); }
        final double a = (Double) r.getLower(), b = (Double) r.getUpper();
        return (T) (Object) (a == b ? a : n.nextDouble(a, b));
    }

    // ---- the numbers of other widths: a long which stays within its bounds ----

    private static long within(long v, long least, long most, String kind) { if (v < least || v > most) throw new ArithmeticException("Not enough bits to represent the value " + v + " as " + kind); return v; }
    public static long i8(long v) { return within(v, -128, 127, "Int8"); }
    public static long i16(long v) { return within(v, -32768, 32767, "Int16"); }
    public static long u8(long v) { return within(v, 0, 255, "UInt8"); }
    public static long u16(long v) { return within(v, 0, 65535, "UInt16"); }
    public static long u32(long v) { return within(v, 0, 4294967295L, "UInt32"); }
    public static long wi8(long v) { return (byte) v; }
    public static long wi16(long v) { return (short) v; }
    public static long wu8(long v) { return v & 0xFF; }
    public static long wu16(long v) { return v & 0xFFFF; }
    public static long wu32(long v) { return v & 0xFFFFFFFFL; }

    private static ArithmeticException over() { return new ArithmeticException("Arithmetic overflow"); }
    public static long addU(long a, long b) { final long r = a + b; if (Long.compareUnsigned(r, a) < 0) throw over(); return r; }
    public static long lessU(long a, long b) { if (Long.compareUnsigned(a, b) < 0) throw over(); return a - b; }
    public static long timesU(long a, long b) { if (a != 0 && Long.compareUnsigned(b, Long.divideUnsigned(-1L, a)) > 0) throw over(); return a * b; }
    public static long divU(long a, long b) { return Long.divideUnsigned(a, b); }
    public static long remU(long a, long b) { return Long.remainderUnsigned(a, b); }
    public static long shiftU(long v, long by) { return by >= 64 || by <= -64 ? 0 : by >= 0 ? v << by : v >>> -by; }
    public static long positive(long v) { if (v < 0) throw new ArithmeticException("Negative value or one too large is not representable"); return v; }
    public static double unsigned(long v) { return v >= 0 ? (double) v : ((v >>> 1) | (v & 1)) * 2.0; }
    /** For Any: a Long as long as it says the same. */
    public static Object box(long v) { return v >= 0 ? (Object) v : new java.math.BigInteger(Long.toUnsignedString(v)); }
    public static Object box(Long v) { return v == null ? null : box((long) v); }
    public static long any(Object v) { return v instanceof Double || v instanceof Float ? whole(((Number) v).doubleValue()) : ((Number) v).longValue(); }
    public static long exact(double d) { return whole(d); }

    private static java.math.BigInteger[] ends(String kind) {
        final boolean u = kind.charAt(0) == 'U'; final String n = kind.replaceAll("\\D", ""); final int bits = n.isEmpty() ? 64 : Integer.parseInt(n);
        final java.math.BigInteger one = java.math.BigInteger.ONE;
        return u ? new java.math.BigInteger[] { java.math.BigInteger.ZERO, one.shiftLeft(bits).subtract(one) } : new java.math.BigInteger[] { one.shiftLeft(bits - 1).negate(), one.shiftLeft(bits - 1).subtract(one) };
    }
    private static java.math.BigInteger big(long v, boolean unsigned) { return unsigned ? new java.math.BigInteger(Long.toUnsignedString(v)) : java.math.BigInteger.valueOf(v); }
    private static boolean fits(String kind, java.math.BigInteger v) { final java.math.BigInteger[] e = ends(kind); return v.compareTo(e[0]) >= 0 && v.compareTo(e[1]) <= 0; }
    public static Long exactly(String kind, long v, boolean unsigned) { return fits(kind, big(v, unsigned)) ? v : null; }
    public static Integer exactly32(long v) { return v == (int) v ? (Integer) (int) v : null; }
    public static long clamp(String kind, long v, boolean unsigned) { final java.math.BigInteger[] e = ends(kind); return big(v, unsigned).max(e[0]).min(e[1]).longValue(); }
    public static String str(String kind, long v) { return kind.equals("UInt") || kind.equals("UInt64") ? Long.toUnsignedString(v) : Long.toString(v); }
    public static Long parse(String kind, String s, long radix) {
        if (s.isEmpty() || !s.matches("[+-]?[0-9a-zA-Z]+")) return null;
        try { final java.math.BigInteger v = new java.math.BigInteger(s.startsWith("+") ? s.substring(1) : s, (int) radix); return fits(kind, v) ? v.longValue() : null; } catch (NumberFormatException e) { return null; }
    }
    public static Tup.Two<Long, Boolean> over(String kind, char op, long a, long b) {
        final boolean u = kind.charAt(0) == 'U'; final java.math.BigInteger x = big(a, u), y = big(b, u); final java.math.BigInteger r = op == '+' ? x.add(y) : op == '-' ? x.subtract(y) : x.multiply(y);
        long v = r.longValue(); switch (kind) { case "Int8": v = wi8(v); break; case "Int16": v = wi16(v); break; case "UInt8": v = wu8(v); break; case "UInt16": v = wu16(v); break; case "UInt32": v = wu32(v); break; default: }
        return new Tup.Two<>(v, !fits(kind, r));
    }
    private static long cut(long v, long bits) { return bits == 64 ? v : v & ((1L << bits) - 1); }
    public static long ones(long v, long bits) { return Long.bitCount(cut(v, bits)); }
    public static long leading(long v, long bits) { return Long.numberOfLeadingZeros(cut(v, bits)) - (64 - bits); }
    public static long trailing(long v, long bits) { final long c = cut(v, bits); return c == 0 ? bits : Long.numberOfTrailingZeros(c); }
    public static long swapped(long v, long bits) { return Long.reverseBytes(v) >>> (64 - bits); }

    public static double truncated(double d) { return d < 0 ? Math.ceil(d) : Math.floor(d); }

    // ---- with numbers from a generator of one's own ----

    private static long below(Ref<? extends Dice> g, long n) { return Long.remainderUnsigned(g.value.next(), n); }
    public static long random(SwiftRange<Long> r, Ref<? extends Dice> g) { final long n = r.count(); Rt.check(n != 0, "Can't get random value with an empty range"); return r.getLower() + below(g, n); }
    public static <E> SwiftArray<E> shuffled(Seq<E> all, Ref<? extends Dice> g) { final java.util.ArrayList<E> l = all.list(); for (int i = l.size() - 1; i > 0; i--) java.util.Collections.swap(l, i, (int) below(g, i + 1)); return SwiftArray.wrap(l); }
    public static <E> E one(Seq<E> all, Ref<? extends Dice> g) { final java.util.ArrayList<E> l = all.list(); return l.isEmpty() ? null : l.get((int) below(g, l.size())); }

    /** The upper and the lower half of a product. */
    public static Tup.Two<Long, Long> wide(String kind, long a, long b) {
        final boolean u = kind.charAt(0) == 'U'; final String n = kind.replaceAll("\\D", ""); final int bits = n.isEmpty() ? 64 : Integer.parseInt(n);
        final java.math.BigInteger p = big(a, u).multiply(big(b, u)); final long low = p.longValue();
        return new Tup.Two<>(p.shiftRight(bits).longValue(), bits == 64 ? low : low & ((1L << bits) - 1));
    }
    public static Tup.Two<Long, Long> narrow(String kind, long by, Tup.Two<Long, Long> v) {
        final boolean u = kind.charAt(0) == 'U'; final String n = kind.replaceAll("\\D", ""); final int bits = n.isEmpty() ? 64 : Integer.parseInt(n);
        final java.math.BigInteger[] r = big(v._0, u).shiftLeft(bits).add(big(v._1, true)).divideAndRemainder(big(by, u));
        if (!fits(kind, r[0])) throw over(); return new Tup.Two<>(r[0].longValue(), r[1].longValue());
    }
    public static Tup.Two<Long, Long> pair(String kind, long a, long b) { return kind.equals("UInt") || kind.equals("UInt64") ? new Tup.Two<>(divU(a, b), remU(a, b)) : new Tup.Two<>(a / b, a % b); }
    public static long sign(String kind, long v) { return v == 0 ? 0 : kind.charAt(0) == 'U' ? 1 : Long.signum(v); }

    /** A shift by more than there are bits leaves nothing, one by less than nothing goes the other way. */
    public static long shift(long v, long by) { return by >= 64 ? 0 : by >= 0 ? v << by : by <= -64 ? (v < 0 ? -1 : 0) : v >> -by; }
    public static int shift(int v, int by) { return by >= 32 ? 0 : by >= 0 ? v << by : by <= -32 ? (v < 0 ? -1 : 0) : v >> -by; }
}
