package com.akezhan.swift.ui;

import java.util.ArrayList;
import java.util.List;

/** Collects what stands in the braces of a view. The number of each place stays the same, so its state does, too. */
public final class Views {
    public static final class Item {
        public final Object key; public final View view;
        Item(Object key, View view) { this.key = key; this.view = view; }
    }
    public final List<Item> items = new ArrayList<>();
    public void add(int place, View v) { if (v != null) items.add(new Item(place, v)); }
    public static View of(Content0 c) { return Node.of("Group", c); }
    public static List<Item> read(Content0 c) { final Views b = new Views(); c.build(b); return b.items; }
}
