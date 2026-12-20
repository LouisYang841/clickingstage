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
    static final String UPSTREAM = "Clickling 1.1.0（yayameowmeow）· 固定提交 b5808db";
    final Lab a;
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
            Toast.makeText(a, "没有可用的浏览器", Toast.LENGTH_SHORT).show();
        }
    }
    void showAbout() {
        String v = version();
        String message = "clickingstage" + (v.isEmpty() ? "" : " " + v) + "\n"
            + "作者：" + AUTHOR + "\n"
            + "源码：" + REPO + "\n\n"
            + "Android 端适配与播放器基于 " + UPSTREAM + "。\n"
            + "代码遵循 GPL-3.0-or-later；内置 Sproutling 美术由 yayameowmeow 创作，遵循 CC BY-SA 4.0。\n"
            + "导入的角色包由各自作者授权，不随本应用分发。";
        new android.app.AlertDialog.Builder(a)
            .setTitle("关于 clickingstage")
            .setMessage(message)
            .setNeutralButton("打开源码", (d, w) -> open(REPO))
            .setPositiveButton("好", null)
            .show();
    }
    LinearLayout header(boolean wide) {
        LinearLayout bar = box(false);
        TextView brand = text("clickingStage", 24, INK, true);
        brand.setLetterSpacing(-0.035f);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        ImageView mark = new ImageView(a);
        mark.setImageResource(a.getResources().getIdentifier("mark", "drawable", a.getPackageName()));
        bar.addView(mark, dp(40), dp(40));
        flex(bar, brand, 10);
        bar.setMinimumHeight(dp(48));
        String v = version();
        TextView credits = text(AUTHOR + (v.isEmpty() ? "" : "  ·  v" + v)
                + "\n基于 Clickling 1.1.0  ·  GPL-3.0-or-later"
                + "\nSproutling © yayameowmeow  ·  CC BY-SA 4.0", 12, 0xff70717d, false);
        credits.setGravity(Gravity.END);
        credits.setLineSpacing(dp(2), 1f);
        credits.setContentDescription("作者 " + AUTHOR + "，点击查看关于 clickingstage");
        credits.setPadding(dp(6), dp(4), 0, dp(4));
        credits.setBackground(ripple(Color.TRANSPARENT, 10));
        credits.setOnClickListener(x -> showAbout());
        if (wide && a.getResources().getConfiguration().fontScale <= 1.3f) {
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
        zone.bottomMargin = dp(56);
        hero.addView(a.stage, zone);
        LinearLayout caption = box(true);
        caption.setGravity(Gravity.CENTER);
        a.title = text("正在加载…", 23, INK, true);
        a.title.setSingleLine();
        a.title.setGravity(Gravity.CENTER);
        a.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        caption.addView(a.title);
        a.status = text("", 13, MUTED, false);
        a.status.setGravity(Gravity.CENTER);
        caption.addView(a.status);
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
        TextView heading = text("悬浮窗设置", 17, INK, true);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        flex(top, heading, 0);
        Button reset = button("恢复默认", false);
        reset.setTextSize(13);
        reset.setBackground(ripple(Color.TRANSPARENT, 12));
        top.addView(reset, dp(78), dp(40));
        add(panel, top, 40, 0);
        SeekBar scale = slider(0, 100, 50 + a.scalePercent(), "角色大小");
        TextView size = control(panel, text("角色大小", 14, INK, true), scale);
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
        SeekBar opacity = slider(10, 100, a.opacity(), "悬浮窗不透明度");
        TextView opacityLabel = text("不透明度", 14, INK, true);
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
            note.setText(warn ? "超过 " + warningLimit + "% 可能触发系统触摸拦截提示"
                              : "上滑提起，拖到喜欢的位置后松手");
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
        refresh.run();
        return panel;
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
        FrameLayout center = new FrameLayout(a);
        LinearLayout root = box(true);
        boolean wide = a.getResources().getConfiguration().screenWidthDp >= 760;
        int pad = wide ? 26 : 16;
        root.setPadding(dp(pad), dp(16), dp(pad), dp(24));
        center.addView(root,
            new FrameLayout.LayoutParams(
                Math.min(a.getResources().getDisplayMetrics().widthPixels, dp(wide ? 1000 : 530)), -2,
                Gravity.CENTER));
        scroll.addView(center);
        add(root, header(wide), -2, 0);
        LinearLayout body = box(!wide), left = box(true), right = box(true);
        add(root, body, -2, 18);
        if (wide) {
            body.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
            LinearLayout.LayoutParams side = new LinearLayout.LayoutParams(0, -2, 1);
            side.leftMargin = dp(24);
            body.addView(right, side);
        } else {
            add(body, left, -2, 0);
            add(body, right, -2, 14);
        }
        FrameLayout hero = scene();
        if (wide)
            left.addView(hero, new LinearLayout.LayoutParams(-1, dp(374), 1));
        else
            add(left, hero, 386, 0);
        a.toggle = button("开启悬浮桌宠", true);
        a.toggle.setEnabled(false);
        add(left, a.toggle, 54, 14);
        LinearLayout actions = box(false);
        a.library = button("选择角色", false);
        a.library.setEnabled(false);
        a.pick = button("＋  导入.cvclk", false);
        flex(actions, a.library, 0);
        flex(actions, a.pick, 12);
        add(right, actions, 48, 0);
        a.card = new PackageCard(a);
        add(right, a.card, -2, 14);
        a.parts = button("显示部件", false);
        a.parts.setVisibility(View.GONE);
        add(right, a.parts, 46, 10);
        add(right, settings(), -2, 14);
        if (wide) {
            right.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                int height = Math.max(dp(442), b - t);
                ViewGroup.LayoutParams lp = left.getLayoutParams();
                if (lp.height != height) {
                    lp.height = height;
                    left.setLayoutParams(lp);
                }
            });
        }
        a.setContentView(scroll);
    }
}
