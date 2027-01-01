package com.akezhan.media;

import static org.junit.Assert.*;

import com.akezhan.swift.sys.Queue;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Test;

/** The bus and its tracks with a speaker and recordings made of numbers: what goes in has to come out, to the sample. */
public class BusTest {
    /** Plays [FAST] times as fast as a real one, with a third of a second of room. */
    static final class Ear implements Speaker {
        static final int FAST = 8;
        final List<float[]> all = new ArrayList<>();
        int rate, opened; long sent, before, since; boolean runs;
        public synchronized long openRate(long r) { rate = (int) r; opened++; sent = 0; before = 0; runs = false; return r / 3; }
        public long write(float[] s, long from, long frames) {
            while (true) {
                synchronized (this) {
                    final long room = rate / 3 - (sent - now());
                    if (room >= frames || room > 0 && !runs) {
                        final int n = (int) Math.min(room, frames); final float[] b = new float[n * 2]; System.arraycopy(s, (int) from * 2, b, 0, n * 2); all.add(b); sent += n; return n;
                    }
                    if (!runs) return 0;
                }
                try { Thread.sleep(1); } catch (InterruptedException e) { return 0; }
            }
        }
        private long now() { return Math.min(sent, before + (runs ? (System.nanoTime() - since) * rate * FAST / 1_000_000_000L : 0)); }
        public synchronized void start() { if (!runs) { runs = true; since = System.nanoTime(); } }
        public synchronized void hold() { before = now(); runs = false; }
        /** What was not heard is taken back, as in the phone. */
        public synchronized void clear() { long over = sent - now(); while (over > 0 && !all.isEmpty()) { final float[] b = all.remove(all.size() - 1); final int n = b.length / 2; if (n > over) { all.add(java.util.Arrays.copyOf(b, (int) (n - over) * 2)); over = 0; } else over -= n; } sent = 0; before = 0; }
        public void shut() { hold(); }
        public synchronized long getHeard() { return now(); }
        synchronized float[] left() { int n = 0; for (float[] b : all) n += b.length / 2; final float[] r = new float[n]; int i = 0; for (float[] b : all) for (int k = 0; k < b.length; k += 2) r[i++] = b[k]; return r; }
    }
    interface Wave { double at(long frame); }
    /** Jumps, as real files do, only to every tenth of a second. */
    static final class Made implements Decoder {
        final int rate; final long length; final Wave w; long at; volatile boolean closed; long breaks = -1;
        Made(int rate, double seconds, Wave w) { this.rate = rate; length = Math.round(seconds * rate); this.w = w; }
        public long getRate() { return rate; }
        public long getChannels() { return 2; }
        public double getDuration() { return length / (double) rate; }
        public double getLoaded() { return 1; }
        public String getKind() { return "audio/made"; }
        public long getBitrate() { return 0; }
        public long getBits() { return 0; }
        public void seek(double to) { at = Math.min(length, (long) (to * 10) * rate / 10); }
        public boolean next(Block b) {
            if (breaks >= 0 && at >= breaks) com.akezhan.phone.Sounds.fail("the file is broken");
            final int n = (int) Math.min(1000, length - at); b.room(n); b.setFrames(n); b.setTime(at / (double) rate);
            for (int i = 0; i < n; i++) { final float v = (float) w.at(at + i); b.getData()[i * 2] = v; b.getData()[i * 2 + 1] = v; }
            at += n; return at < length;
        }
        public void close() { closed = true; }
    }

    private final Ear ear = new Ear();
    private final Bus bus = Bus.make();
    private final List<Track> tracks = new ArrayList<>();
    { bus.setSpeaker(ear); }
    private Track track() { final Track t = Track.makeBus(bus); tracks.add(t); return t; }
    private Item item(String id, Decoder d) { return Item.makeBus(id, () -> d, bus); }
    @After public void end() { for (Track t : tracks) t.close(); }

    interface Is { boolean now(); }
    private static void until(String what, Is i) throws Exception { final long end = System.nanoTime() + 8_000_000_000L; while (!i.now()) { if (System.nanoTime() > end) fail("waited in vain for: " + what); Thread.sleep(1); } }
    private static double ramp(long i) { return i / 1048576.0; }
    private static long frame(float v) { return Math.round(v * 1048576.0); }

