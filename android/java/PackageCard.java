// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.app.*;
import android.content.*;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.*;
import android.widget.*;
import org.json.*;

// Keep document metadata separate from Clickling's character files.
final class PackageCard extends LinearLayout {
    private final TextView heading, file, credit, stats;
    private final Lab host;
    private JSONObject info;
    private String source, count, artist, name;

    PackageCard(Lab activity) {
        super(activity);
        host = activity;
        setOrientation(VERTICAL);
        setPadding(dp(20), dp(15), dp(20), dp(15));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xfaffffff);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0xffeeeeff);
        setBackground(bg);
        setVisibility(GONE);
        heading = line(14, 0xff6253d5);
        heading.setText(host.tr(R.string.details));
        file = line(19, 0xff252541);
        file.setTypeface(Typeface.DEFAULT_BOLD);
        credit = line(14, 0xff444469);
        stats = line(13, 0xff676982);
        setOnClickListener(v -> details());
    }
    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
    private TextView line(int size, int color) {
        TextView t = new TextView(host);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setPadding(0, dp(2), 0, dp(2));
        addView(t, new LayoutParams(-1, -2));
        return t;
    }
    static String displayName(ContentResolver resolver, Uri uri) {
        if (uri == null)
            return "";
        try (Cursor c = resolver.query(
                 uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && !c.isNull(0))
                return c.getString(0);
        } catch (RuntimeException ignored) {
        }
        return "";
    }
    static void remember(SharedPreferences prefs, JSONObject meta, String filename) {
        boolean builtin = meta.optBoolean("bundled");
        JSONArray ids = meta.optJSONArray("addedIds");
        if (!builtin && (ids == null || ids.length() == 0))
            return;
        int n = builtin ? 1 : ids.length();
        SharedPreferences.Editor change = prefs.edit();
        for (int i = 0; i < n; i++) {
            String id = builtin ? meta.optString("id") : ids.optString(i);
            change.putString("source." + id, builtin ? null : filename);
            change.putBoolean("builtin." + id, builtin);
            change.putInt("count." + id, n + meta.optInt("skipped"));
        }
        change.apply();
    }
    static String source(Lab context, SharedPreferences prefs, String id) {
        String file = prefs.getString("source." + id, "");
        // Older builds stored the Chinese label instead of a flag.
        return prefs.getBoolean("builtin." + id, file.equals("内置角色"))
            ? context.tr(R.string.builtin) : file;
    }
    void bind(JSONObject meta, SharedPreferences prefs, int mask) {
        heading.setText(host.tr(R.string.details));
        info = meta;
        String id = meta.optString("id");
        source = source(host, prefs, id);
        boolean missing = source.isEmpty();
        if (source.isEmpty())
            source = host.tr(R.string.no_filename);
        int n = prefs.getInt("count." + id, 0);
        count = n == 0 ? host.tr(R.string.unknown) : String.valueOf(n);
        artist = meta.optString("artist", "").trim();
        if (artist.isEmpty())
            artist = host.tr(R.string.uncredited);
        name = meta.optString("name", "").trim();
        if (name.isEmpty())
            name = id;
        file.setText(missing ? name : source);
        credit.setText(host.tr(R.string.artist, artist));
        JSONArray list = meta.optJSONArray("options");
        int enabled = 0;
        for (int i = 0; i < list.length(); i++)
            if ((mask & (1 << list.optJSONObject(i).optInt("index"))) != 0)
                enabled++;
        stats.setMaxLines(2);
        stats.setText((n == 0 ? "" : host.tr(R.string.pack_count, n) + "  ·  ")
            + host.tr(R.string.stats, enabled, list.length(), meta.optInt("poses")));
        setVisibility(VISIBLE);
    }
    private void details() {
        StringBuilder text = new StringBuilder(source).append("\n\n")
            .append(host.tr(R.string.metadata, name, artist, count,
                info.optJSONArray("options").length(), info.optInt("lines")));
        if (info.optBoolean("locked"))
            text.append("\n" + host.tr(R.string.locked));
        else if (info.optBoolean("protected"))
            text.append("\n" + host.tr(R.string.protected_pet));
        JSONObject a = info.optJSONObject("author");
        if (a != null) {
            String[] keys = {"link", "memo", "stream", "edit", "redistribute", "credit", "warnEtc"};
            String[] labels = {host.tr(R.string.author_link), host.tr(R.string.description), host.tr(R.string.streaming), host.tr(R.string.editing), host.tr(R.string.sharing), host.tr(R.string.attribution), host.tr(R.string.notes)};
            for (int i = 0; i < keys.length; i++) {
                String value = a.optString(keys[i], "").trim();
                if (!value.isEmpty())
                    text.append("\n\n").append(labels[i]).append("    ").append(value);
            }
        }
        new AlertDialog.Builder(host)
            .setTitle(host.tr(R.string.pack_info))
            .setMessage(text)
            .setPositiveButton(host.tr(R.string.close), null)
            .show();
    }
}
