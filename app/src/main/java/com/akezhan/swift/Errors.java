package com.akezhan.swift;

public final class Errors {
    private Errors() {}
    public static String localizedDescription(Object error) {
        try { final Object s = error.getClass().getMethod("getErrorDescription").invoke(error); if (s != null) return s.toString(); } catch (ReflectiveOperationException ignored) { }
        return String.valueOf(error);
    }
}
