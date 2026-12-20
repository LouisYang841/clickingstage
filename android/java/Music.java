// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.Manifest;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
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
    static final int REQUEST = 63, SHARE = 64;
    private boolean playback, waiting;
    private Intent consent;
    private PlaybackService.Request request;
    private final Button pcmButton, visualizerButton;
    private final Lab host;
    private final Home home;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LinearLayout panel, controls;
    private final Switch toggle, neuralSwitch;
    private volatile boolean useNeural;
    private final TextView status;
    private final int[] labels = {R.string.sensitivity, R.string.amplitude, R.string.beat_offset};
    private final String[] keys = {"musicSense", "musicAmplitude", "musicOffset"};
    private final TextView[] names = new TextView[3];
    private final SeekBar[] sliders = new SeekBar[3];
    private volatile int sensitivity, offset;
    private volatile float amplitude;
    private volatile Capture capture;
    private volatile boolean visible;
    private final Waveform wave;
    private boolean noSignal;
    private final MusicSessions sessions;
    private int source;
    private int bpm, confidence;

    Music(Home home) {
        this.home = home;
        host = home.a;
        prefs = host.getPreferences(0);
        sessions = new MusicSessions(host);
        panel = home.box(true);
        panel.setBackground(home.bg(android.graphics.Color.WHITE, 22));
        panel.setPadding(home.dp(20), home.dp(8), home.dp(20), home.dp(15));
        toggle = new Switch(host);
        toggle.setTextSize(17);
        toggle.setTextColor(Home.INK);
        toggle.setGravity(Gravity.CENTER_VERTICAL);
        toggle.setTypeface(android.graphics.Typeface.create("sans-serif-medium", 0));
        home.add(panel, toggle, 48, 0);
        playback = prefs.getBoolean("playbackCapture", true);
        LinearLayout modes = home.box(false);
        home.add(panel, modes, 40, 0);
        pcmButton = home.button("", true);
        visualizerButton = home.button("Visualizer", false);
        home.flex(modes, pcmButton, 0);
        home.flex(modes, visualizerButton, 6);
        pcmButton.setOnClickListener(v -> mode(true));
        visualizerButton.setOnClickListener(v -> mode(false));
        neuralSwitch = new Switch(host);
        neuralSwitch.setTextSize(14);
        neuralSwitch.setTextColor(Home.INK);
        useNeural = prefs.getBoolean("musicBeatNet", true);
        neuralSwitch.setChecked(useNeural);
        home.add(panel, neuralSwitch, 48, 3);
        neuralSwitch.setOnCheckedChangeListener((button, checked) -> {
            useNeural = checked;
            prefs.edit().putBoolean("musicBeatNet", checked).apply();
            resetMeter();
        });
        status = home.text("", 13, Home.MUTED, false);
        home.add(panel, status, -2, 8);
        controls = home.box(true);
        home.add(panel, controls, -2, 6);
        wave = new Waveform(home);
        home.add(controls, wave, 56, 4);
        wave.setOnClickListener(v -> chooseSession());
        slider(0, 0, 100, 60);
        slider(1, 0, 200, 100);
        slider(2, -250, 250, 0);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !allowed()) {
                toggle.setChecked(false);
                host.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST);
                return;
            }
            if (checked && playback) {
                waiting = true;
                try {
                    host.startActivityForResult(host.getSystemService(MediaProjectionManager.class)
                        .createScreenCaptureIntent(), SHARE);
                } catch (RuntimeException ex) {
                    failed(ex);
                }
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
                if (i == 1) amplitude = n / 100f;
                if (i == 2) offset = n;
                if (user) prefs.edit().putInt(keys[i], n).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        };
        bar.setOnSeekBarChangeListener(listener);
        listener.onProgressChanged(bar, bar.getProgress(), false);
    }

    private void resetMeter() {
        wave.clear();
        bpm = confidence = 0;
        showStatus();
    }

    private void mode(boolean pcm) {
        if (pcm == playback) return;
        toggle.setChecked(false);
        playback = pcm;
        prefs.edit().putBoolean("playbackCapture", pcm).apply();
        refresh();
    }

    private void style(Button button, boolean selected) {
        button.setSelected(selected);
        button.setTextColor(selected ? android.graphics.Color.WHITE : Home.VIOLET);
        button.setBackground(home.ripple(selected ? Home.VIOLET : 0xffebe9ff, 15));
    }

    void refresh() {
        neuralSwitch.setText(host.tr(R.string.music_neural));
        neuralSwitch.setVisibility(playback ? View.VISIBLE : View.GONE);
        pcmButton.setText(host.tr(R.string.playback_mode));
        style(pcmButton, playback);
        style(visualizerButton, !playback);
        wave.setClickable(!playback);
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
        wave.setContentDescription(host.tr(playback ? R.string.playback_wave : R.string.music_session));
        status.setTextColor(active ? Home.VIOLET : Home.MUTED);
        status.setText(!toggle.isChecked() ? host.tr(playback ? R.string.playback_hint : R.string.music_hint)
            : playback && !active ? host.tr(R.string.playback_starting)
            : !active ? host.tr(R.string.music_paused)
            : noSignal ? host.tr(playback ? R.string.playback_flat : R.string.music_flat)
            : bpm > 0 ? host.tr(R.string.music_bpm, bpm, confidence)
            : bpm == 0 ? host.tr(R.string.music_wait) : host.tr(R.string.music_listening, confidence));
    }

    private void select(int id) {
        if (id == source) return;
        stop();
        source = id;
        sync();
    }

    private void chooseSession() {
        EditText input = new EditText(host);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        input.setHint("0");
        input.setText(String.valueOf(source == 0 ? sessions.candidate : source));
        input.selectAll();
        new android.app.AlertDialog.Builder(host)
            .setTitle(host.tr(R.string.music_session))
            .setMessage(host.tr(R.string.music_source_hint))
            .setView(input)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                int id;
                try { id = Integer.parseInt(input.getText().toString()); }
                catch (NumberFormatException invalid) { return; }
                if (id >= 0 && toggle.isChecked()) select(id);
            }).show();
    }

    String label(int id) { return host.tr(id); }

    void shareResult(int result, Intent data) {
        if (!waiting) return;
        waiting = false;
        if (result != android.app.Activity.RESULT_OK || data == null) {
            toggle.setChecked(false);
            return;
        }
        consent = data;
        sync();
    }

    void ready(PlaybackService.Request token, MediaProjection projection) {
        if (token != request) return;
        bpm = confidence = 0;
        capture = new Capture(0, projection);
        capture.start();
        showStatus();
    }

    void ended(PlaybackService.Request token) {
        if (token == request) toggle.setChecked(false);
    }

    void failed(Throwable ex) {
        toggle.setChecked(false);
        Reports.error(host, host.tr(R.string.music_error), ex);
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
        if (!value) wave.clear();
        sync();
    }

    void sync() {
        if (toggle.isChecked() && !allowed()) {
            toggle.setChecked(false);
            return;
        }
        sessions.listen(toggle.isChecked() && !playback);
        if (playback && toggle.isChecked()) {
            if (consent != null && visible) {
                request = new PlaybackService.Request(this, consent);
                consent = null;
                try { request.start(host); }
                catch (RuntimeException ex) { failed(ex); }
            } else if (request != null && !visible && host.floating == null) {
                toggle.setChecked(false);
                return;
            }
            refresh();
            return;
        }
        if (!toggle.isChecked()) source = 0;
        if (toggle.isChecked() && (visible || host.floating != null)) {
            if (capture == null) {
                bpm = confidence = 0;
                capture = new Capture(source, null);
                capture.start();
            }
        } else {
            // Never reattach to a player automatically on resume.
            source = 0;
            stop();
        }
        refresh();
    }

    void destroy() {
        sessions.listen(false);
        stop();
    }

    private void stop() {
        waiting = false;
        consent = null;
        Capture old = capture;
        capture = null;
        wave.clear();
        noSignal = false;
        if (old != null) {
            old.quit();
            Motion.beat(0, 0, 0, 0, 0, 0);
        }
        if (request != null) {
            request.cancel();
            request = null;
        }
    }

    // Poll snapshots on one worker, independent of either GL surface's frame rate.
    private final class Capture extends HandlerThread {
        private Visualizer visualizer;
        private final Runnable sample = this::poll;
        private Handler handler;
        private byte[] samples;
        private final float[] beat = new float[5];
        private boolean neural;
        private long lastTick = -1, lastColumn = -1, flatSince = -1, nextCheck;
        private boolean missing, marked;
        private int peak;
        private final android.media.AudioManager audio = host.getSystemService(android.media.AudioManager.class);
        private int rate, lastConfidence, lastStatus = Integer.MIN_VALUE;

        private final int session;
        private final MediaProjection projection;
        private PlaybackInput input;
        Capture(int session, MediaProjection projection) {
            super("clickingStage-music");
            this.session = session;
            this.projection = projection;
        }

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
                if (input != null) input.close();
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
            if (projection != null) {
                neural = useNeural;
                input = new PlaybackInput(projection, neural);
                samples = new byte[1024];
                java.util.Arrays.fill(samples, (byte)128);
                rate = PlaybackInput.RATE;
                input.start();
                handler.post(sample);
                return;
            }
            visualizer = new Visualizer(session);
            if (!visualizer.getEnabled()) {
                int[] range = Visualizer.getCaptureSizeRange();
                check(visualizer.setCaptureSize(Math.min(4096, range[1])), "setCaptureSize");
                check(visualizer.setEnabled(true), "setEnabled");
            }
            samples = new byte[visualizer.getCaptureSize()];
            rate = visualizer.getSamplingRate() / 1000;
            handler.post(sample);
        }

        private float meter(long tick, boolean pulse) {
            int sum = 0, squares = 0;
            int low = 255, high = 0;
            for (byte b : samples) {
                int value = b & 255;
                sum += value;
                squares += value * value;
                low = Math.min(low, value);
                high = Math.max(high, value);
            }
            float mean = (float)sum / samples.length;
            float rms = (float)Math.sqrt(Math.max(0, (float)squares / samples.length - mean*mean)) / 128f;
            int range = high - low;
            if (range > 0) {
                flatSince = -1;
                missing = false;
            } else if (flatSince < 0) {
                flatSince = tick;
            } else if (tick - flatSince >= (neural ? 100 : 125) && tick >= nextCheck) {
                nextCheck = tick + (neural ? 50 : 63);
                missing = audio != null && audio.isMusicActive();
            }
            if (!visible) {
                peak = 0;
                marked = false;
                return rms;
            }
            peak = Math.max(peak, range);
            marked |= pulse;
            if (tick / 2 == lastColumn) return rms;
            lastColumn = tick / 2;
            int level = peak;
            boolean dot = marked;
            peak = 0;
            marked = false;
            main.post(() -> {
                if (capture == this && visible) wave.append(level, dot);
            });
            return rms;
        }

        private void poll() {
            if (capture != this) return;
            boolean wanted = input != null && useNeural;
            if (wanted != neural && input != null && input.betweenFrames()) {
                neural = wanted;
                input.resize(neural);
                Motion.resetAnalyzer();
                java.util.Arrays.fill(samples, (byte)128);
                lastTick = lastColumn = flatSince = -1;
                nextCheck = 0;
                lastStatus = Integer.MIN_VALUE;
                missing = marked = false;
                peak = 0;
            }
            long tick = SystemClock.uptimeMillis() / (neural ? 20 : 16);
            if (input != null) {
                if (!input.read(samples)) {
                    handler.postDelayed(sample, 4);
                    return;
                }
                // Timestamp contiguous PCM by frames, independent of scheduler jitter.
                if (lastTick >= 0 && tick - lastTick < 12) tick = lastTick + 1;
            } else if (tick != lastTick) {
                check(visualizer.getWaveForm(samples), "getWaveForm");
            }
            if (tick != lastTick) {
                lastTick = tick;
                int detected = neural ? Motion.neural(input.hop, sensitivity, offset, beat)
                    : Motion.analyze(samples, rate, tick, sensitivity, offset, beat);
                if (detected < -1)
                    throw new IllegalStateException("Unsupported audio format: " + rate + " Hz, " + samples.length);
                float strength = beat[0], interval = beat[1];
                boolean wasMissing = missing;
                float rms = meter(tick, strength > 0);
                if (capture != this) return;
                Motion.beat(strength, interval, amplitude, detected, rms, neural ? beat[4] : 0);
                boolean flat = missing;
                int score = Math.round(100 * beat[2]);
                if (lastStatus != detected || score != lastConfidence || wasMissing != flat) {
                    lastStatus = detected;
                    lastConfidence = score;
                    main.post(() -> {
                        if (capture != this) return;
                        if (bpm != detected || noSignal != flat || confidence != score) {
                            confidence = score;
                            noSignal = flat;
                            bpm = detected;
                            showStatus();
                        }
                    });
                }
            }
            if (input != null) handler.post(sample);
            else handler.postAtTime(sample, (tick + 1) * 16);
        }
    }
}
