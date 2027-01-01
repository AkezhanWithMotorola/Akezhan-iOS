package com.akezhan.swift;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Locale;

/** Strings as Swift sees them: a row of letters, each of which may be several chars of Java. An index counts chars. */
public final class Str {
    private Str() {}

    private static boolean plain(String s) {
        for (int i = 0; i < s.length(); i++) { final char c = s.charAt(i); if (c >= 0x300 || c == '\r') return isPlain(s, i); }
        return true;
    }
    /** Cyrillic, Greek and most other letters are one char each, too; marks, emoji and joiners are not. */
    private static boolean isPlain(String s, int from) {
        for (int i = from; i < s.length(); i++) {
            final char c = s.charAt(i);
            if (c < 0x300 && c != '\r') continue;
            if (c >= 0x400 && c <= 0x52F && !(c >= 0x483 && c <= 0x489)) continue;
            if (c >= 0x2010 && c <= 0x2027) continue;
            return false;
        }
        return true;
    }

    private static final int JOINER = 0x200D;

    /** Where the letter which starts at [i] ends. */
    private static int end(String s, int i, BreakIterator it) {
        int e = it.following(i);
        if (e == BreakIterator.DONE) return s.length();
        // older systems take families, skin colours and flags apart
        while (e < s.length()) {
            final int next = s.codePointAt(e), last = s.codePointBefore(e);
            final boolean goes = next == JOINER || (last == JOINER && next > 0x2000) || (next >= 0x1F3FB && next <= 0x1F3FF) || next == 0xFE0F || next == 0x20E3 || (next >= 0xE0020 && next <= 0xE007F)
                || (flag(next) && flag(last) && s.codePointCount(i, e) == 1);
            if (!goes) break;
            e += Character.charCount(next);
        }
        return e;
    }
    private static boolean flag(int c) { return c >= 0x1F1E6 && c <= 0x1F1FF; }

    private static ArrayList<String> split(String s) {
        final ArrayList<String> all = new ArrayList<>(s.length());
        if (plain(s)) { for (int i = 0; i < s.length(); i++) all.add(String.valueOf(s.charAt(i))); return all; }
        final BreakIterator it = BreakIterator.getCharacterInstance(Locale.ROOT); it.setText(s);
        for (int i = 0; i < s.length(); ) { final int e = end(s, i, it); all.add(s.substring(i, e)); i = e; }
        return all;
    }

    public static SwiftArray<String> letters(String s) { return SwiftArray.wrap(split(s)); }
    public static long count(String s) { return plain(s) ? s.length() : split(s).size(); }
    public static String first(String s) { return s.isEmpty() ? null : plain(s) ? s.substring(0, 1) : split(s).get(0); }
    public static String last(String s) { if (s.isEmpty()) return null; if (plain(s)) return s.substring(s.length() - 1); final ArrayList<String> l = split(s); return l.get(l.size() - 1); }
    public static String join(Seq<String> all) { final StringBuilder b = new StringBuilder(); for (final String s : all) b.append(s); return b.toString(); }
    public static String join(Seq<String> all, String between) { final StringBuilder b = new StringBuilder(); boolean first = true; for (final String s : all) { if (!first) b.append(between); first = false; b.append(s); } return b.toString(); }
    public static String repeat(String s, long n) { final StringBuilder b = new StringBuilder(); for (long i = 0; i < n; i++) b.append(s); return b.toString(); }
    public static int compare(String a, String b) {
        // by code points, not by chars
        final int n = Math.min(a.length(), b.length());
        for (int i = 0; i < n; i++) { final char x = a.charAt(i), y = b.charAt(i); if (x != y) { final boolean p = Character.isSurrogate(x), q = Character.isSurrogate(y); return p == q ? x - y : p ? 1 : -1; } }
        return a.length() - b.length();
    }

    // ---- places ----

