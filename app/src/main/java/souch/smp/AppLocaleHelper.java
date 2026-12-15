/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2015  Mathieu Souchaud
 * Copyright (C) 2026  Haoke Community Optimization
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package souch.smp;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.LocaleList;

import java.util.Locale;

/**
 * Resolves the application UI language strictly from the FIRST entry in the system
 * preferred language list (never scanning secondary fallback entries):
 *   - Any zh* variant (zh, zh-CN, zh-TW, zh-HK, zh-MO, zh-SG, zh-Hans, zh-Hant) -> Simplified Chinese (zh-CN)
 *   - en* or any non-zh language (or unknown) -> English (en)
 */
public final class AppLocaleHelper {
    private AppLocaleHelper() {}

    public static Locale getSystemPrimaryLocale() {
        try {
            Resources sysRes = Resources.getSystem();
            if (sysRes != null) {
                Configuration sysConfig = sysRes.getConfiguration();
                if (sysConfig != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        LocaleList list = sysConfig.getLocales();
                        if (list != null && !list.isEmpty()) {
                            Locale first = list.get(0);
                            if (first != null) {
                                return first;
                            }
                        }
                    }
                    @SuppressWarnings("deprecation")
                    Locale legacy = sysConfig.locale;
                    if (legacy != null) {
                        return legacy;
                    }
                }
            }
        } catch (Throwable ignored) {
            // Fall through to English fallback when system resources are unavailable
        }
        return Locale.ENGLISH;
    }

    public static Locale resolveAppLocale(Locale primaryLocale) {
        if (primaryLocale == null) {
            return Locale.ENGLISH;
        }
        String language = primaryLocale.getLanguage();
        if (language != null && "zh".equalsIgnoreCase(language.trim())) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return Locale.ENGLISH;
    }

    public static Locale resolveAppLocaleFromLanguageTags(String... languageTags) {
        if (languageTags == null || languageTags.length == 0 || languageTags[0] == null) {
            return Locale.ENGLISH;
        }
        String first = languageTags[0].trim();
        if (first.isEmpty()) {
            return Locale.ENGLISH;
        }
        String normalized = first.replace('_', '-').toLowerCase(Locale.ROOT);
        if ("zh".equals(normalized) || normalized.startsWith("zh-")) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return Locale.ENGLISH;
    }

    public static boolean isChinesePrimary() {
        Locale target = resolveAppLocale(getSystemPrimaryLocale());
        return "zh".equalsIgnoreCase(target.getLanguage());
    }

    public static Context wrapContext(Context base) {
        if (base == null) {
            return null;
        }
        Locale target = resolveAppLocale(getSystemPrimaryLocale());
        Locale.setDefault(target);

        Resources res = base.getResources();
        if (res == null) {
            return base;
        }
        Configuration config = new Configuration(res.getConfiguration());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocale(target);
            LocaleList singleList = new LocaleList(target);
            LocaleList.setDefault(singleList);
            config.setLocales(singleList);
            return base.createConfigurationContext(config);
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            config.setLocale(target);
            return base.createConfigurationContext(config);
        } else {
            @SuppressWarnings("deprecation")
            Configuration legacyConfig = config;
            legacyConfig.locale = target;
            @SuppressWarnings("deprecation")
            android.util.DisplayMetrics dm = res.getDisplayMetrics();
            res.updateConfiguration(legacyConfig, dm);
            return base;
        }
    }

    public static void applyToApplication(Context appContext) {
        if (appContext == null) {
            return;
        }
        Locale target = resolveAppLocale(getSystemPrimaryLocale());
        Locale.setDefault(target);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            LocaleList.setDefault(new LocaleList(target));
        }
        Resources res = appContext.getResources();
        if (res != null) {
            Configuration config = new Configuration(res.getConfiguration());
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                config.setLocale(target);
                config.setLocales(new LocaleList(target));
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                config.setLocale(target);
            } else {
                @SuppressWarnings("deprecation")
                Locale ignored = config.locale = target;
            }
            @SuppressWarnings("deprecation")
            android.util.DisplayMetrics dm = res.getDisplayMetrics();
            res.updateConfiguration(config, dm);
        }
    }
}