    @Test public void everySampleOnce() throws Exception {
        final Track t = track(); t.openAt(item("a", new Made(48000, 2, BusTest::ramp)), 0); t.play();
        until("the end", () -> t.getPhase() == Phase.over);
        final float[] s = ear.left(); assertEquals(96000, s.length); assertEquals(48000, ear.rate);
        for (int i = 0; i < s.length; i++) assertEquals(i, frame(s[i]));
        assertEquals(2.0, t.getPosition(), .001); assertEquals(2.0, t.getDuration(), .001);
    }

    @Test public void theNextOneFollowsWithoutGap() throws Exception {
        final Track t = track(); final List<String> heard = java.util.Collections.synchronizedList(new ArrayList<>());
        t.setChanged(() -> { final String i = t.getId(); if (heard.isEmpty() || !heard.get(heard.size() - 1).equals(i)) heard.add(i); return null; });
        final Made a = new Made(44100, 1.01, BusTest::ramp);
        t.openAt(item("a", a), 0); t.follow(item("b", new Made(44100, 1, i -> ramp(i + a.length)))); t.play();
        until("b", () -> t.getId().equals("b")); assertTrue("" + t.getPosition(), t.getPosition() < .2); assertTrue(a.closed || t.getPosition() >= 0);
        until("the end", () -> t.getPhase() == Phase.over);
        final float[] s = ear.left(); assertEquals(a.length + 44100, s.length);
        for (int i = 0; i < s.length; i++) assertEquals(i, frame(s[i]));
        assertEquals(1.0, t.getPosition(), .001); assertEquals(List.of("a", "b"), heard);
    }

    /** Files are entered only at some places: what lies before the wanted one is not to be heard. */
    @Test public void jumpsToTheSample() throws Exception {
        final Track t = track(); t.openAt(item("a", new Made(48000, 30, BusTest::ramp)), 0); t.play();
        until("sound", () -> t.getPosition() > .5);
        t.seek(12.3456); assertEquals(12.3456, t.getPosition(), .05);
        until("sound", () -> t.getPosition() > 12.6);
        t.pause(); final double p = t.getPosition(); Thread.sleep(30); assertEquals(p, t.getPosition(), 0);
        final float[] s = ear.left(); int cut = 0; while (cut + 1 < s.length && frame(s[cut + 1]) == frame(s[cut]) + 1) cut++;
        assertEquals(Math.round(12.3456 * 48000), frame(s[cut + 1]));
        for (int i = cut + 2; i < s.length; i++) assertEquals(frame(s[i - 1]) + 1, frame(s[i]));
        // Going on after the pause nothing is missing either.
        t.play(); until("sound", () -> t.getPosition() > p + .3); final float[] u = ear.left();
        for (int i = cut + 2; i < u.length; i++) assertEquals(frame(u[i - 1]) + 1, frame(u[i]));
    }

    /** Where the player says it is, is what the ear hears. */
    @Test public void thePositionIsTheSound() throws Exception {
        final Track t = track(); t.openAt(item("a", new Made(48000, 20, BusTest::ramp)), 3); t.play(); until("sound", () -> t.getPosition() > 3.2);
        for (int k = 0; k < 20; k++) { Thread.sleep(7); final double before = 3 + ear.getHeard() / 48000.0, p = t.getPosition(), after = 3 + ear.getHeard() / 48000.0; assertTrue(p + " " + before, p >= before - .0005 && p <= after + .0005); }
    }

