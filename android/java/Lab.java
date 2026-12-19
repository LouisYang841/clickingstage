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
    Home home;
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
            Player old = floating;
            Reports.guard(this, "关闭悬浮窗失败", () -> getWindowManager().removeView(old));
            floating = null;
            toggle.setText("开启悬浮桌宠");
        }
    }
    void rebuild() {
        boolean show = floating != null;
        closePet();
        stage.removeAllViews();
        preview = player(null);
        stage.addView(
            preview, new FrameLayout.LayoutParams(preview.span, preview.span, Gravity.CENTER));
        scalePreview(scalePercent());
        if (show)
            togglePet();
    }
    // The overlay belongs to the whole display, even if the activity is split-screen.
    @SuppressWarnings("deprecation")
    Rect overlayDisplay() {
        WindowManager wm = getWindowManager();
        if (Build.VERSION.SDK_INT >= 30)
            return wm.getMaximumWindowMetrics().getBounds();
        Point size = new Point();
        wm.getDefaultDisplay().getRealSize(size);
        return new Rect(0, 0, size.x, size.y);
    }

    void place(Player view, WindowManager.LayoutParams w, Rect display, int x, int y) {
        fx = OverlayBounds.position(x, display.width(), view.base);
        fy = OverlayBounds.position(y, display.height(), view.base);
        w.x = fx - view.padX;
        w.y = fy - view.padY;
    }

    Player player(WindowManager.LayoutParams w) {
        Player view = new Player(this, mask, pet.info.optInt("bubbleMs", 1500),
            w == null ? dp(200) : overlayPixels(), w != null);
        view.setOnTouchListener(new View.OnTouchListener() {
            float x, y;
            int left, top;
            Rect bounds;
            Gesture gesture = Gesture.TAP;
            final float density = getResources().getDisplayMetrics().density;
            public boolean onTouch(View v, MotionEvent e) {
                float rx = e.getRawX(), ry = e.getRawY(), dx = rx - x, dy = ry - y;
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        x = rx;
                        y = ry;
                        if (w != null) bounds = overlayDisplay();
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
                            place(view, w, bounds, left + Math.round(dx), top + Math.round(dy));
                            Reports.guard(Lab.this, "移动悬浮窗失败",
                                () -> getWindowManager().updateViewLayout(v, w));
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
    int opacityWarningLimit() {
        return Math.min(80, defaultOpacity());
    }
    int opacity() {
        return getPreferences(0).getInt(OPACITY, defaultOpacity());
    }
    void applyOpacity(int percent) {
        if (floating == null)
            return;
        WindowManager.LayoutParams w = (WindowManager.LayoutParams) floating.getLayoutParams();
        w.alpha = percent / 100f;
        Reports.guard(this, "调整悬浮窗失败", () -> getWindowManager().updateViewLayout(floating, w));
    }
    static final String SCALE = "overlayScale";
    int scalePercent() {
        return getPreferences(0).getInt(SCALE, 0);
    }
    int overlayPixels() {
        return Math.round(dp(190) * (100 + scalePercent()) / 100f);
    }

    // Only resize the EGL surface after the slider settles, never during an action.
    final Runnable resizeOverlay = () -> {
        if (floating == null || floating.base == overlayPixels())
            return;
        int offset = (floating.base - overlayPixels()) / 2;
        fx += offset;
        fy += offset;
        closePet();
        togglePet();
        getPreferences(0).edit().putInt("petX", fx).putInt("petY", fy).apply();
    };
    void scalePreview(int percent) {
        if (preview == null)
            return;
        float factor = 1 + percent / 100f;
        preview.setScaleX(factor);
        preview.setScaleY(factor);
    }
    void togglePet() {
        Reports.guard(this, "开启悬浮窗失败", this::changeOverlay);
    }
    void changeOverlay() {
        if (floating != null) {
            closePet();
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        WindowManager.LayoutParams w =
            new WindowManager.LayoutParams(0, 0, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        // Use the display origin rather than the status bar or keyboard frame.
        w.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        if (Build.VERSION.SDK_INT >= 30) {
            w.setFitInsetsTypes(0);
            w.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        }
        w.alpha = opacity() / 100f;
        w.gravity = Gravity.TOP | Gravity.LEFT;
        Player f = player(w);
        w.width = w.height = f.span;
        place(f, w, overlayDisplay(), fx, fy);
        try {
            getWindowManager().addView(f, w);
            floating = f;
            toggle.setText("关闭悬浮桌宠");
        } catch (WindowManager.BadTokenException | SecurityException ex) {
            Reports.error(this, "开启悬浮窗失败，请检查权限", ex);
        }
    }
    void activate(Pet next) {
        pet = next;
        title.setText(next.info.optString("name", next.info.optString("id")));
        String author = next.info.optString("artist", "");
        status.setText("轻点互动  ·  左右滑动摸头");
        preferenceKey = "visible." + next.info.optString("id");
        int defaults = defaultParts();
        // Pre-0.7 preferences only recorded parts explicitly turned on.
        String oldKey = "parts." + next.info.optString("name", "") + "." + author;
        int old = getPreferences(0).getInt(oldKey, 0);
        mask = getPreferences(0).getInt(preferenceKey, defaults | old);
        if (getPreferences(0).contains(oldKey))
            getPreferences(0).edit().putInt(preferenceKey, mask).remove(oldKey).apply();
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
            if (skipped + missing + unknown > 0) {
                msg += "，跳过 " + skipped + " 个角色，缺少 " + missing + " 项资源，未识别或丢弃 "
                    + unknown + " 个部件";
                StringBuilder details = new StringBuilder(msg);
                JSONArray reasons = next.info.optJSONArray("skipReasons");
                if (reasons != null) {
                    for (int i = 0; i < reasons.length(); i++) {
                        JSONArray row = reasons.optJSONArray(i);
                        details.append("\n")
                            .append(row.optString(0))
                            .append(" · ")
                            .append(row.optString(1));
                    }
                }
                Reports.report(this, "角色包部分导入成功", details.toString());
            } else {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            }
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
        Reports.guard(this, "应用部件设置失败", () -> updateParts(flags));
    }
    void updateParts(int flags) {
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
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(dp(16), dp(10), dp(16), dp(4));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(rows);
        SwipeRow.Group actions = new SwipeRow.Group();
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> actions.close());
        rows.addView(home.text("左滑角色可删除", 12, Home.MUTED, false));
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                                             .setTitle("选择角色")
                                             .setView(scroll)
                                             .setNegativeButton("完成", null)
                                             .create();
        for (int i = 0; i < entries.length(); i++) {
            JSONArray item = entries.optJSONArray(i);
            String id = item.optString(0);
            String display = item.optString(1).isEmpty() ? id : item.optString(1);
            boolean selected = id.equals(pet.info.optString("id"));
            LinearLayout label = new LinearLayout(this);
            label.setOrientation(LinearLayout.VERTICAL);
            label.setPadding(dp(12), dp(10), dp(8), dp(10));
            label.setBackground(home.ripple(selected ? 0xffefedff : Color.TRANSPARENT, 14));
            TextView name = home.text(
                display + (selected ? "   ·   当前" : ""), 16, selected ? Home.VIOLET : Home.INK, true);
            name.setSingleLine();
            label.addView(name);
            String origin = getPreferences(0).getString("source." + id, "");
            String detail = origin.isEmpty() ? (display.equals(id) ? "本地角色包" : id)
                                             : (display.equals(id) ? origin : origin + "  ·  " + id);
            TextView sub = home.text(detail, 12, Home.MUTED, false);
            sub.setSingleLine();
            label.addView(sub);
            final int index = i;
            label.setOnClickListener(v -> {
                if (actions.close())
                    return;
                dialog.dismiss();
                if (!selected)
                    load(null, index);
            });
            Button remove = home.button("删除", false);
            remove.setTextColor(0xffaf334e);
            remove.setBackground(home.ripple(0xfffff1f3, 12));
            remove.setContentDescription("删除角色 " + id);
            remove.setOnClickListener(v -> {
                actions.close();
                String after = entries.length() == 1 ? "删除后将恢复内置角色。"
                                                     : (selected ? "删除后将切换到其他角色。" : "");
                new android.app.AlertDialog.Builder(this)
                    .setTitle("删除「" + display + "」？")
                    .setMessage("仅删除应用中的这个角色和部件偏好，保留原始 .cvclk 文件。" + after
                        + "\n\n" + detail)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("删除",
                        (d, which) -> {
                            dialog.dismiss();
                            load(null, -1, id);
                        })
                    .show();
            });
            rows.addView(new SwipeRow(this, actions, label, remove));
        }
        dialog.show();
    }
    protected void onDestroy() {
        stage.removeCallbacks(resizeOverlay);
        closePet();
        super.onDestroy();
    }
    void load(Uri uri, int choice) {
        load(uri, choice, null);
    }
    void load(Uri uri, int choice, String deleteId) {
        if (loading)
            return;
        loading = true;
        pick.setEnabled(false);
        status.setText(deleteId == null ? "正在加载角色…" : "正在删除角色…");
        new Thread(() -> {
            String step = deleteId != null ? "删除角色"
                : choice == -2             ? "导入角色包"
                : choice == -1             ? "恢复角色"
                                           : "切换角色";
            File input = null;
            try {
                File dir = getNoBackupFilesDir();
                Pet next = new Pet();
                if (deleteId != null) {
                    int result = Motion.remove(dir.getAbsolutePath(),
                        deleteId.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    if (result != 1)
                        throw Motion.failure("Store.remove", result);
                    step = "角色已删除，切换角色";
                    getPreferences(0)
                        .edit()
                        .remove("visible." + deleteId)
                        .remove("source." + deleteId)
                        .remove("count." + deleteId)
                        .apply();
                }
                if (uri != null) {
                    input = new File(dir, "input.cvclk");
                    try (InputStream in = getContentResolver().openInputStream(uri);
                        OutputStream out = new FileOutputStream(input)) {
                        if (in == null)
                            throw new IOException("文件提供程序未返回可读数据");
                        byte[] buf = new byte[32768];
                        int n, total = 0;
                        while ((n = in.read(buf)) != -1) {
                            if ((total += n) > 32 * 1024 * 1024)
                                throw new IOException("角色包超过 32 MiB 上限");
                            out.write(buf, 0, n);
                        }
                        if (total == 0)
                            throw new IOException("角色包为空（0 字节）");
                    }
                }
                String filename = PackageCard.displayName(getContentResolver(), uri);
                int r = Motion.load(dir.getAbsolutePath(), choice, next);
                if (r != 1)
                    throw Motion.failure("Clickling.load", r);
                PackageCard.remember(getPreferences(0), next.info, filename);
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        Reports.guard(this, "显示角色失败", () -> activate(next));
                        if (deleteId != null)
                            Toast.makeText(this, "角色已删除", Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception | LinkageError e) {
                String title = step + "失败";
                Reports.error(this, title, e);
                runOnUiThread(() -> {
                    if (!isDestroyed())
                        status.setText(pet == null ? title : "轻点互动  ·  左右滑动摸头");
                });
            } finally {
                if (input != null && input.exists() && !input.delete())
                    Reports.report(this, "清理临时文件失败", "无法删除本次导入的临时副本。");
                runOnUiThread(() -> {
                    loading = false;
                    library.setEnabled(pet != null);
                    pick.setEnabled(true);
                });
            }
        }, "CharacterIO").start();
    }
    @Override
    protected void onPostResume() {
        super.onPostResume();
        ((Reports) getApplication()).resume(this);
    }
    @Override
    protected void onPause() {
        ((Reports) getApplication()).pause(this);
        super.onPause();
    }
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == 42 && result == RESULT_OK) {
            if (data == null || data.getData() == null)
                Reports.report(this, "导入角色包失败", "文件选择器没有返回文件地址。");
            else
                load(data.getData(), -2);
        }
    }
    public void onCreate(Bundle b) {
        super.onCreate(b);
        fx = getPreferences(0).getInt("petX", dp(16));
        fy = getPreferences(0).getInt("petY", dp(120));
        home = new Home(this);
        home.build();
        library.setOnClickListener(v -> Reports.guard(this, "打开角色列表失败", this::showLibrary));
        parts.setOnClickListener(v -> Reports.guard(this, "打开部件列表失败", this::showParts));
        toggle.setOnClickListener(v -> togglePet());
        pick.setOnClickListener(v
            -> Reports.guard(this, "打开文件选择器失败",
                ()
                    -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                                  .setType("*/*")
                                                  .addCategory(Intent.CATEGORY_OPENABLE),
                        42)));
        load(null, -1);
    }
}
