package com.akezhan.swift;

/** A closure of Swift with 2 parameters. */
@FunctionalInterface
public interface F2<A, B, R> {
    R call(A a, B b);
}
