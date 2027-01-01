package com.akezhan.swift;

/** A closure of Swift with 3 parameters. */
@FunctionalInterface
public interface F3<A, B, C, R> {
    R call(A a, B b, C c);
}