    public static long startIndex(String s) { return 0; }
    public static long endIndex(String s) { return s.length(); }
    public static long indexAfter(String s, long i) { return indexOffsetBy(s, i, 1); }
    public static long indexBefore(String s, long i) { return indexOffsetBy(s, i, -1); }
    public static long indexOffsetBy(String s, long i, long n) {
        if (plain(s)) { final long to = i + n; if (to < 0 || to > s.length()) throw new IndexOutOfBoundsException("String index is out of bounds"); return to; }
        final ArrayList<Integer> at = new ArrayList<>(); int p = 0; at.add(0);
        for (final String l : split(s)) { p += l.length(); at.add(p); }
        final int from = at.indexOf((int) i); final long to = from + n;
        if (from < 0 || to < 0 || to >= at.size()) throw new IndexOutOfBoundsException("String index is out of bounds");
        return at.get((int) to);
    }
    public static String at(String s, long i) {
        if (i < 0 || i >= s.length()) throw new IndexOutOfBoundsException("String index is out of bounds");
        if (plain(s)) return String.valueOf(s.charAt((int) i));
        final BreakIterator it = BreakIterator.getCharacterInstance(Locale.ROOT); it.setText(s);
        return s.substring((int) i, end(s, (int) i, it));
    }
    public static Long firstIndexOf(String s, String letter) { long p = 0; for (final String l : split(s)) { if (l.equals(letter)) return p; p += l.length(); } return null; }
    public static Long lastIndexOf(String s, String letter) { Long f = null; long p = 0; for (final String l : split(s)) { if (l.equals(letter)) f = p; p += l.length(); } return f; }
    public static String part(String s, SwiftRange<Long> r) {
        final int a = r.getLower() == null ? 0 : r.getLower().intValue();
        int b = r.getUpper() == null ? s.length() : r.getUpper().intValue();
        if (r.getUpper() != null && r.isClosed()) b += at(s, b).length();
        return s.substring(a, b);
    }

    public static Long indexOffsetByLimitedBy(String s, long i, long n, long end) { long at = i; for (long k = 0; k < Math.abs(n); k++) { if (at == end) return null; at = indexOffsetBy(s, at, n < 0 ? -1 : 1); } return at; }
    public static long distanceFromTo(String s, long a, long b) { return a <= b ? count(s.substring((int) a, (int) b)) : -count(s.substring((int) b, (int) a)); }
    public static Long firstIndexWhere(String s, F1<String, Boolean> f) { long p = 0; for (final String l : split(s)) { if (f.call(l)) return p; p += l.length(); } return null; }
    public static SwiftRange<Long> rangeOf(String s, String t) { final int i = t.isEmpty() ? -1 : s.indexOf(t); return i < 0 ? null : SwiftRange.open((long) i, (long) (i + t.length())); }
    public static void formIndexAfter(String s, Ref<Long> i) { i.value = indexAfter(s, i.value); }
    public static void formIndexBefore(String s, Ref<Long> i) { i.value = indexBefore(s, i.value); }

    // ---- parts ----

    private static String sub(String s, long from, long to) { if (plain(s)) return s.substring((int) from, (int) to); return String.join("", split(s).subList((int) from, (int) to)); }
    public static String prefix(String s, long n) { return sub(s, 0, Math.min(n, count(s))); }
    public static String suffix(String s, long n) { final long c = count(s); return sub(s, Math.max(0, c - n), c); }
    public static String dropFirst(String s, long n) { final long c = count(s); return sub(s, Math.min(n, c), c); }
    public static String dropLast(String s, long n) { final long c = count(s); return sub(s, 0, Math.max(0, c - n)); }
    public static SwiftArray<String> reversed(String s) { return letters(s).reversed(); }
    public static String filter(String s, F1<String, Boolean> keep) { final StringBuilder b = new StringBuilder(); for (final String l : split(s)) if (keep.call(l)) b.append(l); return b.toString(); }

