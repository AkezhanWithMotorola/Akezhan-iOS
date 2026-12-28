package com.akezhan.media;

import static org.junit.Assert.*;

import com.akezhan.swift.SwiftArray;
import com.akezhan.swift.sys.Queue;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The players of iOS over the bus. Everything here happens on one thread which stands for the main one, as in an app. */
public class PlayersTest {
    private final ScheduledExecutorService main = new ScheduledThreadPoolExecutor(1);
    private volatile Thread there; private Queue.Main old;
    private final BusTest.Ear ear = new BusTest.Ear(); private final Bus bus = Bus.make();
    @Before public void begin() throws Exception {
        old = Queue.main; main.submit(() -> there = Thread.currentThread()).get(); bus.setSpeaker(ear);
        Queue.main = new Queue.Main() { @Override public void run(Runnable r, double after) { main.schedule(r, (long) (after * 1e6), TimeUnit.MICROSECONDS); } @Override public boolean here() { return Thread.currentThread() == there; } };
        // /a is a second of .1, /b half a second of .2, /none is not there
        Recordings.setOpens(u -> { final String p = u.getPath(); if (p.equals("/none")) throw com.akezhan.phone.Sounds.fail("no such file"); final double v = p.equals("/a") ? .1 : .2; return new BusTest.Made(44100, p.equals("/a") ? 1 : .5, i -> v); });
    }
    @After public void end() { Recordings.setOpens(null); Queue.main = old; main.shutdownNow(); }
    private interface Work<T> { T now() throws Exception; }
    private <T> T on(Work<T> w) throws Exception { return main.submit(w::now).get(5, TimeUnit.SECONDS); }
    private void until(String what, BusTest.Is is) throws Exception { for (int i = 0; i < 4000; i++) { if (on(is::now)) return; Thread.sleep(2); } fail("in vain: " + what); }
    private static AVPlayerItem song(String p) { return AVPlayerItem.makeUrl(URI.create("file://" + p)); }

    @Test public void aQueueWithoutAGap() throws Exception {
        final List<String> ended = Collections.synchronizedList(new ArrayList<>()); final List<Double> ticks = Collections.synchronizedList(new ArrayList<>());
        final AVPlayer p = on(() -> AVPlayer.makeItemsBus(SwiftArray.of(song("/a"), song("/b"), song("/a")), bus));
        on(() -> { p.setDidPlayToEnd(i -> { ended.add(i.getUrl().getPath()); return null; }); p.addPeriodicTimeObserverForIntervalUsing(CMTime.makeSecondsPreferredTimescale(.01, 600), t -> { ticks.add(t.getSeconds()); return null; }); return null; });
        assertSame(AVPlayerTimeControlStatus.paused, on(p::getTimeControlStatus)); on(() -> { p.play(); return null; });
        until("it plays", () -> p.getTimeControlStatus() == AVPlayerTimeControlStatus.playing); assertEquals(1, on(() -> p.getCurrentItem().getDuration().getSeconds()), 0); assertSame(AVPlayerStatus.readyToPlay, on(p::getStatus));
        until("all three", () -> ended.size() == 3); assertEquals(List.of("/a", "/b", "/a"), ended); assertEquals(0, on(p::getRate), 0);
        final float[] s = ear.left(); assertEquals(44100 * 5 / 2, s.length); for (int i = 0; i < s.length; i++) assertEquals(i < 44100 || i >= 66150 ? .1f : .2f, s[i], 0);
        assertTrue("" + ticks, ticks.size() > 10 && ticks.stream().allMatch(t -> t >= 0 && t <= 1)); on(() -> { p.close(); return null; });
    }

    @Test public void soundsAgainAndAgain() throws Exception {
        final List<Boolean> done = Collections.synchronizedList(new ArrayList<>());
        final AVAudioPlayer p = on(() -> AVAudioPlayer.makeContentsOfBus(URI.create("file:///b"), bus)); final AVAudioPlayerDelegate d = (x, ok) -> done.add(ok);
        on(() -> { p.setDelegate(d); p.setNumberOfLoops(2); return p.play(); }); until("the end", () -> done.size() == 1); assertEquals(3 * 22050, ear.left().length); assertFalse(on(p::getIsPlaying)); assertEquals(0, on(p::getCurrentTime), 0); assertEquals(.5, on(p::getDuration), 0);
        on(() -> { p.setNumberOfLoops(0); p.setCurrentTime(.25); return p.play(); }); until("the end again", () -> done.size() == 2); assertEquals(3 * 22050 + 11025, ear.left().length, 2); on(() -> { p.close(); return null; });
    }

    @Test public void placesAndOtherSongs() throws Exception {
        final AVPlayer p = on(() -> AVPlayer.makeItemsBus(SwiftArray.of(song("/a")), bus)); final List<Boolean> done = Collections.synchronizedList(new ArrayList<>());
        on(() -> { p.seekToCompletionHandler(CMTime.makeValueTimescale(3, 4), ok -> { done.add(ok); return null; }); p.play(); return null; }); until("the end", () -> p.getRate() == 0); assertEquals(11025, ear.left().length); assertEquals(List.of(true), done);
        on(() -> { p.replaceCurrentItemWith(song("/b")); p.play(); return null; }); until("the other one", () -> p.getRate() == 0); assertEquals(11025 + 22050, ear.left().length);
        final AVPlayerItem none = song("/none"); on(() -> { p.replaceCurrentItemWith(none); p.play(); return null; }); until("it says so", () -> none.getStatus() == AVPlayerItemStatus.failed); assertSame(AVPlayerStatus.failed, on(p::getStatus)); assertSame(AVPlayerTimeControlStatus.paused, on(p::getTimeControlStatus)); on(() -> { p.close(); return null; });
    }

    @Test public void moments() {
        assertEquals(1.5, CMTime.makeValueTimescale(900, 600).getSeconds(), 0); assertEquals(CMTime.makeSecondsPreferredTimescale(1.5, 600), CMTime.makeValueTimescale(900, 600));
        assertFalse(CMTime.makeSecondsPreferredTimescale(Double.NaN, 600).getIsValid()); assertTrue(Double.isNaN(CMTime.makeValueTimescale(1, 0).getSeconds()));
    }
}
