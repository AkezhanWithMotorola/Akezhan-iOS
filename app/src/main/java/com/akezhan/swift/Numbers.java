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

    /** A shift by more than there are bits leaves nothing, one by less than nothing goes the other way. */
    public static long shift(long v, long by) { return by >= 64 ? 0 : by >= 0 ? v << by : by <= -64 ? (v < 0 ? -1 : 0) : v >> -by; }
    public static int shift(int v, int by) { return by >= 32 ? 0 : by >= 0 ? v << by : by <= -32 ? (v < 0 ? -1 : 0) : v >> -by; }
}
