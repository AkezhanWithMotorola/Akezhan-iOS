package com.akezhan.swift.ui;

/** What a screen reader is told about. */
public final class Element {
    public final int id; public final String label, role, state; public final double x, y, w, h;
    public Element(long id, String label, String role, String state, double x, double y, double w, double h) { this.id = (int) id; this.label = label; this.role = role; this.state = state; this.x = x; this.y = y; this.w = w; this.h = h; }
}
