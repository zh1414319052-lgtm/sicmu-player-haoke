/*
 * SicMu Player - Lightweight music player for Android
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

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.widget.RemoteViews;

import androidx.core.content.ContextCompat;

/**
 * 4x1 Compact Vinyl Studio Home Screen Widget (and shared updater for 4x2 Large Widget).
 */
public class SicMuWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_WIDGET_PLAY_PAUSE = BuildConfig.APPLICATION_ID + ".widget.PLAY_PAUSE";
    public static final String ACTION_WIDGET_NEXT       = BuildConfig.APPLICATION_ID + ".widget.NEXT";
    public static final String ACTION_WIDGET_PREV       = BuildConfig.APPLICATION_ID + ".widget.PREV";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        Context locCtx = AppLocaleHelper.wrapContext(context);
        for (int widgetId : appWidgetIds) {
            RemoteViews rv = buildRemoteViews(locCtx, getLayoutRes(), null, false, null);
            appWidgetManager.updateAppWidget(widgetId, rv);
        }
    }

    protected int getLayoutRes() {
        return R.layout.widget_sicmu_compact;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        String serviceAction = null;
        if (ACTION_WIDGET_PLAY_PAUSE.equals(action)) {
            serviceAction = MusicService.TOGGLEPAUSE_ACTION;
        } else if (ACTION_WIDGET_NEXT.equals(action)) {
            serviceAction = MusicService.NEXT_ACTION;
        } else if (ACTION_WIDGET_PREV.equals(action)) {
            serviceAction = MusicService.PREVIOUS_ACTION;
        }
        if (serviceAction != null) {
            Intent svc = new Intent(context, MusicService.class);
            svc.setAction(serviceAction);
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    svc.putExtra(MusicService.EXTRA_FROM_WIDGET_FG, true);
                    ContextCompat.startForegroundService(context, svc);
                } else {
                    context.startService(svc);
                }
            } catch (Exception ignored) {
            }
        }
    }

    public static void updateAllWidgets(Context context, RowSong song, boolean isPlaying, Bitmap coverBmp) {
        if (context == null) return;
        Context locCtx = AppLocaleHelper.wrapContext(context);
        AppWidgetManager mgr = AppWidgetManager.getInstance(locCtx);
        if (mgr == null) return;

        int[] compactIds = mgr.getAppWidgetIds(new ComponentName(locCtx, SicMuWidgetProvider.class));
        if (compactIds != null && compactIds.length > 0) {
            RemoteViews rv = buildRemoteViews(locCtx, R.layout.widget_sicmu_compact, song, isPlaying, coverBmp);
            for (int id : compactIds) {
                mgr.updateAppWidget(id, rv);
            }
        }

        int[] largeIds = mgr.getAppWidgetIds(new ComponentName(locCtx, SicMuWidgetLargeProvider.class));
        if (largeIds != null && largeIds.length > 0) {
            RemoteViews rv = buildRemoteViews(locCtx, R.layout.widget_sicmu_large, song, isPlaying, coverBmp);
            for (int id : largeIds) {
                mgr.updateAppWidget(id, rv);
            }
        }
    }

    protected static RemoteViews buildRemoteViews(Context context, int layoutRes,
                                                  RowSong song, boolean isPlaying, Bitmap coverBmp) {
        RemoteViews views = new RemoteViews(context.getPackageName(), layoutRes);

        String title = song != null && song.getTitle() != null && !song.getTitle().isEmpty()
                ? song.getTitle() : context.getString(R.string.app_name);
        String artist;
        if (song != null) {
            String a = song.getArtist();
            if (a != null && !a.isEmpty() && !Rows.defaultStr.equals(a) && !"<unknown>".equalsIgnoreCase(a)) {
                artist = a;
            } else {
                artist = song.getFolder() != null ? song.getFolder() : context.getString(R.string.widget_tap_to_open);
            }
        } else {
            artist = context.getString(R.string.widget_tap_to_open);
        }

        views.setTextViewText(R.id.widget_title, title);
        views.setTextViewText(R.id.widget_subtitle, artist);
        if (layoutRes == R.layout.widget_sicmu_large) {
            String folderText = song != null && song.getFolder() != null && !".".equals(song.getFolder())
                    ? song.getFolder() : context.getString(R.string.widget_idle_hint);
            views.setTextViewText(R.id.widget_folder, folderText);
        }

        if (coverBmp != null && !coverBmp.isRecycled()) {
            Bitmap scaled = scaleDownForWidget(coverBmp, layoutRes == R.layout.widget_sicmu_large ? 256 : 144);
            views.setImageViewBitmap(R.id.widget_cover, scaled);
        } else {
            views.setImageViewResource(R.id.widget_cover, R.mipmap.ic_launcher);
        }

        views.setImageViewResource(R.id.widget_play_pause,
                isPlaying ? R.drawable.ic_widget_pause : R.drawable.ic_widget_play);

        // Open main activity when tapping cover or text
        Intent openIntent = new Intent(context, Main.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(context, 100, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, openPi);
        views.setOnClickPendingIntent(R.id.widget_cover, openPi);

        views.setOnClickPendingIntent(R.id.widget_prev,
                buildActionPendingIntent(context, ACTION_WIDGET_PREV, 101));
        views.setOnClickPendingIntent(R.id.widget_play_pause,
                buildActionPendingIntent(context, ACTION_WIDGET_PLAY_PAUSE, 102));
        views.setOnClickPendingIntent(R.id.widget_next,
                buildActionPendingIntent(context, ACTION_WIDGET_NEXT, 103));

        return views;
    }

    private static PendingIntent buildActionPendingIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, SicMuWidgetProvider.class);
        intent.setAction(action);
        return PendingIntent.getBroadcast(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static Bitmap scaleDownForWidget(Bitmap src, int maxPx) {
        int w = src.getWidth();
        int h = src.getHeight();
        if (w <= maxPx && h <= maxPx) return src;
        float ratio = Math.min((float) maxPx / w, (float) maxPx / h);
        int nw = Math.max(1, Math.round(w * ratio));
        int nh = Math.max(1, Math.round(h * ratio));
        try {
            return Bitmap.createScaledBitmap(src, nw, nh, true);
        } catch (Throwable t) {
            return src;
        }
    }
}
