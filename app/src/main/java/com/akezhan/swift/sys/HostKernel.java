package com.akezhan.swift.sys;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.Channel;
import java.nio.channels.FileChannel;
import java.nio.channels.Pipe;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;

/** The same calls on a computer without Android, as far as Java has them: for tests. */
final class HostKernel implements Kernel {
    private interface Work<R> { R run() throws IOException; }
    private static <R> R of(Work<R> w) throws Refused { try { return w.run(); } catch (java.nio.file.NoSuchFileException | java.io.FileNotFoundException e) { throw new Refused(2, e); } catch (IOException e) { throw new Refused(5, e); } }
    private static FileChannel file(Object f) throws Refused { if (f instanceof FileChannel) return (FileChannel) f; throw new Refused(29, null); }

    @Override public Object open(String path, int flags, int mode) throws Refused {
        final File f = new File(path); final int how = flags & 3;
        if (f.isDirectory() && how != 0) throw new Refused(21, null);
        if ((flags & 0100) == 0 && !f.exists()) throw new Refused(2, null);
        if ((flags & 0300) == 0300 && f.exists()) throw new Refused(17, null);
        return of(() -> { final FileChannel c = new RandomAccessFile(f, how == 0 ? "r" : "rw").getChannel(); if ((flags & 01000) != 0) c.truncate(0); if ((flags & 02000) != 0) c.position(c.size()); return c; });
    }
    @Override public int read(Object f, ByteBuffer to) throws Refused { if (!(f instanceof ReadableByteChannel)) throw new Refused(9, null); return of(() -> Math.max(0, ((ReadableByteChannel) f).read(to))); }
    @Override public int pread(Object f, ByteBuffer to, long at) throws Refused { final FileChannel c = file(f); return of(() -> Math.max(0, c.read(to, at))); }
    @Override public int pread(Object f, byte[] to, int from, int count, long at) throws Refused { return pread(f, ByteBuffer.wrap(to, from, count), at); }
    @Override public int write(Object f, ByteBuffer from) throws Refused { if (!(f instanceof WritableByteChannel)) throw new Refused(9, null); return of(() -> ((WritableByteChannel) f).write(from)); }
    @Override public int pwrite(Object f, ByteBuffer from, long at) throws Refused { final FileChannel c = file(f); return of(() -> c.write(from, at)); }
    @Override public int pwrite(Object f, byte[] from, int start, int count, long at) throws Refused { return pwrite(f, ByteBuffer.wrap(from, start, count), at); }
    @Override public long lseek(Object f, long to, int from) throws Refused {
        final FileChannel c = file(f); return of(() -> { final long at = to + (from == 0 ? 0 : from == 1 ? c.position() : c.size()); c.position(at); return at; });
    }
    @Override public void close(Object f) throws Refused { of(() -> { ((Channel) f).close(); return null; }); }
    @Override public void ftruncate(Object f, long size) throws Refused {
        final FileChannel c = file(f); of(() -> { if (size <= c.size()) c.truncate(size); else c.write(ByteBuffer.wrap(new byte[1]), size - 1); return null; });
    }
    @Override public void fsync(Object f) throws Refused { final FileChannel c = file(f); of(() -> { c.force(true); return null; }); }
    @Override public long[] fstat(Object f) throws Refused { final FileChannel c = file(f); return of(() -> new long[]{0100600, c.size(), 0}); }
    @Override public long[] stat(String path) throws Refused { final File f = new File(path); if (!f.exists()) throw new Refused(2, null); return new long[]{f.isDirectory() ? 0040700 : 0100600, f.length(), f.lastModified() / 1000}; }
    @Override public void unlink(String path) throws Refused { stat(path); if (!new File(path).delete()) throw new Refused(1, null); }
    @Override public void rename(String from, String to) throws Refused { stat(from); if (!new File(from).renameTo(new File(to))) throw new Refused(1, null); }
    @Override public void mkdir(String path, int mode) throws Refused { if (new File(path).exists()) throw new Refused(17, null); if (!new File(path).mkdir()) throw new Refused(2, null); }
    @Override public Object[] pipe() throws Refused { return of(() -> { final Pipe p = Pipe.open(); return new Object[]{p.source(), p.sink()}; }); }
    @Override public int poll(Object[] files, short[] wanted, short[] got, int milliseconds) throws Refused {
        if (!(files[0] instanceof Pipe.SourceChannel)) { got[0] = wanted[0]; return 1; }
        final Pipe.SourceChannel c = (Pipe.SourceChannel) files[0];
        return of(() -> { try (java.nio.channels.Selector s = java.nio.channels.Selector.open()) {
            c.configureBlocking(false); final java.nio.channels.SelectionKey k = c.register(s, java.nio.channels.SelectionKey.OP_READ);
            final int n = milliseconds == 0 ? s.selectNow() : s.select(Math.max(0, milliseconds)); k.cancel(); s.selectNow(); c.configureBlocking(true); if (n > 0) got[0] = 1; return n; } });
    }
    @Override public int getpid() { try { return Integer.parseInt(new File("/proc/self").getCanonicalFile().getName()); } catch (IOException | NumberFormatException e) { return 1; } }
    @Override public int gettid() { return (int) Thread.currentThread().getId(); }
    @Override public void setpriority(int thread, int nice) {}
    @Override public long sysconf(int what) { return what == 39 ? 4096 : what == 97 || what == 96 ? Runtime.getRuntime().availableProcessors() : -1; }
    @Override public String strerror(int e) {
        switch (e) { case 0: return "Success"; case 1: return "Operation not permitted"; case 2: return "No such file or directory"; case 4: return "Interrupted system call"; case 5: return "I/O error"; case 9: return "Bad file descriptor"; case 17: return "File exists"; case 21: return "Is a directory"; case 29: return "Illegal seek"; default: return "Unknown error " + e; }
    }
    @Override public long clock(int which) { return which == 0 ? System.currentTimeMillis() * 1_000_000 : System.nanoTime(); }
}
