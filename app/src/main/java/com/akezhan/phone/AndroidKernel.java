package com.akezhan.phone;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.system.StructStat;
import com.akezhan.swift.sys.Kernel;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;

/** The calls of Swift go into the kernel of the phone: android.system.Os hands them on as they are. */
public final class AndroidKernel implements Kernel {
    private interface Call<R> { R run() throws ErrnoException, java.io.IOException; }
    /** What a signal has interrupted is asked again, as the C library does with SA_RESTART. */
    private static <R> R of(Call<R> c) throws Refused {
        while (true) {
            try { return c.run(); }
            catch (ErrnoException e) { if (e.errno != OsConstants.EINTR || Thread.currentThread().isInterrupted()) throw new Refused(e.errno, e); }
            catch (java.io.InterruptedIOException e) { throw new Refused(OsConstants.EINTR, e); }
            catch (java.io.IOException e) { throw new Refused(OsConstants.EIO, e); }
        }
    }
    private static FileDescriptor of(Object f) { return (FileDescriptor) f; }

    @Override public Object open(String path, int flags, int mode) throws Refused { return of(() -> Os.open(path, flags, mode)); }
    @Override public int read(Object f, ByteBuffer to) throws Refused { return of(() -> Os.read(of(f), to)); }
    @Override public int pread(Object f, ByteBuffer to, long at) throws Refused { return of(() -> Os.pread(of(f), to, at)); }
    @Override public int pread(Object f, byte[] to, int from, int count, long at) throws Refused { return of(() -> Os.pread(of(f), to, from, count, at)); }
    @Override public int write(Object f, ByteBuffer from) throws Refused { return of(() -> Os.write(of(f), from)); }
    @Override public int pwrite(Object f, ByteBuffer from, long at) throws Refused { return of(() -> Os.pwrite(of(f), from, at)); }
    @Override public int pwrite(Object f, byte[] from, int start, int count, long at) throws Refused { return of(() -> Os.pwrite(of(f), from, start, count, at)); }
    @Override public long lseek(Object f, long to, int from) throws Refused { return of(() -> Os.lseek(of(f), to, from)); }
    @Override public void close(Object f) throws Refused { of(() -> { Os.close(of(f)); return null; }); }
    @Override public void ftruncate(Object f, long size) throws Refused { of(() -> { Os.ftruncate(of(f), size); return null; }); }
    @Override public void fsync(Object f) throws Refused { of(() -> { Os.fsync(of(f)); return null; }); }
    private static long[] told(StructStat s) { return new long[]{s.st_mode, s.st_size, s.st_mtime}; }
    @Override public long[] fstat(Object f) throws Refused { return of(() -> told(Os.fstat(of(f)))); }
    @Override public long[] stat(String path) throws Refused { return of(() -> told(Os.stat(path))); }
    @Override public void unlink(String path) throws Refused { of(() -> { Os.remove(path); return null; }); }
    @Override public void rename(String from, String to) throws Refused { of(() -> { Os.rename(from, to); return null; }); }
    @Override public void mkdir(String path, int mode) throws Refused { of(() -> { Os.mkdir(path, mode); return null; }); }
    @Override public Object[] pipe() throws Refused { return of(() -> (Object[]) Os.pipe()); }
    @Override public int poll(Object[] files, short[] wanted, short[] got, int milliseconds) throws Refused {
        final StructPollfd[] p = new StructPollfd[files.length];
        for (int i = 0; i < p.length; i++) { p[i] = new StructPollfd(); p[i].fd = of(files[i]); p[i].events = wanted[i]; }
        final int n = of(() -> Os.poll(p, milliseconds));
        for (int i = 0; i < p.length; i++) got[i] = p[i].revents;
        return n;
    }
    @Override public int getpid() { return Os.getpid(); }
    @Override public int gettid() { return Os.gettid(); }
    @Override public void setpriority(int thread, int nice) throws Refused {
        try { android.os.Process.setThreadPriority(thread, nice); } catch (SecurityException e) { throw new Refused(OsConstants.EACCES, e); } catch (IllegalArgumentException e) { throw new Refused(OsConstants.ESRCH, e); }
    }
    @Override public long sysconf(int what) { return Os.sysconf(what); }
    @Override public String strerror(int why) { return Os.strerror(why); }
    @Override public long clock(int which) { return which == 0 ? System.currentTimeMillis() * 1_000_000 : which == 7 ? android.os.SystemClock.elapsedRealtimeNanos() : System.nanoTime(); }
}
