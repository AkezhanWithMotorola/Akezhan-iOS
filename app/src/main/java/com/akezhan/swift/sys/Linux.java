package com.akezhan.swift.sys;

import com.akezhan.swift.Ref;
import com.akezhan.swift.SwiftArray;
import com.akezhan.swift.Value;

/** The functions of Darwin and Glibc as C has them: files are numbers, and a call which failed gives -1 and leaves the reason in errno. */
public final class Linux {
    private Linux() {}
    /** Set by the app before the first call. */
    public static volatile Kernel kernel = new HostKernel();
    private static final ThreadLocal<int[]> ERRNO = ThreadLocal.withInitial(() -> new int[1]);
    private static final int BADF = 9;
    private static final java.util.ArrayList<Object> files = new java.util.ArrayList<>(java.util.Arrays.asList(null, null, null));

    public static int errno() { return ERRNO.get()[0]; }
    public static void errno(int e) { ERRNO.get()[0] = e; }
    private static int no(Kernel.Refused r) { errno(r.why); return -1; }
    public static String strerror(int e) { return kernel.strerror(e); }

    /** A file which somebody else has opened gets a number, too. */
    public static synchronized int number(Object file) {
        for (int i = 3; i < files.size(); i++) if (files.get(i) == null) { files.set(i, file); return i; }
        files.add(file); return files.size() - 1;
    }
    static synchronized Object file(int n) throws Kernel.Refused {
        final Object f = n >= 0 && n < files.size() ? files.get(n) : null;
        if (f == null) throw new Kernel.Refused(BADF, null);
        return f;
    }