    @Test public void twoRunByOneClock() throws Exception {
        final Track a = track(), b = track();
        a.openAt(item("a", new Made(44100, 30, i -> .25 * Math.sin(i * .05))), 0); b.openAt(item("b", new Made(44100, 30, i -> ramp(i) / 4)), 5);
        a.play(); until("a", () -> a.getPosition() > .5); b.play(); until("b", () -> b.getPosition() > 6.5);
        final double apart = b.getPosition() - a.getPosition(); for (int k = 0; k < 10; k++) { Thread.sleep(5); assertEquals(apart, b.getPosition() - a.getPosition(), .003); }
        a.volume(0); until("only b", () -> b.getPosition() > 8);
        final double q = b.getPosition(); a.pause(); until("b goes on", () -> b.getPosition() > q + .5);
        final float[] s = ear.left(); final int n = s.length;
        for (int i = n - 8000; i < n; i++) assertEquals(1 / 4.0 / 1048576, s[i] - s[i - 1], 1e-7);
        b.seek(20); until("there", () -> b.getPosition() > 20.2);
    }

    /** One song is not touched however loud it is; two together are turned down and not cut off. */
    @Test public void neverLouderThanFull() throws Exception {
        final Wave w = i -> .999 * Math.sin(i * .03); final Track a = track(), b = track();
        a.openAt(item("a", new Made(44100, 8, w)), 0); a.play(); until("a", () -> a.getPosition() > 1); float[] s = ear.left(); for (int i = 0; i < 44100; i++) assertEquals((float) w.at(i), s[i], 0);
        final int n = s.length; b.openAt(item("b", new Made(44100, 1, i -> w.at(i) * Math.sin(Math.PI * i / 44100))), 0); b.play(); until("both", () -> b.getPhase() == Phase.over); until("a alone", () -> a.getPosition() > 7);
        s = ear.left(); float top = 0; for (int i = n; i < s.length; i++) { top = Math.max(top, Math.abs(s[i])); assertTrue(Math.abs(s[i] - s[i - 1]) < .07); } assertTrue("" + top, top <= 1);
        for (int i = s.length - 4000; i < s.length; i++) assertEquals((float) w.at(i), s[i], 0);
    }

    /** Faster, but not higher. */
    @Test public void anotherSpeedAtTheSamePitch() throws Exception {
        final double f = 440; final Track t = track(); t.pace(1.25);
        t.openAt(item("a", new Made(44100, 6, i -> .5 * Math.sin(2 * Math.PI * f * i / 44100))), 0); t.play();
        until("sound", () -> t.getPosition() > 1); final long n0 = System.nanoTime(); final double p0 = t.getPosition(); Thread.sleep(200); final double p1 = t.getPosition();
        assertEquals(1.25, (p1 - p0) / ((System.nanoTime() - n0) / 1e9 * Ear.FAST), .06);
        until("the end", () -> t.getPhase() == Phase.over); final float[] s = ear.left();
        assertEquals(6 / 1.25 * 44100, s.length, 3000);
        int ups = 0; double worst = 0; for (int i = 4411; i < s.length - 4410; i++) { if (s[i - 1] < 0 && s[i] >= 0) ups++; worst = Math.max(worst, Math.abs(s[i] - 2 * s[i - 1] + s[i - 2])); }
        assertEquals(f, ups * 44100.0 / (s.length - 8821), 3);
        // No click: the curve bends nowhere much more than it does itself.
        assertTrue("" + worst, worst < .5 * Math.pow(2 * Math.PI * f / 44100, 2) * 2.5);
    }

    @Test public void anotherRateSoundsTheSame() {
        for (int[] r : new int[][]{{44100, 48000}, {48000, 44100}, {96000, 44100}, {22050, 48000}}) {
            final Rates x = Rates.makeFromTo(r[0], r[1]); final Pipe in = Pipe.make(100), out = Pipe.make(100); final double f = 3000; int at = 0;
            while (at < r[0]) { final int n = 777; final long p = in.room(n); for (int i = 0; i < n; i++) { final float v = (float) Math.sin(2 * Math.PI * f * (at + i) / r[0]); in.getData()[(int) (p + i) * 2] = v; in.getData()[(int) (p + i) * 2 + 1] = -v; } in.added(n); at += n; x.feed(in, out); assertEquals(0, in.getCount()); }
            assertEquals((at - x.getWaiting()) * r[1] / r[0], out.getCount(), 1.01);
            double off = 0, all = 0; for (int i = 1000; i < r[1] - 2000; i++) { final double v = Math.sin(2 * Math.PI * f * i / r[1]); final int k = (int) (out.getStart() + i) * 2; off += Math.pow(out.getData()[k] - v, 2) + Math.pow(out.getData()[k + 1] + v, 2); all += 2 * v * v; }
            final double db = 10 * Math.log10(off / all); assertTrue(r[0] + " to " + r[1] + ": " + db, db < -70);
        }
    }

