package com.akezhan.swift;

/** A closure of Swift with 1 parameters. */
@FunctionalInterface
public interface F1<A, R> {
    R call(A a);
}
