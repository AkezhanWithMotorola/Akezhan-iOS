package com.akezhan.swift.sys;

import com.akezhan.swift.Ref;
import com.akezhan.swift.SwiftArray;
import com.akezhan.swift.Value;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * kqueue and kevent of XNU (bsd/kern/kern_event.c) on a kernel which has neither. Files are waited for with poll(), timers and the calls of the
 * program itself are kept here. Of a file it is only told that there is something (data is 1), not how much, and EV_CLEAR on a file works as without it.
 */
public final class Kqueue {
    private static final int ENOENT = 2, EINVAL = 22, READ = -1, WRITE = -2, TIMER = -7, USER = -10;
    private static final int ADD = 1, DELETE = 2, ENABLE = 4, DISABLE = 8, ONESHOT = 0x10, CLEAR = 0x20, DISPATCH = 0x80, EOF = 0x8000;
    private static final long TRIGGER = 0x01000000L, FLAGS = 0x00ffffffL, CONTROL = 0xc0000000L;

    /** struct kevent. */
    public static final class Event implements Value<Event> {
        public long ident, filter, flags, fflags, data; public Pointer udata;
        public Event() {}
        public Event(long ident, long filter, long flags, long fflags, long data, Pointer udata) { this.ident = ident; this.filter = filter; this.flags = flags; this.fflags = fflags; this.data = data; this.udata = udata; }
        @Override public Event copy() { return new Event(ident, filter, flags, fflags, data, udata); }
    }
    private static final class Knote { Event what; boolean on = true, active; long period, due; Object file; }

    private final LinkedHashMap<String, Knote> notes = new LinkedHashMap<>();
    private final Object[] wake;
    private boolean closed;
    private Kqueue() throws Kernel.Refused { wake = Linux.kernel.pipe(); }

    public static int make() { try { return Linux.number(new Kqueue()); } catch (Kernel.Refused r) { Linux.errno(r.why); return -1; } }
    void close() { synchronized (this) { closed = true; notes.clear(); } for (Object end : wake) try { Linux.kernel.close(end); } catch (Kernel.Refused ignored) { } }

    public static SwiftArray<Event> one(Ref<Event> e) { return SwiftArray.of(e.value); }
    public static long span(Linux.Time t) { return t.seconds * 1_000_000_000L + t.nanos; }
    public static int keventOne(int kq, SwiftArray<Event> changes, int n, Ref<Event> into, int most, long nanos) {
        final Ref<SwiftArray<Event>> all = new Ref<>(SwiftArray.of(into.value)); final int got = kevent(kq, changes, n, all, Math.min(1, most), nanos); if (got > 0) into.value = all.value.get(0); return got;
    }
    /** @param nanos how long to wait, less than zero for as long as it takes. */
    public static int kevent(int kq, SwiftArray<Event> changes, int n, Ref<SwiftArray<Event>> into, int most, long nanos) {
        try {
            final Object f = Linux.file(kq); if (!(f instanceof Kqueue)) throw new Kernel.Refused(9, null); final Kqueue q = (Kqueue) f;
            if (changes != null) for (int i = 0; i < n; i++) q.change(changes.get(i));
            if (into == null || most <= 0) return 0;
            final List<Event> got = q.await(Math.min(most, (int) into.value.count()), nanos); for (int i = 0; i < got.size(); i++) into.value.set(i, got.get(i)); return got.size();
        } catch (Kernel.Refused r) { Linux.errno(r.why); return -1; }
    }

