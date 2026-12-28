package com.akezhan.phone;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaDataSource;
import android.media.MediaExtractor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import com.akezhan.swift.F0;
import com.akezhan.swift.sys.Linux;
import com.akezhan.swift.sys.Queue;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Where the player in Swift touches Android. */
public final class Sounds {
    private Sounds() {}

    /** Gives Swift the kernel and the main thread of the phone. Once, before anything else. */
    public static void start() {
        if (Queue.main != null) return;
        Linux.kernel = new AndroidKernel();
        final Handler h = new Handler(Looper.getMainLooper());
        Queue.main = new Queue.Main() {
            @Override public void run(Runnable work, double after) { h.postDelayed(work, (long) (after * 1000)); }
            @Override public boolean here() { return Looper.myLooper() == Looper.getMainLooper(); }
        };
    }

    public static Throwable tries(F0<Void> f) { try { f.call(); return null; } catch (Exception | OutOfMemoryError | LinkageError e) { return e; } }
    @SuppressWarnings("unchecked") private static <E extends Throwable> RuntimeException as(Throwable e) throws E { throw (E) e; }
    public static RuntimeException fail(String what) { throw as(new IOException(what)); }

    public static void letGo(com.akezhan.swift.sys.Lock l) { while (l.isHeldByCurrentThread()) l.unlock(); }

    public static int file(Context c, String address) {
        try (ParcelFileDescriptor f = c.getContentResolver().openFileDescriptor(Uri.parse(address), "r")) {
            if (f == null) throw new IOException("no file: " + Uri.parse(address).getScheme());
            // The number is kept by the kernel for us after [f] is closed.
            return Linux.number(ParcelFileDescriptor.dup(f.getFileDescriptor()));
        } catch (IOException e) { throw as(e); }
    }

    public static void open(MediaExtractor e, MediaDataSource s) { try { e.setDataSource(s); } catch (IOException x) { throw as(x); } }
    public static void close(MediaDataSource s) { try { s.close(); } catch (IOException x) { throw as(x); } }
    public static MediaCodec decoder(String mime) { try { return MediaCodec.createDecoderByType(mime); } catch (IOException x) { throw as(x); } }

    public static void shorts(ByteBuffer b, int from, int count, short[] into) {
        final ByteBuffer d = b.duplicate().order(ByteOrder.nativeOrder()); d.position(from); d.asShortBuffer().get(into, 0, count);
    }
    /** Every way in which a phone writes sound down but 16 bits. */
    public static void floats(ByteBuffer b, int from, int count, float[] into, int kind) {
        final ByteBuffer d = b.duplicate().order(ByteOrder.nativeOrder()); d.position(from);
        switch (kind) {
            case AudioFormat.ENCODING_PCM_FLOAT: d.asFloatBuffer().get(into, 0, count); break;
            case AudioFormat.ENCODING_PCM_8BIT: for (int i = 0; i < count; i++) into[i] = ((d.get() & 255) - 128) / 128f; break;
            case 21: for (int i = 0; i < count; i++) into[i] = ((d.get() & 255) | (d.get() & 255) << 8 | d.get() << 16) / 8388608f; break;
            case 22: for (int i = 0; i < count; i++) into[i] = d.getInt() / 2147483648f; break;
            default: throw as(new IOException("sound of the kind " + kind));
        }
    }

    public static AudioTrack track(int rate, int frames, int session) {
        final AudioFormat f = new AudioFormat.Builder().setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build();
        final int least = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT);
        final AudioTrack t = new AudioTrack.Builder().setAudioFormat(f).setSessionId(session).setTransferMode(AudioTrack.MODE_STREAM)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setBufferSizeInBytes(Math.max(least * 2, frames * 8)).build();
        if (t.getState() != AudioTrack.STATE_INITIALIZED) { t.release(); throw as(new IOException("no AudioTrack for " + rate)); }
        // Short sounds would never begin if the whole room had to be filled first.
        if (Build.VERSION.SDK_INT >= 31) t.setStartThresholdInFrames(Math.max(1, Math.min(rate / 20, t.getBufferSizeInFrames())));
        return t;
    }
    public static long session(Context c) { return c.getSystemService(AudioManager.class).generateAudioSessionId(); }
}
