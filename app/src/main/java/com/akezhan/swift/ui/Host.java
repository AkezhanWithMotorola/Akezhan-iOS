package com.akezhan.swift.ui;

/** Who draws a view keeps what it remembers. */
public interface Host {
    <T> State<T> state(int place, State<T> first);
    <T> T object(Class<T> kind);
    Object environment(String name);
}