    public static SwiftArray<String> splitSeparatorMaxSplitsOmittingEmptySubsequences(String s, String by, long most, boolean omit) { return splitMaxSplitsOmittingEmptySubsequencesWhereSeparator(s, most, omit, l -> l.equals(by)); }
    public static SwiftArray<String> splitMaxSplitsOmittingEmptySubsequencesWhereSeparator(String s, long most, boolean omit, F1<String, Boolean> by) { final SwiftArray<String> all = new SwiftArray<>(); for (final SwiftArray<String> l : letters(s).split(by, most, omit)) all.append(join(l)); return all; }

    // ---- code points and bytes ----

    public static String scalar(long v) { return new String(Character.toChars((int) v)); }
    public static String scalarOrNil(long v) { return v < 0 || v > 0x10FFFF || (v >= 0xD800 && v <= 0xDFFF) ? null : scalar(v); }
    public static SwiftArray<String> scalars(String s) { final ArrayList<String> l = new ArrayList<>(s.length()); for (int i = 0; i < s.length(); ) { final int c = s.codePointAt(i); l.add(scalar(c)); i += Character.charCount(c); } return SwiftArray.wrap(l); }
    public static SwiftArray<Long> bytes(String s) { final ArrayList<Long> l = new ArrayList<>(); for (final byte b : s.getBytes(java.nio.charset.StandardCharsets.UTF_8)) l.add(b & 0xFFL); return SwiftArray.wrap(l); }
    public static SwiftArray<Long> chars(String s) { final ArrayList<Long> l = new ArrayList<>(s.length()); for (int i = 0; i < s.length(); i++) l.add((long) s.charAt(i)); return SwiftArray.wrap(l); }
    public static String fromBytes(Seq<Long> all) { final ArrayList<Long> l = all.list(); final byte[] b = new byte[l.size()]; for (int i = 0; i < b.length; i++) b[i] = (byte) (long) l.get(i); return new String(b, java.nio.charset.StandardCharsets.UTF_8); }

    /** With the empty parts, as `components` does it. */
    public static SwiftArray<String> componentsSeparatedBy(String s, String by) {
        final SwiftArray<String> all = new SwiftArray<>(); int from = 0;
        if (!by.isEmpty()) for (int i; (i = s.indexOf(by, from)) >= 0; from = i + by.length()) all.append(s.substring(from, i));
        all.append(s.substring(from));
        return all;
    }

    public static String replacingOccurrencesOfWith(String s, String a, String b) { return a.isEmpty() ? s : s.replace(a, b); }
    public static String trimmingCharactersIn(String s, String set) { int a = 0, b = s.length(); while (a < b && set.indexOf(s.charAt(a)) >= 0) a++; while (b > a && set.indexOf(s.charAt(b - 1)) >= 0) b--; return s.substring(a, b); }
    public static boolean localizedCaseInsensitiveContains(String s, String t) { return s.toLowerCase(Locale.getDefault()).contains(t.toLowerCase(Locale.getDefault())); }
    public static String capitalized(String s) { final StringBuilder b = new StringBuilder(); boolean start = true; for (final String l : split(s)) { final boolean w = isLetter(l) || isNumber(l) || l.equals("'"); b.append(start && w ? l.toUpperCase(Locale.ROOT) : l.toLowerCase(Locale.ROOT)); start = !w; } return b.toString(); }

    // ---- letters ----

