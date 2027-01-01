package com.akezhan.phone;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import com.akezhan.swift.F1;

/** Who may be heard now, whether the headphones are in, and that the phone does not sleep while it plays. On the main thread. */
public final class Focus {
    private final Context context;
    private final F1<Long, Void> told;
    private final AudioManager audio;
    private final Handler main = new Handler(Looper.getMainLooper());
    private AudioFocusRequest request;
    private boolean asked, listens;
    private PowerManager.WakeLock processor;
    private WifiManager.WifiLock wifi;
    private final BroadcastReceiver noisy = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(i.getAction())) told.call(-3L); } };

    public Focus(Context c, F1<Long, Void> told) { context = c.getApplicationContext(); this.told = told; audio = context.getSystemService(AudioManager.class); }

    public boolean ask() {
        if (!listens) { listens = true; context.registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); }
        if (asked) return true;
        if (request == null) request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener(n -> {
                switch (n) {
                    case AudioManager.AUDIOFOCUS_GAIN: told.call(1L); break;
                    case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT: told.call(0L); break;
                    case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK: told.call(-2L); break;
                    case AudioManager.AUDIOFOCUS_LOSS: asked = false; told.call(-1L); break;
                    default: break;
                }
            }, main).build();
        asked = audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return asked;
    }

    public void leave() {
        if (listens) { listens = false; context.unregisterReceiver(noisy); }
        if (request != null) audio.abandonAudioFocusRequest(request);
        asked = false;
    }

    @SuppressWarnings("deprecation") public void awake(boolean on, boolean net) {
        try {
            if (processor == null) { processor = context.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "akehook:bus"); processor.setReferenceCounted(false); }
            if (wifi == null) { wifi = context.getSystemService(WifiManager.class).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "akehook:bus"); wifi.setReferenceCounted(false); }
            if (on) processor.acquire(); else if (processor.isHeld()) processor.release();
            if (on && net) wifi.acquire(); else if (wifi.isHeld()) wifi.release();
        } catch (SecurityException e) { /* Without the right it plays all the same, as long as the phone is awake. */ }
    }
}
