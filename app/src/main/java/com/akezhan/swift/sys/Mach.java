package com.akezhan.swift.sys;

import com.akezhan.swift.Ref;
import com.akezhan.swift.SwiftArray;
import com.akezhan.swift.Value;

/** What programs for XNU ask of its Mach half: time, the small lock, and sysctl. */
public final class Mach {
    private Mach() {}
    private static final int ENOENT = 2, EINVAL = 22, ENOMEM = 12, ERANGE = 34;
    public static final class Base implements Value<Base> { public long numer = 1, denom = 1; @Override public Base copy() { return new Base(); } }
    public static int base(Ref<Base> into) { into.value = new Base(); return 0; }
    public static int until(long deadline) { while (true) { final long left = deadline - Linux.kernel.clock(1); if (left <= 0) return 0; if (Linux.usleep(Math.max(1, left / 1000)) != 0) return 14; /* KERN_ABORTED */ } }

    public static void lock(Lock l) { if (l.isHeldByCurrentThread()) throw new IllegalStateException("BUG IN CLIENT OF LIBPLATFORM: Trying to recursively lock an os_unfair_lock"); l.lock(); }
    public static boolean tryLock(Lock l) { return !l.isHeldByCurrentThread() && l.tryLock(); }
    public static void unlock(Lock l) { if (!l.isHeldByCurrentThread()) throw new IllegalStateException("BUG IN CLIENT OF LIBPLATFORM: Unlock of an os_unfair_lock not owned by current thread"); l.unlock(); }

    private static int no(int why) { Linux.errno(why); return -1; }
    /** Null when it is no number. The names are those of XNU, the answers those of this machine. */
    private static Long number(String name) {
        switch (name) {
            case "hw.ncpu": case "hw.logicalcpu": case "hw.logicalcpu_max": case "hw.activecpu": case "hw.physicalcpu": case "hw.physicalcpu_max": return (long) Runtime.getRuntime().availableProcessors();
            case "hw.pagesize": return Linux.kernel.sysconf(39);
            case "hw.memsize": return Linux.kernel.sysconf(98) * Linux.kernel.sysconf(39);
            case "hw.byteorder": return 1234L;
            default: return null;
        }
    }
    private static String text(String name) {
        switch (name) { case "kern.ostype": return System.getProperty("os.name", "Linux"); case "kern.osrelease": return System.getProperty("os.version", ""); case "hw.machine": return System.getProperty("os.arch", ""); default: return null; }
    }
    public static int sysctlInt(String name, Ref<Integer> into, Ref<Long> size) { final Long v = number(name); if (v == null) return no(text(name) == null ? ENOENT : EINVAL); if (size.value < 4) return no(ENOMEM); if (v != (int) (long) v) return no(ERANGE); into.value = (int) (long) v; size.value = 4L; return 0; }
    public static int sysctlLong(String name, Ref<Long> into, Ref<Long> size) { final Long v = number(name); if (v == null) return no(text(name) == null ? ENOENT : EINVAL); if (size.value < 8) return no(ENOMEM); into.value = v; size.value = name.equals("hw.pagesize") || name.equals("hw.memsize") ? 8L : 4L; return 0; }
    /** With the zero at the end. Without a place for it only the size is told. */
    public static int sysctlText(String name, Ref<SwiftArray<Long>> into, Ref<Long> size) {
        final String v = text(name); if (v == null) return no(number(name) == null ? ENOENT : EINVAL); final byte[] b = v.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (into != null) { if (size.value < b.length + 1 || into.value.count() < b.length + 1) { size.value = 0L; return no(ENOMEM); } for (int i = 0; i <= b.length; i++) into.value.set(i, i < b.length ? (long) (b[i] & 255) : 0L); } size.value = b.length + 1L; return 0;
    }
}
