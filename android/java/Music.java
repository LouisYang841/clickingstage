// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.Manifest;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

final class Music {
    static final int REQUEST = 63;
    private final Lab host;
    private final Home home;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LinearLayout panel, controls;
    private final Switch toggle;
    private final TextView status;
    private final int[] labels = {R.string.sensitivity, R.string.amplitude, R.string.beat_offset};
    private final String[] keys = {"musicSense", "musicAmplitude", "musicOffset"};
    private final TextView[] names = new TextView[3];
    private final SeekBar[] sliders = new SeekBar[3];
    private volatile int sensitivity, offset;
    private volatile Capture capture;
    private boolean visible;
    private int bpm;

    Music(Home home) {
        this.home = home;
        host = home.a;
        prefs = host.getPreferences(0);
        panel = home.box(true);
        panel.setBackground(home.bg(android.graphics.Color.WHITE, 22));
        panel.setPadding(home.dp(20), home.dp(8), home.dp(20), home.dp(15));
        toggle = new Switch(host);
        toggle.setTextSize(17);
        toggle.setTextColor(Home.INK);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        home.add(panel, toggle, 48, 0);
        status = home.text("", 13, Home.MUTED, false);
        home.add(panel, status, -2, 0);
        controls = home.box(true);
        home.add(panel, controls, -2, 6);
        slider(0, 0, 100, 60);
        slider(1, 0, 200, 100);
        slider(2, -250, 250, 0);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !allowed()) {
                toggle.setChecked(false);
                host.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST);
                return;
            }
            sync();
        });
        refresh();
    }

    View view() { return panel; }

    private void slider(int i, int min, int max, int initial) {
        names[i] = home.text("", 14, Home.INK, true);
        SeekBar bar = sliders[i] = home.slider(min, max, prefs.getInt(keys[i], initial), "");
        TextView value = home.control(controls, names[i], bar);
        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int n, boolean user) {
                value.setText(i == 2 ? (n > 0 ? "+" : "") + n + " ms" : n + "%");
                if (i == 0) sensitivity = n;
                if (i == 2) offset = n;
                if (user) prefs.edit().putInt(keys[i], n).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        };
        bar.setOnSeekBarChangeListener(listener);
        listener.onProgressChanged(bar, bar.getProgress(), false);
    }

    void refresh() {
        toggle.setText("♫  " + host.tr(R.string.music));
        controls.setVisibility(toggle.isChecked() ? View.VISIBLE : View.GONE);
        for (int i = 0; i < labels.length; i++) {
            names[i].setText(host.tr(labels[i]));
            sliders[i].setContentDescription(host.tr(labels[i]));
        }
        showStatus();
    }

    private void showStatus() {
        boolean active = capture != null;
        status.setTextColor(active ? Home.VIOLET : Home.MUTED);
        status.setText(!toggle.isChecked() ? host.tr(R.string.music_hint)
            : !active ? host.tr(R.string.music_paused)
            : bpm > 0 ? host.tr(R.string.music_bpm, bpm)
            : host.tr(bpm == 0 ? R.string.music_wait : R.string.music_listening));
    }

    private boolean allowed() {
        return host.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    void permissionResult() {
        if (allowed())
            toggle.setChecked(true);
        else
            Toast.makeText(host, host.tr(R.string.music_denied), Toast.LENGTH_LONG).show();
    }

    void visible(boolean value) {
        visible = value;
        sync();
    }

    void sync() {
        if (toggle.isChecked() && !allowed()) {
            toggle.setChecked(false);
            return;
        }
        if (toggle.isChecked() && (visible || host.floating != null)) {
            if (capture == null) {
                bpm = 0;
                capture = new Capture();
                capture.start();
            }
        } else {
            stop();
        }
        refresh();
    }

    void stop() {
        Capture old = capture;
        capture = null;
        if (old != null)
            old.quit();
    }

    // Poll snapshots on one worker, independent of either GL surface's frame rate.
    private final class Capture extends HandlerThread {
        private Visualizer visualizer;
        private final Runnable sample = this::poll;
        private Handler handler;
        private byte[] samples;
        private final float[] beat = new float[2];
        private long lastTick = -1;
        private int rate, lastStatus = Integer.MIN_VALUE;

        Capture() { super("clickingStage-music"); }

        @Override public void run() {
            try {
                super.run();
            } catch (RuntimeException | LinkageError error) {
                main.post(() -> {
                    if (capture != this) return;
                    toggle.setChecked(false);
                    Reports.error(host, host.tr(R.string.music_error), error);
                });
            } finally {
                if (visualizer != null)
                    visualizer.release();
            }
        }

        private void check(int code, String step) {
            if (code != Visualizer.SUCCESS)
                throw new IllegalStateException("Visualizer." + step + " failed (" + code + ")");
        }

        @Override protected void onLooperPrepared() {
            handler = new Handler(Looper.myLooper());
            if (capture != this) {
                quit();
                return;
            }
            visualizer = new Visualizer(0);
            if (!visualizer.getEnabled()) {
                int[] range = Visualizer.getCaptureSizeRange();
                check(visualizer.setCaptureSize(Math.min(4096, range[1])), "setCaptureSize");
                check(visualizer.setEnabled(true), "setEnabled");
            }
            samples = new byte[visualizer.getCaptureSize()];
            rate = visualizer.getSamplingRate() / 1000;
            handler.post(sample);
        }

        private void poll() {
            if (capture != this) return;
            long tick = SystemClock.uptimeMillis() / 16;
            if (tick != lastTick) {
                lastTick = tick;
                check(visualizer.getWaveForm(samples), "getWaveForm");
                int detected = Motion.analyze(samples, rate, tick, sensitivity, offset, beat);
                if (detected < -1)
                    throw new IllegalStateException("Unsupported Visualizer format: " + rate + " Hz, " + samples.length);
                float strength = beat[0], interval = beat[1];
                if (lastStatus != detected || strength > 0) {
                    lastStatus = detected;
                    main.post(() -> {
                        if (capture != this) return;
                        if (bpm != detected) {
                            bpm = detected;
                            showStatus();
                        }
                        float amplitude = sliders[1].getProgress() / 100f;
                        if (strength <= 0 || amplitude == 0) return;
                        if (visible && host.preview != null)
                            host.preview.beat(strength, interval, amplitude);
                        if (host.floating != null)
                            host.floating.beat(strength, interval, amplitude);
                    });
                }
            }
            handler.postAtTime(sample, (tick + 1) * 16);
        }
    }
}
