package com.akezhan.swift.ui;

/** The phone the interface is shown on. */
public final class Phones {
    private Phones() {}
    public static volatile Phone phone;
    /** What a view of the phone is made with (its Context). */
    public static Object context;
    public static double second() { return phone.second(); }
}
