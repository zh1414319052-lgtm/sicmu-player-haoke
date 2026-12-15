/*
 * SicMu Player - Lightweight music player for Android
 * Copyright (C) 2022  Mathieu Souchaud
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

public class Theme {
    public static final int BLOOD = 0;
    public static final int NIGHT = 1;
    public static final int WHITE = 2;
    public static final int SYSTEM = 3;

    public static boolean isSystemNightMode(Context context) {
        if (context == null || context.getResources() == null) {
            return true;
        }
        int nightFlags = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return nightFlags == Configuration.UI_MODE_NIGHT_YES;
    }

    public static boolean isLightTheme(Context context, int themePref) {
        if (themePref == WHITE) {
            return true;
        }
        if (themePref == SYSTEM) {
            return !isSystemNightMode(context);
        }
        return false;
    }

    public static int resolveThemeResId(Context context, int themePref) {
        switch (themePref) {
            case NIGHT:
                return R.style.AppThemeDark;
            case WHITE:
                return R.style.AppThemeWhite;
            case SYSTEM:
                return isSystemNightMode(context) ? R.style.AppTheme : R.style.AppThemeWhite;
            case BLOOD:
            default:
                return R.style.AppTheme;
        }
    }

    public static int resolveSettingsThemeResId(Context context, int themePref) {
        switch (themePref) {
            case NIGHT:
                return R.style.SettingsThemeDark;
            case WHITE:
                return R.style.SettingsThemeLight;
            case SYSTEM:
                return isSystemNightMode(context) ? R.style.SettingsThemeBlood : R.style.SettingsThemeLight;
            case BLOOD:
            default:
                return R.style.SettingsThemeBlood;
        }
    }
}
