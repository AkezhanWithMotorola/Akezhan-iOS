package com.akezhan.swift.ui;

import com.akezhan.swift.F1;
import com.akezhan.swift.SwiftArray;
import java.util.HashMap;

/** What a view remembers from one time to the next. */
public final class Keeper implements Host {
    private final HashMap<Integer, State<?>> states = new HashMap<>();
    private SwiftArray<Object> objects; private F1<String, Object> look;

    public View read(View v, SwiftArray<Object> objects, F1<String, Object> look) { this.objects = objects; this.look = look; v.install$(this); return v.getBody(); }

    @SuppressWarnings("unchecked")
    @Override public <T> State<T> state(int place, State<T> first) { final State<?> old = states.get(place); if (old != null) return (State<T>) old; states.put(place, first); return first; }
    @Override public <T> T object(Class<T> kind) {
        for (long i = objects.count() - 1; i >= 0; i--) if (kind.isInstance(objects.get(i))) return kind.cast(objects.get(i));
        throw new IllegalStateException("No " + kind.getSimpleName() + " was given with .environmentObject");
    }
    @Override public Object environment(String name) { return look.call(name); }
}
