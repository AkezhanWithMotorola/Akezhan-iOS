package com.akezhan.swift;

/** What `throw` of Swift throws; the error itself is any value. */
public final class SwiftError extends RuntimeException {
    public final Object value;
    private SwiftError(Object value) { super(String.valueOf(value)); this.value = value; }
    public static SwiftError of(Object value) { return new SwiftError(value); }
}
