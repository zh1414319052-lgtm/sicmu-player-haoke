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

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

public class DonateActivity extends AppCompatActivity {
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

        setContentView(R.layout.donate);

        boolean light = Theme.isLightTheme(this, themePref);
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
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

        View root = findViewById(R.id.donate_layout);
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
        findViewById(R.id.actions_bar).setOnClickListener(view -> openDonate(null));

        TextView donateText = findViewById(R.id.donate_text);
        Flavor.SMP_FLAVOR flavor = Flavor.getCurrentFlavor(getApplicationContext());
        if (flavor == Flavor.SMP_FLAVOR.FDROID) {
            donateText.setOnClickListener(view -> openDonate(null));
            findViewById(R.id.pro_button).setVisibility(View.GONE);
        }
        if (flavor == Flavor.SMP_FLAVOR.FREEWARE) {
            donateText.setText(R.string.buy_pro_summary);
            donateText.setOnClickListener(view -> openPro(null));
        }

        Button closeButton = findViewById(R.id.close_button);
        closeButton.setOnClickListener(view -> finish());
    }

    public void openDonate(View view) {
        try {
            startActivity(SettingsPreferenceFragment.GetDonateWebsiteIntent());
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.open_browser_failed, Toast.LENGTH_SHORT).show();
        }
    }

    public void openPro(View view) {
        try {
            startActivity(SettingsPreferenceFragment.GetProWebsiteIntent());
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.open_browser_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
