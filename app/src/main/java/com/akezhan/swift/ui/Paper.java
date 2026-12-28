package com.akezhan.swift.ui;

/** A canvas. The engine measures in points. */
public interface Paper {
    void save();
    void restore();
    void move(double x, double y);
    void zoom(double x, double y);
    void turn(double degrees);
    void layer(double x, double y, double w, double h, double alpha);
    void clip(double x, double y, double w, double h);
    void clipTo(Trace t);
    boolean sees(double x, double y, double w, double h);
    void box(double x, double y, double w, double h, long colour);
    void fill(Trace t, long colour);
    /** A part of the line from 0 to 1. */
    void stroke(Trace t, long colour, double width, double from, double to);
    void shade(Trace t, Wholes colours, Reals places, double ax, double ay, double bx, double by);
    void glow(Trace t, Wholes colours, Reals places, double x, double y, double r);
    void write(String text, long from, long to, double x, double y, Face face, long colour);
    void pixels(Pixels p, double x, double y, double w, double h, double alpha);
    void picture(Picture p, double x, double y, double w, double h, double alpha);
    boolean small();
    double x();
    double y();
}