    /** One which keeps 700 frames back, as the network for the highs does. */
    private static SoundChain late(List<Double> ends, AtomicInteger shapes) {
        return new SoundChain() {
            float[] kept = new float[0];
            public void shapeRate(long r) { shapes.incrementAndGet(); kept = new float[0]; }
            public long getHeld() { return kept.length / 2; }
            private void give(Block b, int n) { b.room(n); System.arraycopy(kept, 0, b.getData(), 0, n * 2); kept = java.util.Arrays.copyOfRange(kept, n * 2, kept.length); b.setFrames(n); }
            public void process(Block b, double end) { ends.add(end); final int o = kept.length, n = (int) b.getFrames() * 2; kept = java.util.Arrays.copyOf(kept, o + n); System.arraycopy(b.getData(), 0, kept, o, n); give(b, Math.max(0, kept.length / 2 - 700)); }
            public void finish(Block b) { give(b, kept.length / 2); }
        };
    }
    @Test public void nothingIsLostInTheChain() throws Exception {
        final List<Double> ends = java.util.Collections.synchronizedList(new ArrayList<>()); final AtomicInteger shapes = new AtomicInteger();
        final Track t = track(); t.setChain(late(ends, shapes)); t.openAt(item("a", new Made(44100, 1, BusTest::ramp)), 0); t.follow(item("b", new Made(44100, 1, i -> ramp(i + 44100)))); t.play();
        until("b", () -> t.getId().equals("b")); assertTrue("" + t.getPosition(), t.getPosition() < .2);
        until("the end", () -> t.getPhase() == Phase.over); final float[] s = ear.left(); assertEquals(88200, s.length);
        for (int i = 0; i < s.length; i++) assertEquals(i, frame(s[i]));
        assertEquals(1, shapes.get()); assertEquals(512 / 44100.0, ends.get(0), 1e-9); assertEquals(1.0, ends.get(ends.size() - 1), 1e-9); assertEquals(1, t.getPosition(), .001);
    }

    @Test public void whatIsBrokenSaysSo() throws Exception {
        final Track t = track(); t.openAt(Item.makeBus("x", () -> { throw com.akezhan.phone.Sounds.fail("nothing there"); }, bus), 0); t.play();
        until("trouble", () -> t.getTrouble() != null); assertTrue(t.getTrouble().getMessage().contains("nothing there")); assertEquals(Phase.idle, t.getPhase());
        final Made d = new Made(48000, 5, BusTest::ramp); d.breaks = 48000; t.openAt(item("y", d), 0);
        until("trouble in the middle", () -> t.getTrouble() != null); assertEquals(48000, ear.left().length); assertEquals(1, t.getPosition(), .01); assertTrue(d.closed);
        t.setChain(null); t.openAt(item("z", new Made(48000, 1, BusTest::ramp)), 0); until("the end", () -> t.getPhase() == Phase.over);
    }

    // ---- the network ----

    private static byte[] numbers(int n) { final byte[] b = new byte[n]; for (int i = 0; i < n; i++) b[i] = (byte) (i * 31 + (i >> 8) * 7 + (i >> 16)); return b; }

