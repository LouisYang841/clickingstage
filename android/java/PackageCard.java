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
    private final TextView file, credit, stats;
    private final Activity host;
    private JSONObject info;
    private String source, count, artist, name;

    PackageCard(Activity activity) {
        super(activity);
        host = activity;
        setOrientation(VERTICAL);
        setPadding(dp(16), dp(11), dp(16), dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xfaffffff);
        bg.setCornerRadius(dp(18));
        bg.setStroke(dp(1), 0xffd5e6f4);
        setBackground(bg);
        setVisibility(GONE);
        TextView heading = line(12, 0xff2164ae);
        heading.setText("角色包信息     ·     点按查看详情  ›");
        file = line(17, 0xff102f50);
        file.setTypeface(Typeface.DEFAULT_BOLD);
        credit = line(14, 0xff294c6a);
        stats = line(13, 0xff47617b);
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
            change.putString("source." + id, builtin ? "内置角色" : filename);
            change.putInt("count." + id, n + meta.optInt("skipped"));
        }
        change.apply();
    }
    void bind(JSONObject meta, SharedPreferences prefs, int mask) {
        info = meta;
        String id = meta.optString("id");
        source = prefs.getString("source." + id, "");
        if (source.isEmpty())
            source = "本地角色包（未记录文件名）";
        int n = prefs.getInt("count." + id, 0);
        count = n == 0 ? "未记录" : String.valueOf(n);
        artist = meta.optString("artist", "").trim();
        if (artist.isEmpty())
            artist = "未署名";
        name = meta.optString("name", "").trim();
        if (name.isEmpty())
            name = id;
        file.setText(source);
        credit.setText("角色  " + name + "    ·    作者  " + artist);
        JSONArray list = meta.optJSONArray("options");
        int enabled = 0;
        for (int i = 0; i < list.length(); i++)
            if ((mask & (1 << list.optJSONObject(i).optInt("index"))) != 0)
                enabled++;
        stats.setText((n == 0 ? "" : "包内 " + n + " 个角色    ·    ") + "部件 " + enabled + "/"
            + list.length() + "    ·    姿势图 " + meta.optInt("poses") + " 张");
        setVisibility(VISIBLE);
    }
    private void details() {
        StringBuilder text = new StringBuilder(source)
                                 .append("\n\n当前角色    ")
                                 .append(name)
                                 .append("\n作者    ")
                                 .append(artist)
                                 .append("\n包内角色数    ")
                                 .append(count)
                                 .append("\n可切换部件    ")
                                 .append(info.optJSONArray("options").length())
                                 .append("\n点击台词    ")
                                 .append(info.optInt("lines"))
                                 .append(" 条");
        if (info.optBoolean("locked"))
            text.append("\n角色已锁定");
        else if (info.optBoolean("protected"))
            text.append("\n角色已受保护");
        JSONObject a = info.optJSONObject("author");
        if (a != null) {
            String[] keys = {"link", "memo", "stream", "edit", "redistribute", "credit", "warnEtc"};
            String[] labels = {"作者链接", "说明", "直播", "编辑", "再分发", "署名", "注意事项"};
            for (int i = 0; i < keys.length; i++) {
                String value = a.optString(keys[i], "").trim();
                if (!value.isEmpty())
                    text.append("\n\n").append(labels[i]).append("    ").append(value);
            }
        }
        new AlertDialog.Builder(host)
            .setTitle("角色包信息")
            .setMessage(text)
            .setPositiveButton("关闭", null)
            .show();
    }
}
