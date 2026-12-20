// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.app.*;
import android.content.*;
import android.graphics.Typeface;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;

// One foreground dialog at a time, including failures from the GL and IO threads.
public final class Reports extends Application {
    private static final int LIMIT = 16000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Issue> pending = new ArrayDeque<>();
    private Lab foreground;
    private AlertDialog dialog;
    private String version;

    private static final class Issue {
        final String title, text;
        final boolean previousCrash;
        Issue(String title, String text) {
            this(title, text, false);
        }
        Issue(String title, String text, boolean previousCrash) {
            this.previousCrash = previousCrash;
            this.title = title;
            this.text = text;
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
            version = "?";
        }
        // Never continue a broken main loop. Preserve a bounded report locally,
        // then let Android's normal crash handler terminate the process.
        File last = new File(getNoBackupFilesDir(), "last-java-error.txt");
        Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
        if (original != null) {
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                try {
                    if (!(error instanceof OutOfMemoryError)) {
                        String body = format(thread.getName(), trace(error));
                        Files.write(last.toPath(), body.getBytes(StandardCharsets.UTF_8));
                    }
                } catch (Exception ignored) {
                    // Storage can itself be the cause of the crash.
                } finally {
                    original.uncaughtException(thread, error);
                }
            });
        }
        if (last.isFile()) {
            try {
                String text = new String(Files.readAllBytes(last.toPath()), StandardCharsets.UTF_8);
                pending.add(new Issue("", text, true));
                Files.deleteIfExists(last.toPath());
            } catch (IOException ignored) {
                // A failed read must not stop startup.
            }
        }
    }

    private static String trace(Throwable e) {
        StringWriter out = new StringWriter();
        e.printStackTrace(new PrintWriter(out));
        return out.toString();
    }

    private String format(String thread, String message) {
        if (message.length() > LIMIT)
            message = message.substring(0, LIMIT) + "\n… (report truncated)";
        message = message.replaceAll("(?i)(content|file)://[^\\s]+", "[file URI]")
                      .replaceAll("/(storage/|sdcard/|data/)[^\\s]+", "[local path]");
        return "clickingStage " + version + "  ·  Android " + Build.VERSION.RELEASE + " (API "
            + Build.VERSION.SDK_INT + ")\nThread: " + thread + "\n\n" + message;
    }

    static void error(Context c, String title, Throwable error) {
        report(c, title, trace(error));
    }

    static void report(Context c, String title, String message) {
        Reports app = (Reports) c.getApplicationContext();
        Issue issue = new Issue(title, app.format(Thread.currentThread().getName(), message));
        app.main.post(() -> {
            for (Issue other : app.pending)
                if (other.title.equals(title) && other.text.equals(issue.text))
                    return;
            if (app.pending.size() < 5)
                app.pending.add(issue);
            app.showNext();
        });
    }

    static void guard(Context c, String title, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException | LinkageError e) {
            error(c, title, e);
        }
    }

    void resume(Lab activity) {
        foreground = activity;
        showNext();
    }

    void pause(Lab activity) {
        if (foreground != activity)
            return;
        foreground = null;
        if (dialog != null) {
            dialog.setOnDismissListener(null);
            dialog.dismiss();
            dialog = null;
        }
    }

    private void showNext() {
        Lab host = foreground;
        Issue issue = pending.peek();
        if (host == null || issue == null || dialog != null || host.isFinishing() || host.isDestroyed())
            return;
        ScrollView scroll = new ScrollView(host);
        TextView details = new TextView(host);
        details.setText(issue.text);
        details.setTextIsSelectable(true);
        details.setTypeface(Typeface.MONOSPACE);
        details.setTextSize(13);
        details.setTextColor(Home.INK);
        details.setPadding(host.dp(22), host.dp(12), host.dp(22), host.dp(16));
        if (issue.previousCrash) {
            LinearLayout content = new LinearLayout(host);
            content.setOrientation(LinearLayout.VERTICAL);
            int current = host.opacity();
            int limit = host.opacityWarningLimit();
            boolean high = current > limit;
            String advice = host.tr(high ? R.string.high_hint : R.string.normal_hint, limit);
            TextView hint = new TextView(host);
            hint.setText(host.tr(R.string.current_opacity, current) + " " + advice);
            hint.setTextSize(14);
            hint.setTextColor(high ? 0xffaa2338 : Home.MUTED);
            hint.setPadding(host.dp(22), host.dp(12), host.dp(22), host.dp(8));
            content.addView(hint);
            content.addView(details);
            scroll.addView(content);
        } else {
            scroll.addView(details);
        }
        String title = issue.previousCrash ? host.tr(R.string.crash) : issue.title;
        AlertDialog box = new AlertDialog.Builder(host)
                              .setTitle(title)
                              .setView(scroll)
                              .setNeutralButton(host.tr(R.string.copy), null)
                              .setPositiveButton(host.tr(R.string.close), null)
                              .create();
        box.setCanceledOnTouchOutside(false);
        box.setOnDismissListener(d -> {
            if (dialog != box)
                return;
            dialog = null;
            pending.poll();
            main.post(this::showNext);
        });
        try {
            box.show();
        } catch (WindowManager.BadTokenException gone) {
            return; // Retry when an activity resumes.
        }
        dialog = box;
        Button copy = box.getButton(AlertDialog.BUTTON_NEUTRAL);
        copy.setOnClickListener(v -> {
            try {
                ClipboardManager clipboard = getSystemService(ClipboardManager.class);
                clipboard.setPrimaryClip(
                    ClipData.newPlainText("clickingStage", title + "\n" + issue.text));
                copy.setText(host.tr(R.string.copied));
            } catch (RuntimeException problem) {
                Toast.makeText(host, host.tr(R.string.copy_failed), Toast.LENGTH_LONG).show();
            }
        });
    }
}
