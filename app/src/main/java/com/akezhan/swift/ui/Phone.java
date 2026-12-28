package com.akezhan.swift.ui;

import com.akezhan.swift.F0;
import com.akezhan.swift.F1;
import com.akezhan.swift.F3;

/** What the engine asks of the phone. All of it happens on the main thread. */
public interface Phone {
    double second();
    double width(String text, long from, long to, Face face);
    Reals steps(String text, Face face);
    double up(Face face);
    double down(Face face);
    void watch(Object who, F0<Void> stale, F0<Void> body);
    void forget(Object who);
    /** Draws once more, but not before so many seconds have passed. */
    void nap(double seconds);
    void wake();
    Picture picture(String name, double side, F0<Void> ready);
    Paper paint(Pixels p, double scale, double x, double y);
    void dry(Pixels p);
    void buzz(String kind);
    /** The finger belongs to this place: whatever it lies in must not take it away. */
    void keep();
    void open(String url);
    void type(String text, long from, long to, boolean secret, F3<String, Long, Long, Void> changed, F0<Void> done);
    void quiet();
    void copy(String text);
    String copied();
    void later(F0<Void> f);
    String word(String name);
    void say(String aloud);
}
