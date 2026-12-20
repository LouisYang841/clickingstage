// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.SharedPreferences;
import android.os.LocaleList;
import java.util.Locale;

final class Language {
    // The order here is the tap order. System default only determines the starting point.
    private static final String[] TAGS = {"zh-Hans", "en"};
    private final Resources[] tables = new Resources[TAGS.length];
    private final SharedPreferences preferences;
    private int index;

    Language(Context base) {
        preferences = base.getSharedPreferences("language", Context.MODE_PRIVATE);
        for (int i = 0; i < TAGS.length; i++) {
            Configuration override = new Configuration();
            override.setLocales(LocaleList.forLanguageTags(TAGS[i]));
            tables[i] = base.createConfigurationContext(override).getResources();
        }
    }

    static int indexOf(Locale locale) {
        for (int i = 0; i < TAGS.length; i++)
            if (Locale.forLanguageTag(TAGS[i]).getLanguage().equals(locale.getLanguage()))
                return i;
        return java.util.Arrays.asList(TAGS).indexOf("en");
    }

    Resources current(Context context) {
        String tag = preferences.getString("tag", "");
        // The effective locale also preserves an older build’s Android language override.
        LocaleList locales = context.getResources().getConfiguration().getLocales();
        Locale initial = locales.isEmpty() ? Locale.ENGLISH : locales.get(0);
        index = indexOf(tag.isEmpty() ? initial : Locale.forLanguageTag(tag));
        return tables[index];
    }

    private int next() {
        return (index + 1) % TAGS.length;
    }

    String nextName() {
        return tables[next()].getString(R.string.language_name);
    }

    Resources advance() {
        index = next();
        preferences.edit().putString("tag", TAGS[index]).apply();
        return tables[index];
    }
}
