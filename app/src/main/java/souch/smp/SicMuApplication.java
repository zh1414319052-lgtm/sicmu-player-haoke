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

import android.app.Application;
import android.content.Context;
import android.content.res.Configuration;

import androidx.annotation.NonNull;

import souch.smp.update.HaokeUpdateManager;

public class SicMuApplication extends Application {
    private static volatile HaokeUpdateManager updateManager;

    @NonNull
    public static HaokeUpdateManager getUpdateManager(@NonNull Context context) {
        HaokeUpdateManager mgr = updateManager;
        if (mgr == null) {
            synchronized (SicMuApplication.class) {
                mgr = updateManager;
                if (mgr == null) {
                    mgr = new HaokeUpdateManager(context.getApplicationContext());
                    updateManager = mgr;
                }
            }
        }
        return mgr;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(base));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        AppLocaleHelper.applyToApplication(this);
        getUpdateManager(this);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        AppLocaleHelper.applyToApplication(this);
    }
}
