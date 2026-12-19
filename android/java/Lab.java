// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.*;
public class Lab extends Activity {
    Player floating, preview;
    Button toggle, pick, library, parts;
    TextView title, status;
    Pet pet;
    PackageCard card;
    boolean loading;
    FrameLayout stage;
    String preferenceKey;
    int mask, fx, fy;
    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
    void closePet() {
        if (floating != null) {
            getWindowManager().removeView(floating);
            floating = null;
            toggle.setText("开启悬浮桌宠");
        }
    }
    void rebuild() {
        boolean show = floating != null;
        closePet();
        stage.removeAllViews();
        preview = player(null);
        stage.addView(preview);
        if (show)
            togglePet();
    }
    Player player(WindowManager.LayoutParams w) {
        Player view = new Player(
            this, mask, pet.info.optInt("bubbleMs", 1500), dp(w == null ? 200 : 190), w != null);
        view.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int left, top;
            Gesture gesture = Gesture.TAP;
            final float density = getResources().getDisplayMetrics().density;
            public boolean onTouch(View v, MotionEvent e) {
                float rx = e.getRawX(), ry = e.getRawY(), dx = rx - x, dy = ry - y;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        x = rx;
                        y = ry;
                        left = fx;
                        top = fy;
                        gesture = Gesture.TAP;
                        view.event(1, rx, ry);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        gesture = gesture.move(w != null, dx / density, dy / density);
                        if (gesture == Gesture.PAT)
                            view.event(5, e.getX() - view.padX, e.getY() - view.padY);
                        else if (gesture == Gesture.LIFT) {
                            view.event(3, rx, ry);
                            Rect bounds =
                                new Rect(0, 0, getResources().getDisplayMetrics().widthPixels,
                                    getResources().getDisplayMetrics().heightPixels);
                            fx = Math.max(0, Math.min(bounds.width() - view.base, left + (int) dx));
                            fy = Math.max(
                                0, Math.min(bounds.height() - view.base - dp(48), top + (int) dy));
                            w.x = fx - view.padX;
                            w.y = fy - view.padY;
                            getWindowManager().updateViewLayout(v, w);
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (gesture == Gesture.LIFT)
                            getPreferences(0).edit().putInt("petX", fx).putInt("petY", fy).apply();
                        int end = gesture == Gesture.LIFT ? 4 : 6;
                        if (gesture == Gesture.TAP && e.getActionMasked() == MotionEvent.ACTION_UP)
                            end = 2;
                        view.event(end, rx, ry);
                        break;
                }
                return true;
            }
        });
        return view;
    }
    // Keep a single preference for the whole overlay, independent of character.
    static final String OPACITY = "overlayOpacity";
    int defaultOpacity() {
        // Only API 35+ uses a smaller touch region than the drawing surface.
        if (Build.VERSION.SDK_INT < 35)
            return 100;
        android.hardware.input.InputManager input =
            getSystemService(android.hardware.input.InputManager.class);
        return (int) Math.floor(input.getMaximumObscuringOpacityForTouch() * 100f);
    }
    int opacity() {
        return getPreferences(0).getInt(OPACITY, defaultOpacity());
    }
    void applyOpacity(int percent) {
        if (floating == null)
            return;
        WindowManager.LayoutParams w = (WindowManager.LayoutParams) floating.getLayoutParams();
        w.alpha = percent / 100f;
        getWindowManager().updateViewLayout(floating, w);
    }
    void showSettings() {
        int limit = defaultOpacity();
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(14), dp(24), dp(6));
        TextView value = new TextView(this);
        value.setTextSize(17);
        panel.addView(value);
        SeekBar slider = new SeekBar(this);
        slider.setMin(10);
        slider.setMax(100);
        slider.setProgress(opacity());
        slider.setContentDescription("悬浮窗不透明度");
        panel.addView(slider, -1, dp(52));
        TextView note = new TextView(this);
        note.setTextSize(14);
        panel.addView(note);
        Runnable update = () -> {
            int n = slider.getProgress();
            value.setText("悬浮窗不透明度    " + n + "%");
            boolean warn = n > limit;
            note.setTextColor(warn ? 0xffaa4200 : 0xff47617b);
            note.setText(warn ? "超过 " + limit + "% 后，点击透明边缘可能被系统拦截并弹出提示。"
                : "数值越高越不透明。默认 " + limit + "%，对所有角色生效。");
            if (preview != null)
                preview.setAlpha(n / 100f);
            applyOpacity(n);
        };
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int progress, boolean user) {
                update.run();
                if (user)
                    getPreferences(0).edit().putInt(OPACITY, progress).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
            .setTitle("悬浮窗设置")
            .setView(panel)
            .setNeutralButton("恢复默认", null)
            .setPositiveButton("完成", null)
            .create();
        dialog.setOnDismissListener(d -> {
            if (preview != null)
                preview.setAlpha(1f);
        });
        dialog.show();
        dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            getPreferences(0).edit().remove(OPACITY).apply();
            slider.setProgress(limit);
        });
        update.run();
    }
    void togglePet() {
        if (floating != null) {
            closePet();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName())));
            return;
        }
        WindowManager.LayoutParams w = new WindowManager.LayoutParams(0, 0,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        w.alpha = opacity() / 100f;
        w.gravity = Gravity.TOP | Gravity.LEFT;
        Player f = player(w);
        fx = Math.max(0, Math.min(getResources().getDisplayMetrics().widthPixels - f.base, fx));
        fy = Math.max(
            0, Math.min(getResources().getDisplayMetrics().heightPixels - f.base - dp(48), fy));
        w.width = w.height = f.span;
        w.x = fx - f.padX;
        w.y = fy - f.padY;
        try {
            getWindowManager().addView(f, w);
            floating = f;
            toggle.setText("关闭悬浮桌宠");
        } catch (WindowManager.BadTokenException | SecurityException ex) {
            Toast.makeText(this, "请检查悬浮窗权限", Toast.LENGTH_LONG).show();
        }
    }
    void activate(Pet next) {
        pet = next;
        title.setText("clickingstage");
        String author = next.info.optString("artist", "");
        status.setText("点按互动，左右轻抚摸头");
        preferenceKey = "visible." + next.info.optString("id");
        int defaults = defaultParts();
        // Pre-0.7 preferences only recorded parts explicitly turned on.
        int old = getPreferences(0).getInt("parts." + next.info.optString("name", "") + "." + author, 0);
        mask = getPreferences(0).getInt(preferenceKey, defaults | old);
        card.bind(next.info, getPreferences(0), mask);
        int n = next.info.optJSONArray("options").length();
        parts.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        parts.setText("显示部件（" + n + "）");
        int count = next.info.optJSONArray("library").length();
        library.setText("选择角色（" + count + "）");
        int added = next.info.optInt("added");
        if (added > 0) {
            int skipped = next.info.optInt("skipped"), missing = next.info.optInt("missing");
            int unknown = next.info.optInt("unknown") + next.info.optInt("dropped");
            String msg = "已导入 " + added + " 个角色";
            if (skipped + missing + unknown > 0)
                msg += "，跳过 " + skipped + " 个角色，缺少 " + missing + " 项资源，未识别或丢弃 "
                    + unknown + " 个部件";
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }
        rebuild();
        toggle.setEnabled(true);
    }
    int defaultParts() {
        int flags = 0;
        JSONArray list = pet.info.optJSONArray("options");
        for (int i = 0; i < list.length(); i++) {
            JSONObject row = list.optJSONObject(i);
            if (row.optBoolean("on", true))
                flags |= 1 << row.optInt("index");
        }
        return flags;
    }
    void applyParts(int flags) {
        mask = flags;
        card.bind(pet.info, getPreferences(0), mask);
        getPreferences(0).edit().putInt(preferenceKey, mask).apply();
        rebuild();
    }
    void showParts() {
        if (loading || pet == null)
            return;
        JSONArray list = pet.info.optJSONArray("options");
        String[] names = new String[list.length()];
        boolean[] checked = new boolean[names.length];
        int[] flags = {mask};
        for (int i = 0; i < names.length; i++) {
            JSONObject row = list.optJSONObject(i);
            names[i] = row.optString("name", "部件") + "  ·  " + row.optString("id");
            checked[i] = (mask & (1 << row.optInt("index"))) != 0;
        }
        new android.app.AlertDialog.Builder(this)
            .setTitle("显示部件")
            .setMultiChoiceItems(names, checked,
                (d, i, on) -> {
                    int bit = 1 << list.optJSONObject(i).optInt("index");
                    flags[0] = on ? flags[0] | bit : flags[0] & ~bit;
                })
            .setNeutralButton("恢复默认", (d, i) -> applyParts(defaultParts()))
            .setNegativeButton("取消", null)
            .setPositiveButton("应用", (d, i) -> applyParts(flags[0]))
            .show();
    }
    void showLibrary() {
        if (loading || pet == null)
            return;
        JSONArray entries = pet.info.optJSONArray("library");
        String[] names = new String[entries.length()];
        int current = -1;
        for (int i = 0; i < names.length; i++) {
            JSONArray row = entries.optJSONArray(i);
            String id = row.optString(0), name = row.optString(1);
            names[i] = name.isEmpty() || id.equals(name) ? id : name + "  ·  " + id;
            if (id.equals(pet.info.optString("id")))
                current = i;
        }
        new android.app.AlertDialog.Builder(this)
            .setTitle("选择角色")
            .setSingleChoiceItems(names, current,
                (d, i) -> {
                    d.dismiss();
                    load(null, i);
                })
            .setNegativeButton("取消", null)
            .show();
    }
    protected void onDestroy() {
        closePet();
        super.onDestroy();
    }
    void load(Uri uri, int choice) {
        if (loading)
            return;
        loading = true;
        pick.setEnabled(false);
        status.setText("正在加载角色…");
        new Thread(() -> {
            File dir = getNoBackupFilesDir(), input = new File(dir, "input.cvclk");
            Pet next = new Pet();
            try {
                if (uri != null)
                    try (InputStream in = getContentResolver().openInputStream(uri);
                        OutputStream out = new FileOutputStream(input)) {
                        byte[] buf = new byte[32768];
                        int n, total = 0;
                        while ((n = in.read(buf)) > 0) {
                            if ((total += n) > 32 * 1024 * 1024)
                                throw new IOException("角色包超过 32 MB");
                            out.write(buf, 0, n);
                        }
                    }

                String filename = PackageCard.displayName(getContentResolver(), uri);
                int r = Motion.load(dir.getAbsolutePath(), choice, next);
                if (r < 0)
                    throw new IOException("未能加载角色包 (" + r + ")");
                PackageCard.remember(getPreferences(0), next.info, filename);
                runOnUiThread(() -> {
                    if (!isDestroyed())
                        activate(next);
                });
            } catch (Exception e) {
                runOnUiThread(()
                                  -> status.setText(choice == -2
                                          ? "导入失败，请检查角色包格式和大小（上限 32 MB）"
                                          : "角色无法显示，请选择其他角色或重新导入"));
            } finally {
                input.delete();
                runOnUiThread(() -> {
                    loading = false;
                    library.setEnabled(pet != null);
                    pick.setEnabled(true);
                });
            }
        }).start();
    }
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 42 && result == RESULT_OK && data != null && data.getData() != null)
            load(data.getData(), -2);
    }
    public void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        l.setPadding(dp(18), dp(32), dp(18), dp(24));
        l.setBackgroundColor(0xffedf6ff);
        title = new TextView(this);
        title.setText("clickingstage");
        title.setTextSize(26);
        title.setTextColor(0xff103765);
        l.addView(title);
        fx = getPreferences(0).getInt("petX", dp(16));
        fy = getPreferences(0).getInt("petY", dp(120));
        stage = new FrameLayout(this);
        l.addView(stage, dp(200), dp(200));
        status = new TextView(this);
        status.setTextSize(15);
        status.setTextColor(0xff28547a);
        status.setGravity(Gravity.CENTER);
        card = new PackageCard(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
            Math.min(dp(370), getResources().getDisplayMetrics().widthPixels - dp(36)), -2);
        cp.setMargins(0, 0, 0, dp(8));
        l.addView(card, cp);
        l.addView(status);
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        library = new Button(this);
        library.setText("选择角色");
        library.setEnabled(false);
        library.setOnClickListener(v -> showLibrary());
        actions.addView(library, new LinearLayout.LayoutParams(0, -2, 1));
        parts = new Button(this);
        parts.setVisibility(View.GONE);
        parts.setOnClickListener(v -> showParts());
        actions.addView(parts, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(actions, cp.width, -2);
        toggle = new Button(this);
        toggle.setText("开启悬浮桌宠");
        toggle.setEnabled(false);
        toggle.setOnClickListener(v -> togglePet());
        LinearLayout overlayActions = new LinearLayout(this);
        overlayActions.addView(toggle, new LinearLayout.LayoutParams(0, -2, 1));
        Button settings = new Button(this);
        settings.setText("悬浮窗设置");
        settings.setOnClickListener(v -> showSettings());
        overlayActions.addView(settings, new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(overlayActions, cp.width, -2);
        pick = new Button(this);
        pick.setText("导入 .cvclk 角色包");
        pick.setAllCaps(false);
        pick.setOnClickListener(v
            -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                          .setType("*/*")
                                          .addCategory(Intent.CATEGORY_OPENABLE),
                42));
        l.addView(pick);
        TextView foot = new TextView(this);
        foot.setGravity(Gravity.CENTER);
        foot.setTextSize(12);
        foot.setTextColor(0xff47617b);
        foot.setText("左右滑动摸头，向上滑动提起后可自由拖动。\nClickling 1.1.0 · "
            + "GPL-3.0+\nSproutling © yayameowmeow · CC BY-SA 4.0");
        l.addView(foot);
        scroll.addView(l);
        setContentView(scroll);
        load(null, -1);
    }
}
