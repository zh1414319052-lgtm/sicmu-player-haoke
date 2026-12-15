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
import android.content.res.AssetManager;
import android.os.Build;
import android.os.Bundle;
import android.text.Html;
import android.text.Spanned;
import android.text.method.ScrollingMovementMethod;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class ChangelogsActivity extends AppCompatActivity {
    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Parameters params = new ParametersImpl(this);
        int themePref = params.getTheme();
        setTheme(Theme.resolveThemeResId(this, themePref));
        super.onCreate(savedInstanceState);

        setContentView(R.layout.changelogs);

        boolean light = Theme.isLightTheme(this, themePref);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            int barColor = light ? ContextCompat.getColor(this, R.color.IndCanvas)
                    : ContextCompat.getColor(this, R.color.VinylDarkBar);
            getWindow().setStatusBarColor(barColor);
            getWindow().setNavigationBarColor(barColor);
        }
        WindowInsetsControllerCompat controller =
                ViewCompat.getWindowInsetsController(getWindow().getDecorView());
        if (controller != null) {
            controller.setAppearanceLightStatusBars(light);
            controller.setAppearanceLightNavigationBars(light);
        }

        View root = findViewById(R.id.changelogs_layout);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        ImageView appButton = findViewById(R.id.app_button);
        if (Theme.isIndustrial(this, themePref)) {
            appButton.setImageResource(R.mipmap.ic_launcher);
        } else {
            appButton.setBackgroundResource(R.drawable.ic_actionbar_launcher_anim);
        }
        findViewById(R.id.actions_bar).setOnClickListener(view -> finish());

        Button closeButton = findViewById(R.id.close_button);
        closeButton.setOnClickListener(view -> finish());

        TextView changelogsTextview = findViewById(R.id.changelogs_text);
        changelogsTextview.setMovementMethod(new ScrollingMovementMethod());
        String html = getChangelogsHTMLText();
        Spanned spanned = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                ? Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY)
                : Html.fromHtml(html);
        changelogsTextview.setText(spanned);
    }

    public String getChangelogsHTMLText() {
        StringBuilder logText = new StringBuilder();
        AssetManager assetManager = getAssets();
        final String changelogsAssetDir = "changelogs";
        try {
            String[] logs = assetManager.list(changelogsAssetDir);
            if (logs == null) return "";
            Arrays.sort(logs, Collections.reverseOrder());

            for (String log : logs) {
                final String logFilepath = changelogsAssetDir + "/" + log;
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(assetManager.open(logFilepath), StandardCharsets.UTF_8))) {
                    boolean firstLine = true;
                    String mLine;
                    while ((mLine = reader.readLine()) != null) {
                        if (firstLine) {
                            logText.append("<b>").append(mLine).append("</b>");
                        } else {
                            logText.append(mLine);
                        }
                        logText.append("<br />");
                        firstLine = false;
                    }
                    logText.append("<br />");
                }
            }
        } catch (IOException ioe) {
            Log.w("Changelogs", "error listing log: " + ioe);
        }
        return logText.toString();
    }
}
