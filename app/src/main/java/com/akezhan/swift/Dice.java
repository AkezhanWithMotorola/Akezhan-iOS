package com.akezhan.swift;

/** RandomNumberGenerator of Swift. */
public interface Dice {
    long next();
    final class Real implements Dice, Value<Real> {
        @Override public long next() { return java.util.concurrent.ThreadLocalRandom.current().nextLong(); }
        @Override public Real copy() { return this; }
    }
}
