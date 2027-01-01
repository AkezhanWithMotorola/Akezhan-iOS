package com.akezhan.swift.sys;

import java.nio.ByteBuffer;

/** The calls into Linux which Swift has. The app fills this with android.system.Os, a computer with what Java has. */
public interface Kernel {
    /** A call which the kernel has refused. */
    final class Refused extends Exception {
        final int why;
        public Refused(int why, Throwable cause) { super(null, cause, false, false); this.why = why; }
    }
    Object open(String path, int flags, int mode) throws Refused;
    int read(Object file, ByteBuffer to) throws Refused;
    int pread(Object file, ByteBuffer to, long at) throws Refused;
    int pread(Object file, byte[] to, int from, int count, long at) throws Refused;
    int write(Object file, ByteBuffer from) throws Refused;
    int pwrite(Object file, ByteBuffer from, long at) throws Refused;
    int pwrite(Object file, byte[] from, int start, int count, long at) throws Refused;
    long lseek(Object file, long to, int from) throws Refused;
    void close(Object file) throws Refused;
    void ftruncate(Object file, long size) throws Refused;
    void fsync(Object file) throws Refused;
    /** Kind and rights, size, seconds of the last change. */
    long[] fstat(Object file) throws Refused;
    long[] stat(String path) throws Refused;
    void unlink(String path) throws Refused;
    void rename(String from, String to) throws Refused;
    void mkdir(String path, int mode) throws Refused;
    Object[] pipe() throws Refused;
    int poll(Object[] files, short[] wanted, short[] got, int milliseconds) throws Refused;
    int getpid();
    int gettid();
    void setpriority(int thread, int nice) throws Refused;
    long sysconf(int what);
    String strerror(int why);
    long clock(int which);
}
