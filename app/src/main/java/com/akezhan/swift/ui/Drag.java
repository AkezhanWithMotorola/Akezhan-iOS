package com.akezhan.swift.ui;

/** DragGesture.Value */
public final class Drag {
    public final CGPoint location, startLocation; public final CGSize translation, velocity;
    public Drag(double x, double y, double fromX, double fromY, double vx, double vy) {
        location = new CGPoint(x, y); startLocation = new CGPoint(fromX, fromY); translation = new CGSize(x - fromX, y - fromY); velocity = new CGSize(vx, vy);
    }
}
