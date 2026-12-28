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

    public static com.akezhan.swift.SwiftArray<Item> all(Content0 c) { return com.akezhan.swift.SwiftArray.from((Iterable<Item>) read(c)); }
    /** Two views of one sort may follow each other in the same place. */
    public static String sort(View v) { return v instanceof Node ? ((Node) v).kind : v.getClass().getName(); }
    public static com.akezhan.swift.Rt.Job job(Node n) { return com.akezhan.swift.Rt.job(n.act(0)); }
    public static ScrollViewProxy reader(com.akezhan.swift.F2<Object, String, Void> go) { return go::call; }
    public static String shaped(Object o) { return o == null ? "" : com.akezhan.swift.Rt.str(o); }
}