    public static int open(String path, int flags, int mode) { try { return number(kernel.open(path, flags, mode)); } catch (Kernel.Refused r) { return no(r); } }
    public static int close(int n) {
        try { final Object f; synchronized (Linux.class) { f = file(n); files.set(n, null); } if (f instanceof Kqueue) ((Kqueue) f).close(); else kernel.close(f); return 0; } catch (Kernel.Refused r) { return no(r); }
    }
    public static long read(int n, Pointer to, long count) { try { return kernel.read(file(n), to.part(count)); } catch (Kernel.Refused r) { return no(r); } }
    public static long pread(int n, Pointer to, long count, long at) { try { return kernel.pread(file(n), to.part(count), at); } catch (Kernel.Refused r) { return no(r); } }
    public static long pread(int n, byte[] to, long from, long count, long at) { try { return kernel.pread(file(n), to, (int) from, (int) count, at); } catch (Kernel.Refused r) { return no(r); } }
    public static long write(int n, Pointer from, long count) { try { return kernel.write(file(n), from.part(count)); } catch (Kernel.Refused r) { return no(r); } }
    public static long pwrite(int n, Pointer from, long count, long at) { try { return kernel.pwrite(file(n), from.part(count), at); } catch (Kernel.Refused r) { return no(r); } }
    public static long pwrite(int n, byte[] from, long start, long count, long at) { try { return kernel.pwrite(file(n), from, (int) start, (int) count, at); } catch (Kernel.Refused r) { return no(r); } }
    public static long lseek(int n, long to, int from) { try { return kernel.lseek(file(n), to, from); } catch (Kernel.Refused r) { return no(r); } }
    public static int ftruncate(int n, long size) { try { kernel.ftruncate(file(n), size); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int fsync(int n) { try { kernel.fsync(file(n)); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int fstat(int n, Ref<Stat> into) { try { into.value.take(kernel.fstat(file(n))); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int stat(String path, Ref<Stat> into) { try { into.value.take(kernel.stat(path)); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int access(String path, int how) { try { kernel.stat(path); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int unlink(String path) { try { kernel.unlink(path); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int rename(String from, String to) { try { kernel.rename(from, to); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int mkdir(String path, long mode) { try { kernel.mkdir(path, (int) mode); return 0; } catch (Kernel.Refused r) { return no(r); } }

    /** Two numbers go into the list which is there: the end to read from and the one to write to. */
    public static int pipe(Ref<SwiftArray<Integer>> into) {
        try { final Object[] p = kernel.pipe(); into.value = SwiftArray.of(number(p[0]), number(p[1])); return 0; } catch (Kernel.Refused r) { return no(r); }
    }
    /** Waits until one of the files has something, or for so long. */
    public static int poll(Ref<SwiftArray<Watched>> all, long count, int milliseconds) {
        final int n = (int) count; final Object[] f = new Object[n]; final short[] wanted = new short[n], got = new short[n];
        try {
            for (int i = 0; i < n; i++) { final Watched w = all.value.get(i); f[i] = file(w.file); wanted[i] = (short) w.wanted; }
            final int found = kernel.poll(f, wanted, got, milliseconds);
            for (int i = 0; i < n; i++) all.value.set(i, new Watched((int) all.value.get(i).file, wanted[i], got[i]));
            return found;
        } catch (Kernel.Refused r) { return no(r); }
    }
    public static long read(int n, Ref<SwiftArray<Long>> into, long count) {
        final byte[] b = new byte[(int) Math.min(count, into.value.count())];
        try { final int got = kernel.read(file(n), java.nio.ByteBuffer.wrap(b)); for (int i = 0; i < got; i++) into.value.set(i, (long) (b[i] & 255)); return got; } catch (Kernel.Refused r) { return no(r); }
    }
    public static long write(int n, SwiftArray<Long> from, long count) {
        final byte[] b = new byte[(int) count]; for (int i = 0; i < b.length; i++) b[i] = (byte) (long) from.get(i);
        try { return kernel.write(file(n), java.nio.ByteBuffer.wrap(b)); } catch (Kernel.Refused r) { return no(r); }
    }
    public static int clock(int which, Ref<Time> into) { final long t = kernel.clock(which); into.value = new Time(t / 1_000_000_000, t % 1_000_000_000); return 0; }
    public static int yielded() { Thread.yield(); return 0; }
    public static int setpriority(int which, long who, int nice) { try { kernel.setpriority(who == 0 ? kernel.gettid() : (int) who, nice); return 0; } catch (Kernel.Refused r) { return no(r); } }
    public static int usleep(long micros) {
        try { Thread.sleep(micros / 1000, (int) (micros % 1000) * 1000); return 0; } catch (InterruptedException e) { Thread.currentThread().interrupt(); errno(4); return -1; }
    }

    /** What stat() says of a file. */
    public static final class Stat implements Value<Stat> {
        public long mode, size, changed;
        void take(long[] a) { mode = a[0]; size = a[1]; changed = a[2]; }
        @Override public Stat copy() { final Stat s = new Stat(); s.mode = mode; s.size = size; s.changed = changed; return s; }
    }
    public static final class Watched { public final int file; public final long wanted, got; public Watched(int file, long wanted, long got) { this.file = file; this.wanted = wanted; this.got = got; } }
    public static final class Time { public final long seconds, nanos; public Time(long seconds, long nanos) { this.seconds = seconds; this.nanos = nanos; } }

    // ---- addresses ----

    /** Null when it is none. */
    public static java.net.URI url(String s) { try { return s.isEmpty() ? null : new java.net.URI(s); } catch (java.net.URISyntaxException e) { return null; } }
    public static String last(java.net.URI u) { final String p = u.getPath() == null ? "" : u.getPath(); final int end = p.length() > 1 && p.endsWith("/") ? p.length() - 1 : p.length(); return p.substring(Math.min(p.lastIndexOf('/', end - 1) + 1, end), end); }
    public static String ending(java.net.URI u) { final String n = last(u); final int i = n.lastIndexOf('.'); return i <= 0 ? "" : n.substring(i + 1); }
    /** On Android the cache of the app. */
    public static String temporary() { final String d = System.getProperty("java.io.tmpdir", "/tmp"); return d.endsWith("/") ? d : d + "/"; }
}
