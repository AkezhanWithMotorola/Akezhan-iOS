package com.akezhan.swift.ui;

/** The phone the interface is shown on. */
public final class Phones {
    private Phones() {}
    public static volatile Phone phone;
    public static double second() { return phone.second(); }
}
