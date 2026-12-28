package com.akezhan.swift;

/** The place of a variable: for inout parameters and for variables which closures change. */
public final class Ref<T> {
    public T value;
    public Ref(T value) { this.value = value; }
}