    private void change(Event c) throws Kernel.Refused {
        final int filter = (int) c.filter, flags = (int) c.flags; final String key = filter + " " + c.ident;
        synchronized (this) {
            Knote k = notes.get(key);
            if ((flags & DELETE) != 0) { if (notes.remove(key) == null) throw new Kernel.Refused(ENOENT, null); poke(); return; }
            if ((flags & ADD) != 0) {
                final boolean fresh = k == null; if (fresh) k = new Knote(); final Event old = k.what; k.what = c.copy();
                switch (filter) {
                    case READ: case WRITE: k.file = Linux.file((int) c.ident); break;
                    case TIMER: k.period = Math.max(1, c.data) * ((c.fflags & 1) != 0 ? 1_000_000_000L : (c.fflags & 2) != 0 ? 1000L : (c.fflags & 4) != 0 ? 1L : 1_000_000L); k.due = System.nanoTime() + k.period; break;
                    case USER: if (!fresh) k.what.fflags = old.fflags; break;
                    default: throw new Kernel.Refused(EINVAL, null);
                }
                k.on = true; notes.put(key, k);
            }
            if (k == null) throw new Kernel.Refused(ENOENT, null);
            if ((flags & DISABLE) != 0) k.on = false; if ((flags & ENABLE) != 0) k.on = true;
            if (filter == USER) {
                final long with = c.fflags & FLAGS, how = c.fflags & CONTROL, had = k.what.fflags & FLAGS;
                k.what.fflags = how == 0x40000000L ? had & with : how == 0x80000000L ? had | with : how == CONTROL ? with : had;
                if ((c.fflags & TRIGGER) != 0) { k.active = true; k.what.data = c.data; }
            }
            poke();
        }
    }
    /** Whoever waits looks again. */
    private void poke() { try { Linux.kernel.write(wake[1], java.nio.ByteBuffer.wrap(new byte[1])); } catch (Kernel.Refused ignored) { } }

    private List<Event> await(int most, long nanos) throws Kernel.Refused {
        final long end = nanos < 0 ? Long.MAX_VALUE : System.nanoTime() + nanos; final ArrayList<Event> out = new ArrayList<>();
        while (true) {
            final ArrayList<Knote> files = new ArrayList<>(); long next = Long.MAX_VALUE;
            synchronized (this) {
                if (closed) throw new Kernel.Refused(9, null);
                final long now = System.nanoTime();
                for (Iterator<Knote> i = notes.values().iterator(); i.hasNext(); ) {
                    final Knote k = i.next(); if (!k.on) continue;
                    if (k.what.filter == TIMER) {
                        if (now - k.due >= 0 && out.size() < most) { final long times = 1 + (now - k.due) / k.period; k.due += times * k.period; tell(k, times, 0, out, i); } if (k.on) next = Math.min(next, k.due - now);
                    } else if (k.what.filter == USER) { if (k.active && out.size() < most) { final boolean clear = (k.what.flags & (CLEAR | DISPATCH)) != 0; tell(k, k.what.data, 0, out, i); if (clear) { k.active = false; k.what.fflags = 0; k.what.data = 0; } } }
                    else files.add(k);
                }
            }
            final int n = files.size() + 1; final Object[] f = new Object[n]; final short[] wanted = new short[n], got = new short[n]; f[n - 1] = wake[0]; wanted[n - 1] = 1;
            for (int i = 0; i < n - 1; i++) { f[i] = files.get(i).file; wanted[i] = (short) (files.get(i).what.filter == READ ? 1 : 4); }
            final long left = out.isEmpty() ? Math.min(next, end == Long.MAX_VALUE ? Long.MAX_VALUE : end - System.nanoTime()) : 0;
            Linux.kernel.poll(f, wanted, got, left == Long.MAX_VALUE ? -1 : (int) Math.min(Integer.MAX_VALUE, Math.max(0, (left + 999_999) / 1_000_000)));
            if (got[n - 1] != 0) Linux.kernel.read(wake[0], java.nio.ByteBuffer.allocate(512));
            synchronized (this) {
                for (int i = 0; i < n - 1; i++) { final Knote k = files.get(i); if (got[i] == 0 || out.size() >= most || !k.on || notes.get(k.what.filter + " " + k.what.ident) != k) continue; final boolean some = (got[i] & wanted[i]) != 0; tell(k, some ? 1 : 0, (got[i] & 0x18) != 0 ? EOF : 0, out, null); }
            }
            if (!out.isEmpty() || System.nanoTime() >= end) return out;
        }
    }
    /** What has happened, and what becomes of the note afterwards. */
    private void tell(Knote k, long data, int more, List<Event> out, Iterator<Knote> at) {
        final Event e = k.what.copy(); e.data = data; e.flags |= more; out.add(e);
        if ((k.what.flags & ONESHOT) != 0) { k.on = false; if (at != null) at.remove(); else notes.remove(k.what.filter + " " + k.what.ident); } else if ((k.what.flags & DISPATCH) != 0) k.on = false;
    }
}
