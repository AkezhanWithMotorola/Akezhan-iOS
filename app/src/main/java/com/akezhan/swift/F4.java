package com.akezhan.swift;

/** A closure of Swift with 4 parameters. */
@FunctionalInterface
public interface F4<A, B, C, D, R> {
    R call(A a, B b, C c, D d);
}
