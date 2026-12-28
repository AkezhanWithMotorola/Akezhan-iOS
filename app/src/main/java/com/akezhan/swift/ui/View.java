package com.akezhan.swift.ui;

/** A view of Swift: it is made of its body. */
public interface View {
    View getBody();
    /** Gives the view its @State from last time: a view is made anew whenever something changes. */
    default void install$(Host h) { }
}
