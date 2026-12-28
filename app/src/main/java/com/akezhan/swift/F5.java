package com.akezhan.swift;

/** A closure of Swift with 5 parameters. */
@FunctionalInterface
public interface F5<A, B, C, D, E, R> {
    R call(A a, B b, C c, D d, E e);
}