    public static boolean isLetter(String c) { return Character.isLetter(c.codePointAt(0)); }
    public static boolean isNumber(String c) { final int t = Character.getType(c.codePointAt(0)); return t == Character.DECIMAL_DIGIT_NUMBER || t == Character.LETTER_NUMBER || t == Character.OTHER_NUMBER; }
    public static boolean isWhitespace(String c) { final int p = c.codePointAt(0); return Character.isWhitespace(p) || Character.isSpaceChar(p); }
    public static boolean isNewline(String c) { return c.equals("\n") || c.equals("\r") || c.equals("\r\n") || c.equals("\u2028") || c.equals("\u2029"); }
    public static boolean isUppercase(String c) { return !c.toLowerCase(Locale.ROOT).equals(c); }
    public static boolean isLowercase(String c) { return !c.toUpperCase(Locale.ROOT).equals(c); }
    public static boolean isPunctuation(String c) { switch (Character.getType(c.codePointAt(0))) { case Character.CONNECTOR_PUNCTUATION: case Character.DASH_PUNCTUATION: case Character.START_PUNCTUATION: case Character.END_PUNCTUATION: case Character.INITIAL_QUOTE_PUNCTUATION: case Character.FINAL_QUOTE_PUNCTUATION: case Character.OTHER_PUNCTUATION: return true; default: return false; } }
    public static Long wholeNumberValue(String c) { final int d = Character.digit(c.codePointAt(0), 10); return d < 0 ? null : (long) d; }
    public static Long asciiValue(String c) { return c.length() == 1 && c.charAt(0) < 128 ? (long) c.charAt(0) : null; }
    public static String uppercased(String c) { return c.toUpperCase(Locale.ROOT); }
    public static String lowercased(String c) { return c.toLowerCase(Locale.ROOT); }

    public static boolean isHexDigit(String c) { return hexDigitValue(c) != null; }
    public static Long hexDigitValue(String c) { final int d = c.length() == 1 && c.charAt(0) < 128 ? Character.digit(c.charAt(0), 16) : -1; return d < 0 ? null : (long) d; }
    public static boolean isSymbol(String c) { switch (Character.getType(c.codePointAt(0))) { case Character.MATH_SYMBOL: case Character.CURRENCY_SYMBOL: case Character.MODIFIER_SYMBOL: case Character.OTHER_SYMBOL: return true; default: return false; } }

    // ---- changes ----

    public static void write(Ref<String> s, String t) { s.value += t; }
    public static void insertAt(Ref<String> s, String t, long i) { s.value = s.value.substring(0, (int) i) + t + s.value.substring((int) i); }
    public static String removeAt(Ref<String> s, long i) { final String l = at(s.value, i); s.value = s.value.substring(0, (int) i) + s.value.substring((int) i + l.length()); return l; }
    public static void replace(Ref<String> s, SwiftRange<Long> r, String t) { s.value = s.value.substring(0, r.getLower().intValue()) + t + s.value.substring(r.getUpper().intValue()); }
    public static void removeFirst(Ref<String> s, long n) { s.value = dropFirst(s.value, n); }
    public static void removeLast(Ref<String> s, long n) { s.value = dropLast(s.value, n); }
    public static String popLast(Ref<String> s) { return s.value.isEmpty() ? null : removeLast(s); }

    public static void append(Ref<String> s, String t) { s.value += t; }
    public static void clear(Ref<String> s) { s.value = ""; }
    public static String removeLast(Ref<String> s) { final String l = last(s.value); if (l == null) throw new IllegalStateException("Can't remove last element from an empty collection"); s.value = s.value.substring(0, s.value.length() - l.length()); return l; }
    public static String removeFirst(Ref<String> s) { final String l = first(s.value); if (l == null) throw new IllegalStateException("Can't remove first element from an empty collection"); s.value = s.value.substring(l.length()); return l; }

    public static String radixU(long v, long radix, boolean upper) { final String s = Long.toUnsignedString(v, (int) radix); return upper ? s.toUpperCase(Locale.ROOT) : s; }
    public static String radix(long v, long radix, boolean upper) { final String s = Long.toString(v, (int) radix); return upper ? s.toUpperCase(Locale.ROOT) : s; }

    /** String(format:): %@ and %ld are the ways of Apple to write %s and %d. */
    public static String format(String f, SwiftArray<Object> all) {
        final Object[] a = new Object[(int) all.count()]; int i = 0;
        for (final Object o : all) a[i++] = o;
        return String.format(Locale.ROOT, f.replace("%@", "%s").replaceAll("%([-+0 #]*\\d*)l{1,2}([dixu])", "%$1$2").replaceAll("%([-+0 #]*\\d*)[iu]", "%$1d"), a);
    }
}
