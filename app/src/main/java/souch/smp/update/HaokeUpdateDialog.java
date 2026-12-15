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
package souch.smp.update;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import souch.smp.AppLocaleHelper;
import souch.smp.R;
import souch.smp.update.HaokeUpdateModels.ReleaseInfo;

/**
 * Style D ceramic update notification dialog presenting verified release notes,
 * user-clicked haoke.org release page link, 24-hour Later snooze, and Ignore controls.
 */
public final class HaokeUpdateDialog {

    private HaokeUpdateDialog() {
    }

    @NonNull
    public static AlertDialog show(
            @NonNull Context context,
            @NonNull ReleaseInfo release,
            @NonNull HaokeUpdateManager updateManager,
            @Nullable Runnable onDismissed) {
        boolean zh = AppLocaleHelper.isChinesePrimary();
        String notes = release.localizedNotes(zh);
        String body = context.getString(R.string.update_dialog_version, release.versionName)
                + (notes.isEmpty() ? "" : ("\n\n" + notes));

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(R.string.update_dialog_title)
                .setMessage(body)
                .setPositiveButton(R.string.update_btn_open_page, (d, w) -> {
                    updateManager.markPresented(release);
                    openReleasePage(context, release.pageUrl);
                })
                .setNeutralButton(R.string.update_btn_later, (d, w) -> updateManager.snoozeLater(release))
                .setNegativeButton(R.string.update_btn_ignore, (d, w) -> updateManager.ignoreVersion(release))
                .create();
        dialog.setOnDismissListener(d -> {
            if (onDismissed != null) {
                onDismissed.run();
            }
        });
        dialog.show();
        return dialog;
    }

    private static void openReleasePage(@NonNull Context context, @NonNull String pageUrl) {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl));
        intent.addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(context, R.string.open_browser_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
