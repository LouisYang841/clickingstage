// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.json.*;
public class Lab extends Activity {
    Home home;
    Music music;
    Player floating, preview;
    Button toggle, pick, library, parts, languageButton;
    boolean restoreOverlay;
    TextView title, status;
    Pet pet;
    PackageCard card;
    boolean loading;
    int statusLabel = R.string.gesture_hint;
    Uri pendingOpen;
    FrameLayout stage;
    String preferenceKey;
    int mask, fx, fy;
    boolean draggingOverlay, displayChanged;
    DisplayManager.DisplayListener displayListener;
    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
    void closePet() {
        unregisterDisplayListener();
        draggingOverlay = false;
        displayChanged = false;
        if (floating != null) {
            Player old = floating;
            Reports.guard(this, tr(R.string.close_failed), () -> getWindowManager().removeView(old));
            floating = null;
            music.sync();
            toggle.setText(tr(R.string.show_pet));
        }
    }
    void registerDisplayListener() {
        if (displayListener != null)
            return;
        DisplayManager dm = getApplicationContext().getSystemService(DisplayManager.class);
        if (dm == null)
            return;
        displayListener = new DisplayManager.DisplayListener() {
            public void onDisplayAdded(int displayId) {}
            public void onDisplayRemoved(int displayId) {}
            public void onDisplayChanged(int displayId) {
                if (floating == null)
                    return;
                Display attached = floating.getDisplay();
                if (attached != null && attached.getDisplayId() != displayId)
                    return;
                if (draggingOverlay)
                    displayChanged = true;
                else
                    reclampOverlay();
            }
        };
        dm.registerDisplayListener(displayListener, new Handler(Looper.getMainLooper()));
    }
    void unregisterDisplayListener() {
        if (displayListener == null)
            return;
        DisplayManager dm = getApplicationContext().getSystemService(DisplayManager.class);
        if (dm != null)
            dm.unregisterDisplayListener(displayListener);
        displayListener = null;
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
    // The overlay belongs to the whole display, even if the activity is split-screen
    // or paused in another orientation in the background.
    Display overlayDisplayDevice() {
        DisplayManager dm = getApplicationContext().getSystemService(DisplayManager.class);
        if (dm == null)
            return null;
        Display attached = floating != null ? floating.getDisplay() : null;
        int id = attached != null ? attached.getDisplayId() : Display.DEFAULT_DISPLAY;
        if (attached == null && Build.VERSION.SDK_INT >= 30) {
            Display own = getDisplay();
            if (own != null)
                id = own.getDisplayId();
        }
        Display d = dm.getDisplay(id);
        return d != null ? d : dm.getDisplay(Display.DEFAULT_DISPLAY);
    }

    @SuppressWarnings("deprecation")
    Rect overlayDisplay() {
        Display display = overlayDisplayDevice();
        if (display != null) {
            Point size = new Point();
            display.getRealSize(size);
            if (size.x > 0 && size.y > 0)
                return new Rect(0, 0, size.x, size.y);
        }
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

    void reclampOverlay() {
        if (floating == null || draggingOverlay)
            return;
        WindowManager.LayoutParams w = (WindowManager.LayoutParams) floating.getLayoutParams();
        if (w == null)
            return;
        int prevX = w.x, prevY = w.y;
        place(floating, w, overlayDisplay(), fx, fy);
        if (w.x != prevX || w.y != prevY) {
            Reports.guard(this, tr(R.string.move_failed),
                () -> getWindowManager().updateViewLayout(floating, w));
        }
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
                        if (w != null) {
                            bounds = overlayDisplay();
                            draggingOverlay = true;
                            displayChanged = false;
                        }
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
                            if (w != null && displayChanged) {
                                bounds = overlayDisplay();
                                displayChanged = false;
                            }
                            place(view, w, bounds, left + Math.round(dx), top + Math.round(dy));
                            Reports.guard(Lab.this, tr(R.string.move_failed),
                                () -> getWindowManager().updateViewLayout(v, w));
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (w != null) {
                            boolean needReclamp = displayChanged;
                            draggingOverlay = false;
                            displayChanged = false;
                            if (needReclamp && gesture != Gesture.LIFT)
                                reclampOverlay();
                        }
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
        Reports.guard(this, tr(R.string.resize_failed), () -> getWindowManager().updateViewLayout(floating, w));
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
        Reports.guard(this, tr(R.string.open_failed), this::changeOverlay);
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
            registerDisplayListener();
            music.sync();
            toggle.setText(tr(R.string.hide_pet));
        } catch (WindowManager.BadTokenException | SecurityException ex) {
            Reports.error(this, tr(R.string.permission_failed), ex);
        }
    }
    void activate(Pet next) {
        pet = next;
        title.setText(next.info.optString("name", next.info.optString("id")));
        String author = next.info.optString("artist", "");
        statusLabel = R.string.gesture_hint;
        status.setText(tr(statusLabel));
        preferenceKey = "visible." + next.info.optString("id");
        int defaults = defaultParts();
        // Pre-0.7 preferences only recorded parts explicitly turned on.
        String oldKey = "parts." + next.info.optString("name", "") + "." + author;
        int old = getPreferences(0).getInt(oldKey, 0);
        mask = getPreferences(0).getInt(preferenceKey, defaults | old);
        if (getPreferences(0).contains(oldKey))
            getPreferences(0).edit().putInt(preferenceKey, mask).remove(oldKey).apply();
        bindCharacterLabels();
        int added = next.info.optInt("added");
        if (added > 0) {
            int skipped = next.info.optInt("skipped"), missing = next.info.optInt("missing");
            int unknown = next.info.optInt("unknown") + next.info.optInt("dropped");
            String msg = tr(R.string.imported, added);
            if (skipped + missing + unknown > 0) {
                msg += "\n" + tr(R.string.skipped, skipped, missing, unknown);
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
                Reports.report(this, tr(R.string.partial), details.toString());
            } else {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            }
        }
        rebuild();
        toggle.setEnabled(true);
        if (restoreOverlay && floating == null && Settings.canDrawOverlays(this))
            togglePet();
        restoreOverlay = false;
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
        Reports.guard(this, tr(R.string.parts_failed), () -> updateParts(flags));
    }
    void updateParts(int flags) {
        mask = flags;
        card.bind(pet.info, getPreferences(0), mask);
        getPreferences(0).edit().putInt(preferenceKey, mask).apply();
        rebuild();
    }
    String partName(JSONObject row) {
        String custom = row.optString("name");
        if (!custom.trim().isEmpty())
            return custom;
        if (row.has("slot"))
            return tr(R.string.head_accessory, row.optInt("slot"));
        switch (row.optString("kind")) {
            case "floppy_ears": return tr(R.string.floppy_ears);
            case "antennae": return tr(R.string.antennae);
            case "ears": return tr(R.string.ears);
            case "hair_tuft": return tr(R.string.hair_tuft);
            case "tail": return tr(R.string.tail);
            case "wings": return tr(R.string.wings);
            case "prop": return tr(R.string.prop);
            default: return tr(R.string.part);
        }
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
            names[i] = partName(row) + "  ·  " + row.optString("id");
            checked[i] = (mask & (1 << row.optInt("index"))) != 0;
        }
        new android.app.AlertDialog.Builder(this)
            .setTitle(tr(R.string.parts))
            .setMultiChoiceItems(names, checked,
                (d, i, on) -> {
                    int bit = 1 << list.optJSONObject(i).optInt("index");
                    flags[0] = on ? flags[0] | bit : flags[0] & ~bit;
                })
            .setNeutralButton(tr(R.string.reset), (d, i) -> applyParts(defaultParts()))
            .setNegativeButton(tr(R.string.cancel), null)
            .setPositiveButton(tr(R.string.apply), (d, i) -> applyParts(flags[0]))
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
        rows.addView(home.text(tr(R.string.swipe_hint), 12, Home.MUTED, false));
        android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(this)
                                             .setTitle(tr(R.string.library))
                                             .setView(scroll)
                                             .setNegativeButton(tr(R.string.done), null)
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
                display + (selected ? "   ·   " + tr(R.string.current) : ""), 16, selected ? Home.VIOLET : Home.INK, true);
            name.setSingleLine();
            label.addView(name);
            String origin = PackageCard.source(this, getPreferences(0), id);
            String detail = origin.isEmpty() ? (display.equals(id) ? tr(R.string.local_pack) : id)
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
            Button remove = home.button(tr(R.string.delete), false);
            remove.setTextColor(0xffaf334e);
            remove.setBackground(home.ripple(0xfffff1f3, 12));
            remove.setContentDescription(tr(R.string.delete_hint, id));
            remove.setOnClickListener(v -> {
                actions.close();
                String after = entries.length() == 1 ? tr(R.string.restore_builtin)
                                                     : (selected ? tr(R.string.switch_after) : "");
                new android.app.AlertDialog.Builder(this)
                    .setTitle(tr(R.string.delete_title, display))
                    .setMessage(tr(R.string.delete_text) + (after.isEmpty() ? "" : "\n" + after)
                        + "\n\n" + detail)
                    .setNegativeButton(tr(R.string.cancel), null)
                    .setPositiveButton(tr(R.string.delete),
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
    @Override
    protected void onStart() {
        super.onStart();
        music.visible(true);
    }

    @Override
    protected void onStop() {
        music.visible(false);
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == Music.REQUEST)
            music.permissionResult();
    }

    @Override
    protected void onDestroy() {
        stage.removeCallbacks(resizeOverlay);
        closePet();
        music.destroy();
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
        languageButton.setEnabled(false);
        statusLabel = deleteId == null ? R.string.loading_pet : R.string.deleting;
        status.setText(tr(statusLabel));
        new Thread(() -> {
            int step = deleteId != null ? R.string.delete_failed
                : choice == -2 ? R.string.import_failed
                : choice == -1 ? R.string.restore_failed : R.string.switch_failed;
            File input = null;
            try {
                File dir = getNoBackupFilesDir();
                Pet next = new Pet();
                if (deleteId != null) {
                    int result = Motion.remove(dir.getAbsolutePath(),
                        deleteId.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    if (result != 1)
                        throw Motion.failure("Store.remove", result);
                    step = R.string.after_failed;
                    getPreferences(0)
                        .edit()
                        .remove("visible." + deleteId)
                        .remove("source." + deleteId)
                        .remove("builtin." + deleteId)
                        .remove("count." + deleteId)
                        .apply();
                }
                if (uri != null) {
                    input = new File(dir, "input.cvclk");
                    try (InputStream in = getContentResolver().openInputStream(uri);
                        OutputStream out = new FileOutputStream(input)) {
                        if (in == null)
                            throw new IOException(tr(R.string.unreadable));
                        byte[] buf = new byte[32768];
                        int n, total = 0;
                        while ((n = in.read(buf)) != -1) {
                            if ((total += n) > 32 * 1024 * 1024)
                                throw new IOException(tr(R.string.too_large));
                            out.write(buf, 0, n);
                        }
                        if (total == 0)
                            throw new IOException(tr(R.string.empty_pack));
                    }
                }
                String filename = PackageCard.displayName(getContentResolver(), uri);
                int r = Motion.load(dir.getAbsolutePath(), choice, next);
                if (r != 1)
                    throw Motion.failure("Clickling.load", r);
                PackageCard.remember(getPreferences(0), next.info, filename);
                runOnUiThread(() -> {
                    if (!isDestroyed() && !isFinishing()) {
                        Reports.guard(this, tr(R.string.display_failed), () -> activate(next));
                        if (deleteId != null)
                            Toast.makeText(this, tr(R.string.deleted), Toast.LENGTH_SHORT).show();
                    }
                });
            } catch (Exception | LinkageError e) {
                int failure = step;
                Reports.error(this, tr(failure), e);
                runOnUiThread(() -> {
                    if (isDestroyed())
                        return;
                    statusLabel = pet == null ? failure : R.string.gesture_hint;
                    status.setText(tr(statusLabel));
                    if (pet == null)
                        title.setText(tr(R.string.no_character));
                });
            } finally {
                if (input != null && input.exists() && !input.delete())
                    Reports.report(this, tr(R.string.cleanup_failed), tr(R.string.cleanup_reason));
                runOnUiThread(() -> {
                    loading = false;
                    library.setEnabled(pet != null);
                    pick.setEnabled(true);
                    languageButton.setEnabled(true);
                    if (pendingOpen != null && !isDestroyed() && !isFinishing()) {
                        Uri nextUri = pendingOpen;
                        pendingOpen = null;
                        load(nextUri, -2);
                    }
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
        if (request == Music.SHARE) {
            music.shareResult(result, data);
            return;
        }
        if (request == 42 && result == RESULT_OK) {
            if (data == null || data.getData() == null)
                Reports.report(this, tr(R.string.import_failed), tr(R.string.missing_uri));
            else
                load(data.getData(), -2);
        }
    }
    private boolean openPackage(Intent intent) {
        if (!Intent.ACTION_VIEW.equals(intent.getAction())
            || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0)
            return false;
        Uri uri = intent.getData();
        String name = uri == null ? null : uri.getLastPathSegment();
        if (name == null || !"content".equals(uri.getScheme())
            || !name.toLowerCase(java.util.Locale.ROOT).endsWith(".cvclk")) {
            Reports.report(this, tr(R.string.import_failed), tr(R.string.invalid_uri));
            return false;
        }
        if (!loading)
            load(uri, -2);
        else if (pendingOpen == null)
            pendingOpen = uri;
        else
            Reports.report(this, tr(R.string.import_failed), tr(R.string.busy));
        return true;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openPackage(intent);
    }

    private Language language;
    private volatile android.content.res.Resources strings;

    String tr(int id, Object... args) {
        return args.length == 0 ? strings.getString(id) : strings.getString(id, args);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        if (home != null)
            refreshLanguage(language.current(this));
        reclampOverlay();
    }

    void updateLanguageButton() {
        String next = language.nextName();
        languageButton.setText(next);
        languageButton.setContentDescription(tr(R.string.switch_language, next));
    }

    void cycleLanguage() {
        refreshLanguage(language.advance());
    }

    private void refreshLanguage(android.content.res.Resources next) {
        if (next == strings)
            return;
        strings = next;
        home.refreshLabels();
        toggle.setText(tr(floating == null ? R.string.show_pet : R.string.hide_pet));
        status.setText(tr(statusLabel));
        if (pet != null) {
            bindCharacterLabels();
        } else {
            title.setText(tr(loading ? R.string.loading : R.string.no_character));
            library.setText(tr(R.string.library));
        }
    }

    private void bindCharacterLabels() {
        card.bind(pet.info, getPreferences(0), mask);
        int n = pet.info.optJSONArray("options").length();
        parts.setVisibility(n == 0 ? View.GONE : View.VISIBLE);
        parts.setText(tr(R.string.parts_count, n));
        library.setText(tr(R.string.library_count, pet.info.optJSONArray("library").length()));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("overlay", floating != null || restoreOverlay);
        super.onSaveInstanceState(out);
    }

    @Override
    public void onCreate(Bundle b) {
        super.onCreate(b);
        restoreOverlay = b != null && b.getBoolean("overlay");
        language = new Language(this);
        strings = language.current(this);
        fx = getPreferences(0).getInt("petX", dp(16));
        fy = getPreferences(0).getInt("petY", dp(120));
        home = new Home(this);
        home.build();
        library.setOnClickListener(v -> Reports.guard(this, tr(R.string.library_failed), this::showLibrary));
        parts.setOnClickListener(v -> Reports.guard(this, tr(R.string.show_parts_failed), this::showParts));
        toggle.setOnClickListener(v -> togglePet());
        pick.setOnClickListener(v
            -> Reports.guard(this, tr(R.string.picker_failed),
                ()
                    -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                                  .setType("*/*")
                                                  .addCategory(Intent.CATEGORY_OPENABLE),
                        42)));
        if (b != null || !openPackage(getIntent()))
            load(null, -1);
    }
}
