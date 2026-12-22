// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.Manifest;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

final class Music {
    static final int REQUEST = 63, SHARE = 64;
    private boolean waiting;
    private Intent consent;
    private PlaybackService.Request request;
    private final Lab host;
    private final Home home;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SharedPreferences prefs;
    private final LinearLayout panel, controls;
    private final Switch toggle;
    private static final int[] MODELS = {BeatBudget.LIVE, BeatBudget.BEATNET, BeatBudget.SPECTRUM};
    private final TextView[] averages = new TextView[MODELS.length];
    private final TextView[] badges = new TextView[MODELS.length];
    private final TextView[] modelHints = new TextView[MODELS.length];
    private final TextView warning;
    private final boolean[] overBudget = new boolean[MODELS.length];
    private static final int WARNING_RED = 0xffcb233b;
    private final RadioButton[] options = new RadioButton[MODELS.length];
    private final BeatBudget[] costs = new BeatBudget[MODELS.length];
    private static final String COST = "analysisTime.v1.";
    private volatile int selectedModel;
    private final TextView status;
    private final int[] labels = {R.string.sensitivity, R.string.amplitude, R.string.beat_offset,
        R.string.music_stability, R.string.music_spacing, R.string.beat_dynamics,
        R.string.bass_boost, R.string.energy_window, R.string.energy_search, R.string.downbeat_boost,
        R.string.spectrum_suppression};
    private final String[] keys = {"musicSense", "musicAmplitude", "musicOffset", "musicStability", "musicSpacing", "beatDynamics",
        "beatBass", "energyWindow5ms", "energySearch10ms", "downbeatBoost", "spectrumSuppression"};
    private final TextView[] names = new TextView[labels.length];
    private final SeekBar[] sliders = new SeekBar[labels.length];
    private volatile int sensitivity, offset, stability, spacing, suppression;
    private final LinearLayout advanced, dynamicsPanel;
    private final TextView dynamicsTitle, dynamicsAction;
    private boolean dynamicsExpanded;
    private final TextView filterHint;
    private final Button resetFilter, resetMotion, resetDynamics;
    private final TextView dynamicsHint;
    private static final int DEFAULT_AMPLITUDE = 100, DEFAULT_OFFSET = 0;
    private static final int[] DYNAMICS_DEFAULTS = {65, 50, 10, 10, 50};
    private volatile int durationMs, searchMs, bass;
    private volatile float amplitude, dynamics, downbeatBoost;
    private volatile Capture capture;
    private volatile boolean visible;
    private final Waveform wave;
    private boolean noSignal;
    private int bpm, confidence;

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
        selectedModel = prefs.getInt("musicDetector", BeatBudget.LIVE);
        if (indexOf(selectedModel) < 0) selectedModel = BeatBudget.LIVE;
        FrameLayout hints = new FrameLayout(host);
        hints.setPadding(home.dp(8), home.dp(7), home.dp(8), home.dp(7));
        hints.setBackground(home.bg(0xfff6f6fc, 10));
        for (int i = 0; i < MODELS.length; i++) {
            final int model = MODELS[i];
            LinearLayout row = home.box(false);
            home.add(panel, row, -2, 0);
            RadioButton option = options[i] = new RadioButton(host);
            option.setTextSize(15);
            option.setMinHeight(home.dp(48));
            option.setPadding(home.dp(8), 0, home.dp(8), 0);
            option.setButtonTintList(android.content.res.ColorStateList.valueOf(Home.VIOLET));
            option.setBackground(home.ripple(android.graphics.Color.TRANSPARENT, 12));
            row.addView(option, new LinearLayout.LayoutParams(0, -2, 1));
            int ink = model == BeatBudget.LIVE ? 0xff994709
                    : model == BeatBudget.BEATNET ? Home.VIOLET : 0xff17664e;
            int fill = model == BeatBudget.LIVE ? 0xffffefdc
                    : model == BeatBudget.BEATNET ? 0xffefedff : 0xffe0f6ed;
            TextView badge = badges[i] = home.text("", 11, ink, true);
            badge.setBackground(home.bg(fill, 12));
            badge.setPadding(home.dp(7), home.dp(2), home.dp(7), home.dp(2));
            TextView average = averages[i] = home.text("", 13, Home.MUTED, false);
            average.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            // Stack the badge above the timing in narrow windows, within the 48dp row.
            LinearLayout details = new LinearLayout(host) {
                @Override protected void onMeasure(int width, int height) {
                    int available = MeasureSpec.getSize(width);
                    setOrientation(available < home.dp(410) ? VERTICAL : HORIZONTAL);
                    super.onMeasure(width, height);
                }
            };
            details.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            details.setMinimumHeight(home.dp(48));
            details.setOnClickListener(v -> option.performClick());
            details.setFocusable(false);
            details.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            details.addView(badge, -2, -2);
            average.setPaddingRelative(home.dp(8), 0, 0, 0);
            details.addView(average, -2, -2);
            row.addView(details, new LinearLayout.LayoutParams(-2, -2));
            // Invisible hints still participate in measurement, keeping the card stable.
            TextView hint = modelHints[i] = home.text("", 12, Home.MUTED, false);
            hint.setGravity(Gravity.CENTER_VERTICAL);
            hints.addView(hint, -1, -1);
            costs[i] = new BeatBudget(prefs.getLong(COST + model, 0),
                prefs.getLong(COST + model + ".count", 0));
            option.setOnClickListener(v -> {
                prefs.edit().putInt("musicDetector", model).apply();
                selectModel(model);
            });
        }
        home.add(panel, hints, -2, 4);
        warning = home.text("", 12, WARNING_RED, false);
        home.add(panel, warning, -2, 4);
        status = home.text("", 13, Home.MUTED, false);
        home.add(panel, status, -2, 8);
        controls = home.box(true);
        home.add(panel, controls, -2, 6);
        wave = new Waveform(home);
        home.add(controls, wave, 56, 4);
        slider(0, 0, 100, 60);
        advanced = home.box(true);
        home.add(controls, advanced, -2, 0);
        slider(3, 0, 100, 50);
        slider(4, 1, 20, 5);
        slider(10, 0, 100, 50);
        filterHint = home.text("", 13, Home.MUTED, false);
        home.add(advanced, filterHint, -2, 0);
        resetFilter = home.button("", false);
        home.add(advanced, resetFilter, 40, 6);
        resetFilter.setOnClickListener(v -> {
            int index = filterIndex();
            int initial = index == 4 ? 5 : 50;
            sliders[index].setProgress(initial);
            sliders[0].setProgress(60);
            prefs.edit().putInt(keys[index], initial).putInt(keys[0], 60).apply();
        });
        slider(1, 0, 200, DEFAULT_AMPLITUDE);
        slider(2, -250, 250, DEFAULT_OFFSET);
        resetMotion = home.button("", false);
        home.add(controls, resetMotion, 40, 8);
        resetMotion.setOnClickListener(v -> {
            sliders[1].setProgress(DEFAULT_AMPLITUDE);
            sliders[2].setProgress(DEFAULT_OFFSET);
            prefs.edit().remove(keys[1]).remove(keys[2]).apply();
        });
        LinearLayout header = home.box(false);
        header.setBackground(home.ripple(android.graphics.Color.TRANSPARENT, 12));
        header.setFocusable(true);
        home.add(controls, header, 48, 8);
        dynamicsTitle = home.text("", 15, Home.INK, true);
        dynamicsTitle.setGravity(Gravity.CENTER_VERTICAL);
        home.flex(header, dynamicsTitle, 0);
        dynamicsAction = home.text("", 14, Home.VIOLET, true);
        header.addView(dynamicsAction);
        dynamicsPanel = home.box(true);
        home.add(controls, dynamicsPanel, -2, 0);
        dynamicsExpanded = prefs.getBoolean("dynamicsExpanded", false);
        header.setOnClickListener(v -> {
            dynamicsExpanded = !dynamicsExpanded;
            prefs.edit().putBoolean("dynamicsExpanded", dynamicsExpanded).apply();
            updateDynamicsPanel();
            if (dynamicsExpanded) {
                dynamicsPanel.post(() -> {
                    if (!dynamicsPanel.isShown()) return;
                    int height = Math.min(dynamicsPanel.getHeight(), home.dp(300));
                    dynamicsPanel.requestRectangleOnScreen(new android.graphics.Rect(
                        0, -header.getHeight(), dynamicsPanel.getWidth(), height));
                });
            }
        });
        slider(5, 0, 100, DYNAMICS_DEFAULTS[0]);
        slider(6, 0, 100, DYNAMICS_DEFAULTS[1]);
        slider(7, 4, 16, DYNAMICS_DEFAULTS[2]); // 20–80 ms
        slider(8, 8, 18, DYNAMICS_DEFAULTS[3]); // 80–180 ms
        slider(9, 0, 100, DYNAMICS_DEFAULTS[4]);
        dynamicsHint = home.text("", 13, Home.MUTED, false);
        home.add(dynamicsPanel, dynamicsHint, -2, 4);
        resetDynamics = home.button("", false);
        home.add(dynamicsPanel, resetDynamics, 40, 8);
        resetDynamics.setOnClickListener(v -> {
            SharedPreferences.Editor edit = prefs.edit();
            for (int j = 0; j < DYNAMICS_DEFAULTS.length; j++) {
                sliders[5 + j].setProgress(DYNAMICS_DEFAULTS[j]);
                edit.remove(keys[5 + j]);
            }
            edit.apply();
        });
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (checked && !allowed()) {
                toggle.setChecked(false);
                host.requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST);
                return;
            }
            if (checked) {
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

    private static final int[] FILTER_SLIDERS = {3, 4, 10};

    private int filterIndex() {
        if (selectedModel == BeatBudget.SPECTRUM) return 10;
        return selectedModel == BeatBudget.LIVE ? 4 : 3;
    }

    private void slider(int i, int min, int max, int initial) {
        names[i] = home.text("", 14, Home.INK, true);
        SeekBar bar = sliders[i] = home.slider(min, max, prefs.getInt(keys[i], initial), "");
        LinearLayout group = i < 3 ? controls : (i == 3 || i == 4 || i == 10 ? advanced : dynamicsPanel);
        TextView value = home.control(group, names[i], bar);
        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int n, boolean user) {
                int stepMs = i == 4 ? 20 : i == 7 ? 5 : i == 8 ? 10 : 0;
                if (stepMs != 0) value.setText(n * stepMs + " ms");
                else if (i == 2) value.setText((n > 0 ? "+" : "") + n + " ms");
                else value.setText(n + "%");
                if (i == 0) sensitivity = n;
                if (i == 1) amplitude = n / 100f;
                if (i == 2) offset = n;
                if (i == 3) stability = n;
                if (i == 4) spacing = n * 20;
                if (i == 5) dynamics = n / 100f;
                if (i == 6) bass = n;
                if (i == 7) durationMs = n * stepMs;
                if (i == 8) searchMs = n * stepMs;
                if (i == 9) downbeatBoost = n / 100f;
                if (i == 10) suppression = n;
                if (user) prefs.edit().putInt(keys[i], n).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        };
        bar.setOnSeekBarChangeListener(listener);
        listener.onProgressChanged(bar, bar.getProgress(), false);
    }

    private static String millis(int value) {
        return (value / 100) + "." + (value / 10 % 10) + (value % 10);
    }

    private void resetMeter() {
        wave.clear();
        bpm = confidence = 0;
        showStatus();
    }

    private static int indexOf(int model) {
        for (int i = 0; i < MODELS.length; i++) if (MODELS[i] == model) return i;
        return -1;
    }

    private void saveCosts() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < MODELS.length; i++) {
            long[] values = costs[i].snapshot();
            if (values[1] == 0) continue;
            editor.putLong(COST + MODELS[i], values[0]);
            editor.putLong(COST + MODELS[i] + ".count", values[1]);
        }
        editor.apply();
    }

    private void showCost(int i) {
        String name;
        switch (MODELS[i]) {
            case BeatBudget.LIVE: name = "Beat This! Live · SCLM"; break;
            case BeatBudget.BEATNET: name = "BeatNet · PF"; break;
            default: name = host.tr(R.string.music_spectrum);
        }
        int avg = costs[i].averageHundredths();
        overBudget[i] = BeatBudget.overLimit(MODELS[i], avg);
        String value = avg < 0 ? "—" : millis(avg) + " ms";
        String label = host.tr(R.string.music_average, value);
        options[i].setText(name);
        options[i].setContentDescription(name + ", " + badges[i].getText() + ", " + label);
        averages[i].setTextColor(overBudget[i] ? WARNING_RED : Home.MUTED);
        averages[i].setText(label);
        boolean anySlow = false;
        for (boolean slow : overBudget) anySlow |= slow;
        warning.setVisibility(anySlow ? View.VISIBLE : View.GONE);
    }

    private void selectModel(int model) {
        if (selectedModel != model) {
            saveCosts();
            selectedModel = model;
            noSignal = false;
            resetMeter();
        }
        refresh();
    }

    private void updateDynamicsPanel() {
        dynamicsTitle.setText(host.tr(R.string.dynamics_settings));
        dynamicsAction.setText(host.tr(dynamicsExpanded ? R.string.dynamics_collapse : R.string.dynamics_expand));
        dynamicsPanel.setVisibility(dynamicsExpanded ? View.VISIBLE : View.GONE);
    }

    void refresh() {
        updateDynamicsPanel();
        warning.setText(host.tr(R.string.music_slow_hint));
        int index = indexOf(selectedModel);
        for (int i = 0; i < options.length; i++) {
            badges[i].setText(host.tr(MODELS[i] == BeatBudget.LIVE ? R.string.power_high
                    : MODELS[i] == BeatBudget.BEATNET ? R.string.power_balanced : R.string.power_low));
            TextView hint = modelHints[i];
            if (i == index && hint.getVisibility() != View.VISIBLE && panel.isShown()) {
                hint.setAlpha(0f);
                hint.animate().alpha(1f).setDuration(150).start();
            }
            hint.setVisibility(i == index ? View.VISIBLE : View.INVISIBLE);
            hint.setText(host.tr(MODELS[i] == BeatBudget.LIVE ? R.string.music_live_hint
                    : MODELS[i] == BeatBudget.BEATNET ? R.string.music_beatnet_hint : R.string.music_spectrum_hint));
            showCost(i);
            options[i].setChecked(i == index);
            options[i].setTextColor(i == index ? Home.VIOLET : Home.INK);
        }
        int filter = filterIndex();
        for (int i : FILTER_SLIDERS) {
            int visibility = i == filter ? View.VISIBLE : View.GONE;
            ((View)names[i].getParent()).setVisibility(visibility);
            sliders[i].setVisibility(visibility);
        }
        filterHint.setText(host.tr(filter == 10 ? R.string.spectrum_hint
                : filter == 4 ? R.string.spacing_hint : R.string.stability_hint));
        resetFilter.setText(host.tr(R.string.reset_filter));
        resetMotion.setText(host.tr(R.string.reset_motion));
        resetDynamics.setText(host.tr(R.string.reset_dynamics));
        boolean hasDownbeat = selectedModel != BeatBudget.SPECTRUM;
        ((View)names[9].getParent()).setVisibility(hasDownbeat ? View.VISIBLE : View.GONE);
        sliders[9].setVisibility(hasDownbeat ? View.VISIBLE : View.GONE);
        dynamicsHint.setText(host.tr(R.string.dynamics_hint)
                + (hasDownbeat ? "\n" + host.tr(R.string.downbeat_hint) : ""));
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
        wave.setContentDescription(host.tr(R.string.playback_wave));
        status.setTextColor(active ? Home.VIOLET : Home.MUTED);
        status.setText(!toggle.isChecked() ? host.tr(R.string.playback_hint)
            : !active ? host.tr(R.string.playback_starting)
            : noSignal ? host.tr(R.string.playback_flat)
            : bpm > 0 ? host.tr(R.string.music_bpm, bpm, confidence)
            : bpm == 0 ? host.tr(R.string.music_wait) : host.tr(R.string.music_listening, confidence));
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
        capture = new Capture(projection);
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
        if (!value) { wave.clear(); saveCosts(); }
        sync();
    }

    void sync() {
        if (toggle.isChecked() && !allowed()) {
            toggle.setChecked(false);
            return;
        }
        if (toggle.isChecked()) {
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
        stop();
        refresh();
    }

    void destroy() { stop(); }

    private void stop() {
        waiting = false;
        consent = null;
        Capture old = capture;
        capture = null;
        wave.clear();
        noSignal = false;
        if (old != null) {
            old.quit();
            saveCosts();
            Motion.beat(0, 0, 0, 0, 0, 0, false);
        }
        if (request != null) {
            request.cancel();
            request = null;
        }
    }

    // Poll snapshots on one worker, independent of either GL surface's frame rate.
    private final class Capture extends HandlerThread {
        private long nextAverage, nextSave;
        private int costIndex;
        private int appliedDuration, appliedSearch, appliedBass;
        private final Runnable sample = this::poll;
        private Handler handler;
        private byte[] samples;
        private final float[] beat = new float[7];

        private void recordTime(long nanos) {
            costs[costIndex].add(nanos);
            long now = SystemClock.uptimeMillis();
            if (nextAverage == 0) nextAverage = now + 1000;
            if (now < nextAverage) return;
            nextAverage = now + 1000;
            boolean save = now >= nextSave;
            if (save) nextSave = now + 15000;
            if (!visible && !save) return;
            int index = costIndex;
            main.post(() -> {
                if (capture != this) return;
                if (save) saveCosts();
                if (visible) showCost(index);
            });
        }

        private boolean neural;
        private int model;
        private long lastTick = -1, lastColumn = -1, flatSince = -1, nextCheck;
        private boolean missing, marked;
        private int peak;
        private final android.media.AudioManager audio = host.getSystemService(android.media.AudioManager.class);
        private int lastConfidence, lastStatus = Integer.MIN_VALUE;

        private final MediaProjection projection;
        private PlaybackInput input;
        Capture(MediaProjection projection) {
            super("clickingStage-music");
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
            }
        }

        @Override protected void onLooperPrepared() {
            handler = new Handler(Looper.myLooper());
            if (capture != this) {
                quit();
                return;
            }
            model = selectedModel;
            costIndex = indexOf(model);
            neural = model != BeatBudget.SPECTRUM;
            input = new PlaybackInput(projection, neural);
            samples = new byte[1024];
            java.util.Arrays.fill(samples, (byte)128);
            input.start();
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
            int wanted = selectedModel;
            if (wanted != model && input.betweenFrames()) {
                model = wanted;
                neural = model != BeatBudget.SPECTRUM;
                costIndex = indexOf(model);
                nextAverage = 0;
                input.resize(neural);
                Motion.resetAnalyzer();
                Motion.beat(0, 0, 0, 0, 0, 0, false);
                java.util.Arrays.fill(samples, (byte)128);
                lastTick = lastColumn = flatSince = -1;
                nextCheck = 0;
                lastStatus = Integer.MIN_VALUE;
                missing = marked = false;
                peak = 0;
            }
            if (!input.read(samples)) {
                handler.postDelayed(sample, 4);
                return;
            }
            long tick = SystemClock.uptimeMillis() / (neural ? 20 : 16);
            if (lastTick >= 0 && tick - lastTick < 12) tick = lastTick + 1;
            lastTick = tick;
            int duration = durationMs, search = searchMs, boost = bass;
            if (appliedDuration != duration || appliedSearch != search || appliedBass != boost) {
                Motion.setDynamics(duration, search, boost);
                appliedDuration = duration;
                appliedSearch = search;
                appliedBass = boost;
            }
            long start = System.nanoTime();
            int filter = model == BeatBudget.LIVE ? spacing : stability;
            int detected = neural ? Motion.neural(input.hop, model, filter, sensitivity, offset, beat)
                    : Motion.analyze(samples, PlaybackInput.RATE, tick, sensitivity, suppression, offset, beat);
            long elapsed = System.nanoTime() - start;
            if (detected < -1)
                throw new IllegalStateException("Unsupported audio format: " + PlaybackInput.RATE + " Hz, " + samples.length);
            if (neural ? beat[5] > 0 : detected != 0) recordTime(elapsed);
            float strength = beat[0], interval = beat[1];
            float gain = neural ? beat[6] : beat[3];
            float scaled = amplitude * (1f + dynamics * (gain - 1f));
            boolean wasMissing = missing;
            float rms = meter(tick, strength > 0);
            if (capture != this) return;
            Motion.beat(strength, interval, scaled, detected, rms, neural ? beat[4] * downbeatBoost : 0, neural);
            boolean flat = missing;
            int score = Math.round(100 * beat[2]);
            if (lastStatus != detected || score != lastConfidence || wasMissing != flat) {
                lastStatus = detected;
                lastConfidence = score;
                int frameModel = model;
                main.post(() -> {
                    if (capture != this || selectedModel != frameModel) return;
                    if (bpm != detected || noSignal != flat || confidence != score) {
                        confidence = score;
                        noSignal = flat;
                        bpm = detected;
                        showStatus();
                    }
                });
            }
            handler.post(sample);
        }
    }
}
