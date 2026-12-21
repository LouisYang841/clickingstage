// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

final class Home {
    static final int VIOLET = 0xff6253d5, INK = 0xff252541, MUTED = 0xff676982;
    // Author and upstream credit shown in the header and the About dialog.
    static final String AUTHOR = "LouisYang841";
    static final String REPO = "https://github.com/LouisYang841/clickingstage";
    final Lab a;
    private Runnable updateCredits, updateSettings;
    private TextView dragHint;

    void refreshLabels() {
        a.updateLanguageButton();
        dragHint.setText(a.tr(R.string.drag_hint));
        a.pick.setText(a.tr(R.string.import_file));
        updateCredits.run();
        updateSettings.run();
        a.music.refresh();
    }
    Home(Lab activity) {
        a = activity;
    }
    int dp(int n) {
        return a.dp(n);
    }
    GradientDrawable bg(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    RippleDrawable ripple(int color, int radius) {
        return new RippleDrawable(
            ColorStateList.valueOf(0x28504ac3), bg(color, radius), bg(Color.WHITE, radius));
    }
    TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif" + (bold ? "-medium" : ""), Typeface.NORMAL));
        return t;
    }
    Button button(String s, boolean primary) {
        Button b = new Button(a);
        b.setAllCaps(false);
        b.setText(s);
        b.setTextSize(15);
        b.setTextColor(primary ? Color.WHITE : VIOLET);
        b.setBackground(ripple(primary ? VIOLET : 0xffebe9ff, 15));
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return b;
    }
    LinearLayout box(boolean column) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(column ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    void add(LinearLayout parent, View child, int height, int gap) {
        LinearLayout.LayoutParams lp =
            new LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height));
        lp.topMargin = dp(gap);
        parent.addView(child, lp);
    }
    void flex(LinearLayout row, View v, int gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
        lp.leftMargin = dp(gap);
        row.addView(v, lp);
    }
    String version() {
        try {
            String v = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }
    void open(String url) {
        try {
            a.startActivity(
                new android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(a, a.tr(R.string.browser_missing), Toast.LENGTH_SHORT).show();
        }
    }
    void showAbout() {
        String v = version();
        String message = "clickingStage " + v + "\n" + a.tr(R.string.about_text, AUTHOR, REPO);
        message += "\n\nBeatNet model 1 · Mojtaba Heydari et al.\nOriginal FP32 weights · CC BY 4.0\nhttps://github.com/mjhydri/BeatNet\nhttps://creativecommons.org/licenses/by/4.0/";
        message += "\n\nBeat This! Live · JKU Linz · MIT\nhttps://github.com/CPJKU/beat_this_live";
        new android.app.AlertDialog.Builder(a)
            .setTitle(a.tr(R.string.about))
            .setMessage(message)
            .setNeutralButton(a.tr(R.string.source_code), (d, w) -> open(REPO))
            .setPositiveButton(a.tr(R.string.ok), null)
            .show();
    }
    LinearLayout header(boolean wide) {
        LinearLayout bar = box(false);
        TextView brand = text("clickingStage", 24, INK, true);
        brand.setLetterSpacing(-0.035f);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(a);
        mark.setImageResource(R.drawable.mark);
        bar.addView(mark, dp(40), dp(40));
        brand.setMaxLines(1);
        brand.setAutoSizeTextTypeUniformWithConfiguration(14, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        flex(bar, brand, 10);
        Button language = button("", false);
        a.languageButton = language;
        language.setEnabled(!a.loading);
        language.setTextSize(13);
        language.setCompoundDrawablesWithIntrinsicBounds(R.drawable.globe, 0, 0, 0);
        language.setCompoundDrawablePadding(dp(5));
        language.setPadding(dp(10), 0, dp(10), 0);
        language.setMinWidth(dp(102));
        a.updateLanguageButton();
        language.setOnClickListener(v -> a.cycleLanguage());
        bar.addView(language, -2, dp(48));
        bar.setMinimumHeight(dp(48));
        String v = version();
        TextView credits = text("", 12, 0xff70717d, false);
        updateCredits = () -> {
            credits.setText(AUTHOR + (v.isEmpty() ? "" : "  ·  v" + v)
                + "\n" + a.tr(R.string.credits)
                + "\nSproutling © yayameowmeow  ·  CC BY-SA 4.0");
            credits.setContentDescription(a.tr(R.string.about_hint, AUTHOR));
        };
        updateCredits.run();
        credits.setGravity(Gravity.END);
        credits.setLineSpacing(dp(2), 1f);
        credits.setPadding(dp(6), dp(4), 0, dp(4));
        credits.setBackground(ripple(Color.TRANSPARENT, 10));
        credits.setOnClickListener(x -> showAbout());
        if (wide) {
            credits.setPadding(dp(20), dp(4), 0, dp(4));
            bar.addView(credits, -2, -2);
            return bar;
        }
        LinearLayout stacked = box(true);
        add(stacked, bar, -2, 0);
        add(stacked, credits, -2, 6);
        return stacked;
    }
    FrameLayout scene() {
        FrameLayout hero = new FrameLayout(a);
        hero.setBackground(bg(0xffe6e3ff, 28));
        hero.setClipToOutline(true);
        hero.addView(new Backdrop(a), -1, -1);
        a.stage = new FrameLayout(a);
        FrameLayout.LayoutParams zone = new FrameLayout.LayoutParams(-1, dp(306), Gravity.CENTER);
        zone.bottomMargin = dp(66);
        hero.addView(a.stage, zone);
        LinearLayout caption = box(true);
        caption.setGravity(Gravity.CENTER);
        a.title = text(a.tr(R.string.loading), 23, INK, true);
        a.title.setSingleLine();
        a.title.setGravity(Gravity.CENTER);
        a.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.addView(a.title);
        a.status = text("", 13, MUTED, false);
        a.status.setGravity(Gravity.CENTER);
        caption.addView(a.status);
        dragHint = text(a.tr(R.string.drag_hint), 13, VIOLET, true);
        dragHint.setGravity(Gravity.CENTER);
        add(caption, dragHint, -2, 3);
        caption.setPadding(dp(12), 0, dp(12), dp(22));
        hero.addView(caption, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        return hero;
    }
    SeekBar slider(int min, int max, int value, String name) {
        SeekBar s = new SeekBar(a);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(value);
        s.setContentDescription(name);
        s.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        s.setThumbTintList(ColorStateList.valueOf(VIOLET));
        s.setProgressTintList(ColorStateList.valueOf(VIOLET));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0xffe1e1f3));
        s.setSplitTrack(false);
        return s;
    }
    TextView control(LinearLayout parent, TextView label, SeekBar bar) {
        LinearLayout heading = box(false);
        label.setGravity(Gravity.CENTER_VERTICAL);
        flex(heading, label, 0);
        TextView value = text("", 15, VIOLET, true);
        heading.addView(value);
        add(parent, heading, 24, 8);
        add(parent, bar, 40, 0);
        return value;
    }
    LinearLayout settings() {
        LinearLayout panel = box(true);
        panel.setBackground(bg(Color.WHITE, 22));
        panel.setPadding(dp(20), dp(12), dp(20), dp(15));
        LinearLayout top = box(false);
        TextView heading = text(a.tr(R.string.overlay_settings), 17, INK, true);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        flex(top, heading, 0);
        Button reset = button(a.tr(R.string.reset), false);
        reset.setTextSize(13);
        reset.setBackground(ripple(Color.TRANSPARENT, 12));
        top.addView(reset, dp(78), dp(40));
        add(panel, top, 40, 0);
        SeekBar scale = slider(0, 100, 50 + a.scalePercent(), a.tr(R.string.size));
        TextView sizeLabel = text(a.tr(R.string.size), 14, INK, true);
        TextView size = control(panel, sizeLabel, scale);
        LinearLayout ticks = box(false);
        for (String t : new String[] {"−50%", "0%", "+50%"}) {
            TextView mark = text(t, 12, MUTED, false);
            mark.setGravity(t.equals("0%")
                    ? Gravity.CENTER
                    : Gravity.CENTER_VERTICAL | (t.startsWith("+") ? Gravity.RIGHT : Gravity.LEFT));
            flex(ticks, mark, 0);
        }
        ticks.setPadding(dp(4), 0, dp(4), 0);
        add(panel, ticks, 18, 0);
        int limit = a.defaultOpacity();
        SeekBar opacity = slider(10, 100, a.opacity(), a.tr(R.string.overlay_opacity));
        TextView opacityLabel = text(a.tr(R.string.opacity), 14, INK, true);
        TextView alpha = control(panel, opacityLabel, opacity);
        int warningLimit = a.opacityWarningLimit();
        int red = 0xffcb233b;
        TextView note = text("", 12, MUTED, false);
        add(panel, note, -2, 0);
        Runnable refresh = () -> {
            int n = scale.getProgress() - 50, o = opacity.getProgress();
            size.setText((n > 0 ? "+" : "") + n + "%");
            if (android.os.Build.VERSION.SDK_INT >= 30)
                scale.setStateDescription(size.getText());
            alpha.setText(o + "%");
            boolean warn = o > warningLimit;
            int color = warn ? red : VIOLET;
            opacityLabel.setTextColor(warn ? red : INK);
            alpha.setTextColor(color);
            ColorStateList tint = ColorStateList.valueOf(color);
            opacity.setThumbTintList(tint);
            opacity.setProgressTintList(tint);
            opacity.setProgressBackgroundTintList(ColorStateList.valueOf(warn ? 0xffffb5bc : 0xffe1e1f3));
            note.setTextColor(warn ? red : MUTED);
            note.setText(warn ? a.tr(R.string.warning, warningLimit)
                              : a.tr(R.string.opacity_hint));
        };
        SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean user) {
                refresh.run();
                if (s == scale) {
                    int n = progress - 50;
                    if (user)
                        a.getPreferences(0).edit().putInt(Lab.SCALE, n).apply();
                    a.scalePreview(n);
                    a.stage.removeCallbacks(a.resizeOverlay);
                    a.stage.postDelayed(a.resizeOverlay, 240);
                } else {
                    if (user)
                        a.getPreferences(0).edit().putInt(Lab.OPACITY, progress).apply();
                    a.applyOpacity(progress);
                }
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {
                if (s == scale) {
                    if (Math.abs(s.getProgress() - 50) <= 1) {
                        a.getPreferences(0).edit().remove(Lab.SCALE).apply();
                        s.setProgress(50);
                    }
                    a.stage.removeCallbacks(a.resizeOverlay);
                    a.resizeOverlay.run();
                }
            }
        };
        scale.setOnSeekBarChangeListener(listener);
        opacity.setOnSeekBarChangeListener(listener);
        reset.setOnClickListener(v -> {
            a.getPreferences(0).edit().remove(Lab.SCALE).remove(Lab.OPACITY).apply();
            scale.setProgress(50);
            opacity.setProgress(limit);
        });
        updateSettings = () -> {
            heading.setText(a.tr(R.string.overlay_settings));
            reset.setText(a.tr(R.string.reset));
            scale.setContentDescription(a.tr(R.string.size));
            sizeLabel.setText(a.tr(R.string.size));
            opacity.setContentDescription(a.tr(R.string.overlay_opacity));
            opacityLabel.setText(a.tr(R.string.opacity));
            refresh.run();
        };
        refresh.run();
        return panel;
    }
    // Freeform windows can resize without recreating the activity. Measure the
    // available width after insets, keeping the preview surface and controls attached.
    private final class Page extends FrameLayout {
        final LinearLayout root = box(true), body = box(true);
        final LinearLayout left = box(true), right = box(true);
        final FrameLayout hero = scene();
        private boolean wide, inlineCredits;

        Page() {
            super(a);
            addView(root, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
            add(root, header(false), -2, 0);
            add(root, body, -2, 18);
            body.setBaselineAligned(false);
            add(body, left, -2, 0);
            add(body, right, -2, 14);
            add(left, hero, 406, 0);
            root.setPadding(dp(16), dp(16), dp(16), dp(24));
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            boolean columns = width >= dp(760);
            boolean inline = columns && getResources().getConfiguration().fontScale <= 1.3f;
            if (inline != inlineCredits) {
                inlineCredits = inline;
                root.removeViewAt(0);
                root.addView(header(inline), 0, new LinearLayout.LayoutParams(-1, -2));
            }
            if (columns != wide) {
                wide = columns;
                int pad = dp(wide ? 26 : 16);
                root.setPadding(pad, dp(16), pad, dp(24));
                body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
                left.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, 1)
                                          : new LinearLayout.LayoutParams(-1, -2));
                LinearLayout.LayoutParams side = wide ? new LinearLayout.LayoutParams(0, -2, 1)
                                                      : new LinearLayout.LayoutParams(-1, -2);
                if (wide)
                    side.leftMargin = dp(24);
                else
                    side.topMargin = dp(14);
                right.setLayoutParams(side);
                hero.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(wide ? 394 : 406), wide ? 1 : 0));
            }
            root.getLayoutParams().width = Math.min(width, dp(wide ? 1000 : 530));
            super.onMeasure(widthSpec, heightSpec);
        }
    }

    void build() {
        ScrollView scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xfff6f6fc);
        scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        a.getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        Page page = new Page();
        scroll.addView(page);
        LinearLayout left = page.left, right = page.right;
        a.toggle = button(a.tr(R.string.show_pet), true);
        a.toggle.setEnabled(false);
        add(left, a.toggle, 54, 14);
        LinearLayout actions = box(false);
        a.library = button(a.tr(R.string.library), false);
        a.library.setEnabled(false);
        a.pick = button(a.tr(R.string.import_file), false);
        for (Button action : new Button[] {a.library, a.pick}) {
            action.setMaxLines(1);
            action.setAutoSizeTextTypeUniformWithConfiguration(10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
        }
        flex(actions, a.library, 0);
        flex(actions, a.pick, 12);
        add(right, actions, 48, 0);
        a.card = new PackageCard(a);
        add(right, a.card, -2, 14);
        a.parts = button(a.tr(R.string.parts), false);
        a.parts.setVisibility(View.GONE);
        add(right, a.parts, 46, 10);
        add(right, settings(), -2, 14);
        a.music = new Music(this);
        add(right, a.music.view(), -2, 14);
        a.setContentView(scroll);
    }
}