    /** A server of a few lines: /old is forbidden, everything else is the song, and its first two answers break off. */
    private static void answer(Socket c, byte[] all, AtomicInteger asked) {
        try (c) {
            final BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream())); final OutputStream out = c.getOutputStream(); final String first = in.readLine(); int from = 0;
            for (String l; (l = in.readLine()) != null && !l.isEmpty(); ) if (l.startsWith("Range: bytes=")) from = Integer.parseInt(l.substring(13, l.length() - 1));
            if (first == null) return;
            if (first.contains("/old")) { out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".getBytes()); return; }
            final int k = asked.incrementAndGet(), n = k <= 2 ? Math.min(300_000, all.length - from) : all.length - from;
            out.write(("HTTP/1.1 206 Partial Content\r\nContent-Length: " + (all.length - from) + "\r\nContent-Range: bytes " + from + "-" + (all.length - 1) + "/" + all.length + "\r\nConnection: close\r\n\r\n").getBytes());
            for (int i = 0; i < n; i += 20_000) { out.write(all, from + i, Math.min(20_000, n - i)); if (k == 1) Thread.sleep(3); }
        } catch (IOException | InterruptedException e) { /* they do not want more */ }
    }

    @Test public void aBadLineIsNotHeard() throws Exception {
        final byte[] all = numbers(3_000_000); final AtomicInteger asked = new AtomicInteger(), found = new AtomicInteger();
        final ServerSocket s = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")); final Thread door = new Thread(() -> { try { while (true) { final Socket c = s.accept(); new Thread(() -> answer(c, all, asked)).start(); } } catch (IOException e) { /* closed */ } }); door.setDaemon(true); door.start();
        final String root = "http://127.0.0.1:" + s.getLocalPort();
        final File f = File.createTempFile("net", ".part");
        final NetSource n = NetSource.makePathFind(f.getPath(), () -> Address.makeUrlAgent(root + (found.incrementAndGet() == 1 ? "/old" : "/song"), "Test/1"));
        n.setPatience(com.akezhan.swift.SwiftArray.of(.01, .02, .05));
        try {
            assertEquals(all.length, n.getSize()); assertFalse(f.exists());
            final byte[] b = new byte[40_000];
            // The end first, as with an MP4 whose index is there; then from the beginning.
            for (int at : new int[]{2_900_000, 0, 1_500_000, 200_000}) for (int k = at; k < Math.min(all.length, at + 400_000); ) { final int got = n.readAt(k, b, 0, b.length); assertTrue(got > 0); for (int i = 0; i < got; i++) if (b[i] != all[k + i]) fail("wrong at " + (k + i)); k += got; }
            assertEquals(-1, n.readAt(all.length, b, 0, 10)); until("all of it", () -> n.getLoaded() == 1);
            final int k = asked.get(); for (int at = 0; at < all.length; at += b.length) assertTrue(n.readAt(at, b, 0, b.length) > 0); assertEquals(k, asked.get());
        } finally { n.close(); }
        final NetSource gone = NetSource.makePathFind(f.getPath(), () -> Address.makeUrlAgent(root + "/old", "")); gone.setPatience(com.akezhan.swift.SwiftArray.of(.01));
        final Throwable w = com.akezhan.phone.Sounds.tries(() -> { gone.readAt(0, new byte[10], 0, 10); return null; }); assertNotNull(w); gone.close(); s.close();
    }

    @Test public void filesAreReadByTheKernel() throws Exception {
        final byte[] all = numbers(100_000); final File f = File.createTempFile("own", ".bin"); java.nio.file.Files.write(f.toPath(), all);
        final FileSource s = FileSource.makePath(f.getPath()); final byte[] b = new byte[5000];
        assertEquals(all.length, s.getSize()); assertEquals(5000, s.readAt(77_000, b, 0, 5000)); for (int i = 0; i < 5000; i++) assertEquals(all[77_000 + i], b[i]);
        assertEquals(-1, s.readAt(100_000, b, 0, 10)); s.close();
        assertTrue(com.akezhan.phone.Sounds.tries(() -> { FileSource.makePath(f.getPath() + "x"); return null; }).getMessage().contains("No such file"));
    }

    /** An error in the middle of the work must not take the app with it. */
    @Test public void aBrokenBusSaysSo() throws Exception {
        final Track t = track(); t.setChain(new SoundChain() { public void shapeRate(long r) {} public long getHeld() { return 0; } public void finish(Block b) {} public void process(Block b, double end) { throw new IllegalStateException("knob"); } });
        t.openAt(item("a", new Made(44100, 1, BusTest::ramp)), 0); t.play(); until("trouble", () -> t.getTrouble() != null); assertTrue(t.getIsBroken()); t.seek(.5); t.pause(); t.close();
    }
}
