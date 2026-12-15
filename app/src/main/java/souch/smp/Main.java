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

import android.Manifest;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.drawable.AnimationDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import static android.os.Build.VERSION.SDK_INT;

public class Main extends AppCompatActivity {
    private Rows rows;
    private ListView songView;
    private RowsAdapter songAdt;
    ImageButton playButton;

    private MusicService musicSrv;
    private Intent playIntent;
    private boolean serviceBound = false;
    private boolean finishing;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private Timer timer;
    private SeekBar seekbar;
    private boolean touchSeekbar;
    private TextView duration;
    private TextView currDuration;

    private ImageButton posButton;

    private boolean noLock;
    private boolean followSong;

    private boolean seekButtonsOpened;
    private boolean detailsOpened;
    private boolean detailsToggledFollowAuto;
    private boolean hasCoverArt;

    private Parameters params;
    private int appliedThemePref;

    private Vibrator vibrator;
    private AnimationDrawable appAnimation;

    private LinearLayout detailsLayout;
    private LinearLayout seekButtonsLayout;
    private TextView playbackSpeedText;
    private LinearLayout warningLayout;
    private LinearLayout emptyStateLayout;
    private TextView emptyStateTitle;
    private TextView emptyStateSubtitle;
    private View emptyStateActions;

    // Search UI (GitLab #99)
    private LinearLayout searchBarLayout;
    private EditText searchInput;
    private TextView searchCountText;
    private ImageButton searchClearButton;

    private LinearLayout moreButtonsLayout;
    private final Runnable autoCloseMoreButtonsRunnable = () -> {
        if (moreButtonsLayout != null) {
            moreButtonsLayout.setVisibility(View.GONE);
        }
    };

    private ImageButton albumImage;
    private TextView songTitle, songAlbum, songArtist, songMime, warningText;
    ArrayList<ImageButton> ratingButtons = new ArrayList<>();
    private LinearLayout details_rating_layout;
    private LinearLayout details_right_layout;
    private boolean detailsBigCoverArt;
    private int coverArtNum = 0;

    private static final int AUDIO_PERMISSION_REQUEST_CODE = 3;
    private static final int ALL_FILES_PERMISSION_REQUEST_CODE = 1024;
    private static final int SETTINGS_ACTION = 1;

    private boolean hadAudioPermissionOnCreate = false;
    private Uri pendingExternalUri = null;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        params = new ParametersImpl(this);
        appliedThemePref = params.getTheme();
        setTheme(Theme.resolveThemeResId(this, appliedThemePref));

        super.onCreate(savedInstanceState);
        Log.d("Main", "onCreate");

        setContentView(R.layout.activity_main);
        finishing = false;

        applySystemBarAppearanceAndInsets();
        hideSystemBars();

        songView = findViewById(R.id.song_list);
        playButton = findViewById(R.id.play_button);
        playButton.setTag(R.drawable.ic_action_play);
        playButton.setOnTouchListener(touchListener);

        ImageButton gotoButton = findViewById(R.id.goto_button);
        gotoButton.setOnTouchListener(touchListener);
        gotoButton.setOnLongClickListener(gotoSongLongListener);

        posButton = findViewById(R.id.toggle_seek_buttons);
        seekButtonsOpened = false;
        posButton.setImageDrawable(null);
        seekButtonsLayout = findViewById(R.id.seek_buttons_layout);
        seekButtonsLayout.setVisibility(View.GONE);

        warningLayout = findViewById(R.id.warning_layout);
        warningLayout.setVisibility(View.GONE);
        warningText = findViewById(R.id.warning_text);

        emptyStateLayout = findViewById(R.id.empty_state_layout);
        emptyStateTitle = findViewById(R.id.empty_state_title);
        emptyStateSubtitle = findViewById(R.id.empty_state_subtitle);
        emptyStateActions = findViewById(R.id.empty_state_actions);

        searchBarLayout = findViewById(R.id.search_bar_layout);
        searchInput = findViewById(R.id.search_input);
        searchCountText = findViewById(R.id.search_count);
        searchClearButton = findViewById(R.id.search_clear_button);
        setupSearchInput();

        detailsLayout = findViewById(R.id.details_layout);
        detailsLayout.setVisibility(View.GONE);
        detailsToggledFollowAuto = true;

        final int repeatDelta = 260;
        ImageButton prevButton = findViewById(R.id.prev_button);
        prevButton.setOnLongClickListener(prevGroupLongListener);
        prevButton.setOnTouchListener(touchListener);
        ImageButton nextButton = findViewById(R.id.next_button);
        nextButton.setOnLongClickListener(nextGroupLongListener);
        nextButton.setOnTouchListener(touchListener);

        RepeatingImageButton seekButton;
        seekButton = findViewById(R.id.m20_button);
        seekButton.setRepeatListener(rewindListener, repeatDelta);
        seekButton.setOnTouchListener(touchListener);
        seekButton = findViewById(R.id.p20_button);
        seekButton.setRepeatListener(forwardListener, repeatDelta);
        seekButton.setOnTouchListener(touchListener);
        seekButton = findViewById(R.id.m5_button);
        seekButton.setRepeatListener(rewindListener, repeatDelta);
        seekButton.setOnTouchListener(touchListener);
        seekButton = findViewById(R.id.p5_button);
        seekButton.setRepeatListener(forwardListener, repeatDelta);
        seekButton.setOnTouchListener(touchListener);

        songTitle = findViewById(R.id.detail_title);
        songAlbum = findViewById(R.id.detail_album);
        songArtist = findViewById(R.id.detail_artist);
        songMime = findViewById(R.id.detail_mime);

        setupTooltips();

        hadAudioPermissionOnCreate = hasAudioReadPermission();
        askAudioPermissionIfNeeded();

        playIntent = new Intent(this, MusicService.class);
        startAndBindMusicService();

        duration = findViewById(R.id.duration);
        currDuration = findViewById(R.id.curr_duration);
        touchSeekbar = false;
        seekbar = findViewById(R.id.seek_bar);
        seekbar.setOnSeekBarChangeListener(seekBarChangeListener);

        followSong = false;
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);

        applyRowThemeColors();

        ImageView appButton = findViewById(R.id.app_button);
        appButton.setBackgroundResource(R.drawable.ic_actionbar_launcher_anim);
        appAnimation = (AnimationDrawable) appButton.getBackground();

        albumImage = findViewById(R.id.album_image);
        albumImage.setVisibility(View.VISIBLE);
        albumImage.setOnTouchListener(new OnSwipeTouchListener(getApplicationContext()) {
            public void onSwipeTop() {
                if (detailsBigCoverArt) {
                    detailsBigCoverArt = false;
                    applyBiggerCoverArt();
                } else {
                    toggleDetails(null);
                }
            }

            public void onSwipeRight() {
                if (coverArtNum > 0) {
                    coverArtNum--;
                    setDetails();
                }
            }

            public void onSwipeLeft() {
                if (rows == null) return;
                RowSong rowSong = rows.getCurrSong();
                if (rowSong != null) {
                    final int nextIdx = coverArtNum + 1;
                    rowSong.getAlbumBmpAsync(getApplicationContext(), nextIdx,
                            (rowSongId, imageNum, bitmap) -> {
                                if (bitmap != null) {
                                    coverArtNum = nextIdx;
                                    setCoverArt(rowSongId, imageNum, bitmap);
                                }
                            });
                }
            }

            public void onSwipeBottom() {
                if (!detailsBigCoverArt) {
                    detailsBigCoverArt = true;
                    applyBiggerCoverArt();
                }
            }

            public void performClick() {
                toggleBiggerCoverArt(null);
            }
        });

        details_right_layout = findViewById(R.id.details_right_layout);
        detailsBigCoverArt = false;

        ratingButtons.add(findViewById(R.id.rating_button_1));
        ratingButtons.add(findViewById(R.id.rating_button_2));
        ratingButtons.add(findViewById(R.id.rating_button_3));
        ratingButtons.add(findViewById(R.id.rating_button_4));
        ratingButtons.add(findViewById(R.id.rating_button_5));
        details_rating_layout = findViewById(R.id.details_rating);

        moreButtonsLayout = findViewById(R.id.more_buttons);
        moreButtonsLayout.setVisibility(View.GONE);
        setShuffleButton();
        setTextSizeButton();

        playbackSpeedText = findViewById(R.id.playBackSpeed);
        playbackSpeedText.setOnTouchListener(new OnSwipeTouchListener(getApplicationContext()) {
            public void onSwipeTop() {
                changePlaybackSpeed(0.1f);
            }

            public void onSwipeRight() {
                changePlaybackSpeed(0.2f);
            }

            public void onSwipeLeft() {
                changePlaybackSpeed(-0.2f);
            }

            public void onSwipeBottom() {
                changePlaybackSpeed(-0.1f);
            }

            public void performClick() {
                openPlaybackSpeedDialog();
            }
        });

        if (getIntent() != null && getIntent().getData() != null) {
            pendingExternalUri = getIntent().getData();
        }
    }

    private void applySystemBarAppearanceAndInsets() {
        boolean lightTheme = Theme.isLightTheme(this, appliedThemePref);
        int barColor = getColorFromAttr(R.attr.colorSurfaceBar);
        if (SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(barColor);
            getWindow().setNavigationBarColor(barColor);
        }
        WindowInsetsControllerCompat insetsController =
                ViewCompat.getWindowInsetsController(getWindow().getDecorView());
        if (insetsController != null) {
            insetsController.setAppearanceLightStatusBars(lightTheme);
            insetsController.setAppearanceLightNavigationBars(lightTheme);
        }

        View root = findViewById(R.id.main_layout);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, windowInsets) -> {
            Insets bars = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout()
                            | WindowInsetsCompat.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    private void applyRowThemeColors() {
        Row.levelOffset = 14;
        Row.backgroundColor = getColorFromAttr(R.attr.colorRowGroup);

        RowSong.backgroundSongColor = getColorFromAttr(R.attr.colorRowSong);
        RowSong.backgroundPlayingSongColor = getColorFromAttr(R.attr.colorRowPlayingBg);
        RowSong.normalSongTextColor = getColorFromAttr(R.attr.colorTextNotPlaying);
        RowSong.playingSongTextColor = getColorFromAttr(R.attr.colorTextPlaying);
        RowSong.normalSongDurationTextColor = getColorFromAttr(R.attr.colorTextSecondary);

        RowGroup.normalTextColor = getColorFromAttr(R.attr.colorTextNotPlaying);
        RowGroup.secondaryTextColor = getColorFromAttr(R.attr.colorTextSecondary);
        RowGroup.playingTextColor = getColorFromAttr(R.attr.colorTextPlaying);
        RowGroup.backgroundOverrideColor = getColorFromAttr(R.attr.colorRowGroup2nd);
    }

    private void setupTooltips() {
        TooltipCompat.setTooltipText(findViewById(R.id.app_button), getString(R.string.label_details));
        TooltipCompat.setTooltipText(findViewById(R.id.search_toggle_button), getString(R.string.search_button_desc));
        TooltipCompat.setTooltipText(findViewById(R.id.play_button), getString(R.string.label_play_pause));
        TooltipCompat.setTooltipText(findViewById(R.id.prev_button), getString(R.string.label_prev));
        TooltipCompat.setTooltipText(findViewById(R.id.next_button), getString(R.string.label_next));
        TooltipCompat.setTooltipText(findViewById(R.id.goto_button), getString(R.string.label_locate));
        TooltipCompat.setTooltipText(findViewById(R.id.more_button), getString(R.string.label_more));
        TooltipCompat.setTooltipText(findViewById(R.id.track_looper_button), getString(R.string.label_ab_loop));
    }

    private void setupSearchInput() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applySearchFilter(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                hideSoftKeyboard();
                return true;
            }
            return false;
        });
    }

    private void applySearchFilter(String query) {
        if (rows == null || songAdt == null) return;
        rows.setSearchQuery(query);
        songAdt.notifyDataSetChanged();
        boolean hasText = query != null && !query.trim().isEmpty();
        searchClearButton.setVisibility(hasText ? View.VISIBLE : View.GONE);
        if (hasText) {
            int count = rows.getSearchResultCount();
            searchCountText.setText(getString(R.string.search_result_count, count));
            searchCountText.setVisibility(View.VISIBLE);
        } else {
            searchCountText.setVisibility(View.GONE);
        }
        updateEmptyAndWarningState();
    }

    public void toggleSearchBar(View view) {
        if (searchBarLayout.getVisibility() == View.VISIBLE) {
            closeSearchBar(view);
        } else {
            searchBarLayout.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
            showSoftKeyboard(searchInput);
        }
    }

    public void clearSearchInput(View view) {
        searchInput.setText("");
        searchInput.requestFocus();
    }

    public void closeSearchBar(View view) {
        hideSoftKeyboard();
        searchInput.setText("");
        if (rows != null) {
            rows.clearSearch();
        }
        searchBarLayout.setVisibility(View.GONE);
        searchCountText.setVisibility(View.GONE);
        searchClearButton.setVisibility(View.GONE);
        if (songAdt != null) {
            songAdt.notifyDataSetChanged();
        }
        updateEmptyAndWarningState();
    }

    private void showSoftKeyboard(View target) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && target != null) {
            imm.showSoftInput(target, InputMethodManager.SHOW_IMPLICIT);
        }
    }

    private void hideSoftKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && searchInput != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
    }

    @Override
    public void onBackPressed() {
        if (searchBarLayout != null && searchBarLayout.getVisibility() == View.VISIBLE) {
            closeSearchBar(null);
            return;
        }
        super.onBackPressed();
    }

    private void startAndBindMusicService() {
        if (playIntent == null) {
            playIntent = new Intent(this, MusicService.class);
        }
        try {
            startService(playIntent);
        } catch (IllegalStateException e) {
            Log.w("Main", "startService deferred: " + e.getMessage());
        }
        if (!serviceBound) {
            bindService(playIntent, musicConnection, Context.BIND_AUTO_CREATE);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getData() != null) {
            Uri uri = intent.getData();
            if (serviceBound && musicSrv != null && rows != null) {
                if (rows.setCurrPosFromUri(getApplicationContext(), uri)) {
                    playAlreadySelectedSong();
                }
            } else {
                pendingExternalUri = uri;
            }
        }
    }

    private boolean hasAudioReadPermission() {
        if (SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                    || Environment.isExternalStorageManager();
        } else if (SDK_INT >= Build.VERSION_CODES.R) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED
                    || Environment.isExternalStorageManager();
        } else if (SDK_INT >= Build.VERSION_CODES.M) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void askAudioPermissionIfNeeded() {
        if (hasAudioReadPermission()) {
            hideWarning();
            return;
        }
        ArrayList<String> toRequest = new ArrayList<>();
        if (SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            toRequest.add(Manifest.permission.READ_MEDIA_AUDIO);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                toRequest.add(Manifest.permission.POST_NOTIFICATIONS);
            }
        } else if (SDK_INT >= Build.VERSION_CODES.R) {
            toRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        } else {
            toRequest.add(Manifest.permission.READ_EXTERNAL_STORAGE);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                toRequest.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        }

        if (!toRequest.isEmpty()) {
            ActivityCompat.requestPermissions(this,
                    toRequest.toArray(new String[0]),
                    AUDIO_PERMISSION_REQUEST_CODE);
        }
    }

    public void requestAudioPermissionFromBanner(View view) {
        if (hasAudioReadPermission()) {
            reloadLibraryAfterPermission();
            return;
        }
        String audioPerm = SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
        if (!ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm) && !hadAudioPermissionOnCreate) {
            // Try runtime request first; if permanently denied, also allow system app settings
            askAudioPermissionIfNeeded();
        } else {
            askAudioPermissionIfNeeded();
        }
    }

    private boolean ensureAllFilesAccessForWriteOrDelete() {
        if (SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()) {
            return true;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.permission_all_files_dialog_title)
                .setMessage(R.string.permission_all_files_dialog_message)
                .setPositiveButton(R.string.permission_all_files_open_settings, (dialog, which) -> openAllFilesAccessSettings())
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        return false;
    }

    private void openAllFilesAccessSettings() {
        if (SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivityForResult(intent, ALL_FILES_PERMISSION_REQUEST_CODE);
            } catch (Exception e) {
                try {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                    startActivityForResult(intent, ALL_FILES_PERMISSION_REQUEST_CODE);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void reloadLibraryAfterPermission() {
        hideWarning();
        hadAudioPermissionOnCreate = true;
        if (rows != null) {
            rows.reinit();
        }
        if (songAdt != null) {
            songAdt.notifyDataSetChanged();
        }
        updateEmptyAndWarningState();
        unfoldAndscrollToCurrSong();
    }

    private void updateEmptyAndWarningState() {
        boolean hasPerm = hasAudioReadPermission();
        if (!hasPerm) {
            showWarning();
            emptyStateLayout.setVisibility(View.GONE);
            return;
        }
        hideWarning();
        if (rows == null) {
            emptyStateLayout.setVisibility(View.GONE);
            return;
        }
        if (rows.isSearching()) {
            if (rows.size() == 0) {
                emptyStateTitle.setText(R.string.search_no_results);
                emptyStateSubtitle.setText("");
                emptyStateSubtitle.setVisibility(View.GONE);
                emptyStateActions.setVisibility(View.GONE);
                emptyStateLayout.setVisibility(View.VISIBLE);
            } else {
                emptyStateLayout.setVisibility(View.GONE);
            }
        } else {
            if (rows.size() == 0) {
                emptyStateTitle.setText(R.string.empty_library_title);
                emptyStateSubtitle.setText(R.string.empty_library_subtitle);
                emptyStateSubtitle.setVisibility(View.VISIBLE);
                emptyStateActions.setVisibility(View.VISIBLE);
                Button includeAllBtn = findViewById(R.id.empty_include_all_button);
                if (includeAllBtn != null) {
                    includeAllBtn.setVisibility(params.getIncludeAllAudio() ? View.GONE : View.VISIBLE);
                }
                emptyStateLayout.setVisibility(View.VISIBLE);
            } else {
                emptyStateLayout.setVisibility(View.GONE);
            }
        }
    }

    public void rescanFromEmptyState(View view) {
        Path.rescanWholeAsync(this, () -> {
            if (!isFinishing() && rows != null) {
                rows.reinit();
                if (songAdt != null) songAdt.notifyDataSetChanged();
                updateEmptyAndWarningState();
                unfoldAndscrollToCurrSong();
            }
        });
    }

    public void enableAllAudioFromEmptyState(View view) {
        params.setIncludeAllAudio(true);
        if (rows != null) {
            rows.reinit();
            if (songAdt != null) songAdt.notifyDataSetChanged();
            updateEmptyAndWarningState();
            unfoldAndscrollToCurrSong();
        }
    }

    private void hideSystemBars() {
        WindowInsetsControllerCompat windowInsetsController =
                ViewCompat.getWindowInsetsController(getWindow().getDecorView());
        if (windowInsetsController == null) {
            return;
        }
        if (params.getHideNavigationBar()) {
            windowInsetsController.setSystemBarsBehavior(
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            windowInsetsController.hide(WindowInsetsCompat.Type.navigationBars());
        } else {
            windowInsetsController.show(WindowInsetsCompat.Type.navigationBars());
        }
    }

    public int getColorFromAttr(int attr) {
        TypedValue typedValue = new TypedValue();
        if (getTheme().resolveAttribute(attr, typedValue, true)) {
            if (typedValue.resourceId != 0) {
                return ContextCompat.getColor(this, typedValue.resourceId);
            }
            return typedValue.data;
        }
        return 0;
    }

    private final ServiceConnection musicConnection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.d("Main", "onServiceConnected");

            MusicService.MusicBinder binder = (MusicService.MusicBinder) service;
            musicSrv = binder.getService();

            Database database = musicSrv.getDatabase();
            database.doesChangelogsMustBeShownAsync((mustBeShown) -> {
                if (mustBeShown) {
                    runOnUiThread(() -> {
                        if (!isFinishing() && !isActivityDestroyed()) {
                            showChangelogs();
                        }
                    });
                } else {
                    database.doesDonateMustBeShownAsync((donateMustBeShown) -> {
                        if (donateMustBeShown) {
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isActivityDestroyed()) {
                                    showDonate();
                                }
                            });
                        }
                    });
                }
            });

            rows = musicSrv.getRows();
            if (hasAudioReadPermission() && rows.size() == 0 && !rows.isSearching()) {
                rows.reinit();
            }
            songAdt = new RowsAdapter(Main.this, rows, Main.this);
            songView.setAdapter(songAdt);
            songView.setOnItemClickListener((AdapterView<?> parent, View view, int position, long id) -> {
                if (!serviceBound) return;
                clickOnRow(position);
            });
            songView.setOnItemLongClickListener((AdapterView<?> parent, View view, int position, long id) -> {
                if (!serviceBound) return false;
                longClickOnRowEditMode(position);
                return true;
            });
            serviceBound = true;

            musicSrv.stopNotification();
            musicSrv.setMainIsVisible(true);

            updateEmptyAndWarningState();

            uiHandler.postDelayed(firstScroll, 100);

            setRepeatButton();
            setSortButton();
            setMinRatingButton();
            setShuffleButton();

            Uri uri = pendingExternalUri != null ? pendingExternalUri
                    : (getIntent() != null ? getIntent().getData() : null);
            pendingExternalUri = null;
            if (uri != null && !uri.toString().isEmpty()) {
                Log.d("Main", "Receiving intent with uri: " + uri);
                if (rows.setCurrPosFromUri(getApplicationContext(), uri)) {
                    playAlreadySelectedSong();
                }
            }
            setPlaybackSpeedText();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            Log.d("Main", "onServiceDisconnected");
            serviceBound = false;
        }
    };

    private boolean isActivityDestroyed() {
        return SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1 && isDestroyed();
    }

    private void clickOnRow(int position) {
        if (rows == null) return;
        coverArtNum = 0;
        Row row = rows.get(position);
        if (row != null) {
            if (row instanceof RowGroup) {
                if (params.getChoosedTextSize())
                    vibrate();

                rows.invertFold(position);
                songAdt.notifyDataSetChanged();
            } else if (row instanceof RowSong) {
                vibrate();
                rows.selectSong((RowSong) row);
                musicSrv.playSong();
                updatePlayButton();
                disableTrackLooper(false);
                if (rows.isSearching()) {
                    hideSoftKeyboard();
                }
            }
            scrollToSong(position);
            updateRatings();
        }
    }

    private void longClickOnRow(int position) {
        if (rows == null) return;
        vibrate();
        coverArtNum = 0;
        rows.selectNearestSong(position);
        playAlreadySelectedSong();
        updateRatings();
    }

    private void longClickOnRowEditMode(int position) {
        if (rows == null) return;
        Row row = rows.get(position);
        if (row != null) {
            if (row instanceof RowGroup) {
                openEditGroupMenu(position, (RowGroup) row);
            } else if (row instanceof RowSong) {
                openEditSongMenu(position, (RowSong) row);
            }
        }
    }

    private void playAlreadySelectedSong() {
        if (!serviceBound || musicSrv == null) return;
        musicSrv.playSong();
        updatePlayButton();
        disableTrackLooper(false);
        unfoldAndscrollToCurrSong();
    }

    private void updateRatings() {
        if (serviceBound && rows != null && MusicService.getEnableRating()) {
            rows.loadRatingsAsync(newRatingLoaded -> {
                if (newRatingLoaded) {
                    runOnUiThread(() -> {
                        if (songAdt != null) songAdt.notifyDataSetChanged();
                    });
                }
            });
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == AUDIO_PERMISSION_REQUEST_CODE) {
            if (hasAudioReadPermission()) {
                Log.d("Main", "Audio read permission granted");
                reloadLibraryAfterPermission();
            } else {
                Log.w("Main", "Audio read permission denied");
                showWarning();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AUDIO_PERMISSION_REQUEST_CODE || requestCode == ALL_FILES_PERMISSION_REQUEST_CODE) {
            if (hasAudioReadPermission()) {
                reloadLibraryAfterPermission();
            } else {
                showWarning();
            }
        } else if (requestCode == SETTINGS_ACTION) {
            if (params.getTheme() != appliedThemePref || resultCode == SettingsPreferenceFragment.CHANGE_THEME) {
                recreate();
                return;
            }
            if (resultCode == SettingsPreferenceFragment.CHANGE_TEXT_SIZE) {
                applyTextSize();
            }
            hideSystemBars();
            if (songAdt != null) {
                songAdt.notifyDataSetChanged();
            }
            updateEmptyAndWarningState();
        }
    }

    private void showWarning() {
        warningText.setText(R.string.permission_needed);
        warningLayout.setVisibility(View.VISIBLE);
    }

    private void hideWarning() {
        warningLayout.setVisibility(View.GONE);
    }

    private void showDonate() {
        startActivity(new Intent(this, DonateActivity.class));
    }

    private void showChangelogs() {
        startActivity(new Intent(this, ChangelogsActivity.class));
    }

    private final SeekBar.OnSeekBarChangeListener seekBarChangeListener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
            if (seekbar.getVisibility() == View.VISIBLE) {
                setCurrDuration(seekBar.getProgress());
            }
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
            touchSeekbar = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
            final int states = PlayerState.Prepared |
                    PlayerState.Started |
                    PlayerState.Paused |
                    PlayerState.PlaybackCompleted;
            if (serviceBound && musicSrv != null && musicSrv.isInState(states)) {
                musicSrv.seekTo(seekBar.getProgress());
            }
            touchSeekbar = false;
        }
    };

    @Override
    protected void onStart() {
        super.onStart();
        Log.d("Main", "onStart");

        if (params.getTheme() != appliedThemePref) {
            recreate();
            return;
        }

        restore();
        applyLock();

        if (!serviceBound) {
            startAndBindMusicService();
        }

        if (timer != null) {
            timer.cancel();
        }
        timer = new Timer();
        timer.schedule(new TimerTask() {
            @Override
            public void run() {
                runOnUiThread(updateInfo);
            }
        }, 10, 500);

        if (serviceBound && musicSrv != null) {
            musicSrv.stopNotification();
            musicSrv.setMainIsVisible(true);
            if (songAdt != null && songView.getAdapter() == null) {
                songView.setAdapter(songAdt);
            }
            updatePlayButton();
            updateEmptyAndWarningState();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Log.d("Main", "onResume");
        hideSystemBars();
        if (!hadAudioPermissionOnCreate && hasAudioReadPermission()) {
            reloadLibraryAfterPermission();
        } else {
            updateEmptyAndWarningState();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemBars();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        Log.d("Main", "onStop");
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
        stopCloseMoreButtonsTimer();
        save();

        if (serviceBound && musicSrv != null) {
            // Persist current playback position reliably even when user leaves while playing (#137)
            musicSrv.saveCurrentPlaybackPosition();
            if (!finishing && musicSrv.playingLaunched()) {
                musicSrv.startNotification();
            }
            musicSrv.setMainIsVisible(false);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Log.d("Main", "onDestroy");
        uiHandler.removeCallbacksAndMessages(null);

        if (serviceBound && musicSrv != null) {
            if (!musicSrv.playingLaunched()) {
                musicSrv.stopService(playIntent);
            }
            try {
                unbindService(musicConnection);
            } catch (IllegalArgumentException ignored) {
            }
            serviceBound = false;
            musicSrv = null;
        }
    }

    final Runnable updateInfo = new Runnable() {
        public void run() {
            if (!serviceBound || musicSrv == null || rows == null)
                return;

            if (rows.getAndSetFileToOpenFound()) {
                if (songAdt != null) songAdt.notifyDataSetChanged();
                playAlreadySelectedSong();
            }

            if (musicSrv.getChanged()) {
                vibrate();
                updatePlayButton();
                updateEmptyAndWarningState();
                if (followSong && !rows.isSearching())
                    unfoldAndscrollToCurrSong();
            } else {
                if (musicSrv.playingStopped()) {
                    stopPlayButton();
                } else if (!touchSeekbar && musicSrv.getSeekFinished()) {
                    long currPosMs = musicSrv.getCurrentPositionMs();
                    seekbar.setProgress((int) currPosMs);
                    setCurrDuration(currPosMs);
                }
            }
        }
    };

    final Runnable firstScroll = () -> {
        if (isFinishing() || isActivityDestroyed() || !serviceBound) return;
        updatePlayButton();
        unfoldAndscrollToCurrSong();
    };

    private void updatePlayButton() {
        if (!serviceBound || musicSrv == null || musicSrv.playingStopped()) {
            stopPlayButton();
        } else {
            openSeekButtons(seekButtonsOpened);
            if (!musicSrv.playingPaused()) {
                playButton.setImageResource(R.drawable.ic_action_pause);
                playButton.setTag(R.drawable.ic_action_pause);
                if (appAnimation != null) appAnimation.start();
            } else {
                playButton.setImageResource(R.drawable.ic_action_play);
                playButton.setTag(R.drawable.ic_action_play);
                if (appAnimation != null) appAnimation.stop();
            }

            RowSong rowSong = rows != null ? rows.getCurrSong() : null;
            if (rowSong != null) {
                duration.setText(RowSong.msToMinutes(rowSong.getDurationMs()));
                duration.setVisibility(View.VISIBLE);
                seekbar.setMax((int) rowSong.getDurationMs());
                if (!touchSeekbar && musicSrv.getSeekFinished())
                    seekbar.setProgress((int) musicSrv.getCurrentPositionMs());
                seekbar.setVisibility(View.VISIBLE);
                setCurrDuration(musicSrv.getCurrentPositionMs());
            }
        }
        autoOpenCloseDetails();
        if (songAdt != null) songAdt.notifyDataSetChanged();
    }

    private void setCurrDuration(long currDurationMs) {
        if (params.getShowRemainingTime() && rows != null) {
            RowSong rowSong = rows.getCurrSong();
            if (rowSong != null) {
                currDuration.setText("-" + RowSong.msToMinutes(Math.max(0, rowSong.getDurationMs() - currDurationMs)));
                return;
            }
        }
        currDuration.setText(RowSong.msToMinutes(currDurationMs));
    }

    private void stopPlayButton() {
        duration.setVisibility(View.INVISIBLE);
        seekbar.setVisibility(View.INVISIBLE);
        currDuration.setText(R.string.app_name);
        playButton.setImageResource(R.drawable.ic_action_play);
        playButton.setTag(R.drawable.ic_action_play);
        if (!seekButtonsOpened)
            posButton.setImageDrawable(null);
        if (appAnimation != null) appAnimation.stop();
    }

    private void openSeekButtons(boolean open) {
        seekButtonsOpened = open;
        if (open) {
            posButton.setImageResource(R.drawable.ic_action_close_pos);
            seekButtonsLayout.setVisibility(View.VISIBLE);
        } else {
            posButton.setImageResource(R.drawable.ic_action_open_pos);
            seekButtonsLayout.setVisibility(View.GONE);
        }
    }

    public void toggleSeekButtons(View view) {
        openSeekButtons(!seekButtonsOpened);
    }

    private void openDetails(boolean open) {
        detailsOpened = open;
        detailsLayout.setVisibility(open ? View.VISIBLE : View.GONE);
    }

    public void toggleDetails(View view) {
        openDetails(!detailsOpened);
        detailsToggledFollowAuto = hasCoverArt == detailsOpened;
    }

    private void setCoverArt(long rowSongId, int imageNum, Bitmap bitmap) {
        runOnUiThread(() -> {
            if (isFinishing() || isActivityDestroyed()) return;
            RowSong curr = rows != null ? rows.getCurrSong() : null;
            // Reject stale async cover loads from a previous song (GitLab #144)
            if (curr != null && curr.getID() != rowSongId) {
                return;
            }
            if (bitmap != null) {
                albumImage.setImageBitmap(bitmap);
            } else {
                albumImage.setImageResource(R.drawable.ic_default_coverart);
            }
        });
    }

    public void setDetails() {
        if (rows == null) return;
        RowSong rowSong = rows.getCurrSong();
        if (rowSong != null) {
            String title = rowSong.getTitle();
            int trackNum = rowSong.getTrack();
            if (trackNum > 0)
                title = trackNum + ". " + title;
            songTitle.setText(title);

            songArtist.setText(rowSong.getArtist());

            String album = rowSong.getAlbum();
            if (rowSong.getYear() > 1000)
                album = rowSong.getYear() + " - " + album;
            songAlbum.setText(album);

            songMime.setText(rowSong.getMime() != null ? rowSong.getMime() : "");

            rowSong.getAlbumBmpAsync(getApplicationContext(), coverArtNum,
                    (rowSongId, imageNum, bitmap) -> setCoverArt(rowSongId, imageNum, bitmap));

            setRatingDetails();
        }
    }

    private void setRatingDetails() {
        if (!serviceBound || rows == null)
            return;
        if (MusicService.getEnableRating()) {
            RowSong rowSong = rows.getCurrSong();
            if (rowSong != null) {
                rowSong.loadRatingAsync((rating, ratingChanged) ->
                        runOnUiThread(() -> setRatingButtonsDrawable(rating, rating > 0)));
            }
        } else {
            details_rating_layout.setVisibility(View.GONE);
        }
    }

    private void setRatingButtonsDrawable(int rating, boolean highlight) {
        if (rating < 0) rating = 0;
        details_rating_layout.setVisibility(View.VISIBLE);
        int star0 = highlight ? R.drawable.ic_star_0_highlight : R.drawable.ic_star_0;
        int star5 = highlight ? R.drawable.ic_star_5_highlight : R.drawable.ic_star_5;
        for (int i = 0; i < ratingButtons.size(); i++) {
            ratingButtons.get(i).setImageResource(i < rating ? star5 : star0);
        }
    }

    public void autoOpenCloseDetails() {
        if (!serviceBound || rows == null)
            return;
        RowSong rowSong = rows.getCurrSong();
        if (rowSong != null) {
            final long expectedSongId = rowSong.getID();
            rowSong.getAlbumBmpAsync(getApplicationContext(), coverArtNum,
                    (rowSongId, imageNum, bitmap) -> {
                        RowSong latest = rows != null ? rows.getCurrSong() : null;
                        if (latest == null || latest.getID() != expectedSongId) return;
                        hasCoverArt = bitmap != null;
                        if (detailsToggledFollowAuto)
                            runOnUiThread(() -> openDetails(hasCoverArt));

                        if (detailsToggledFollowAuto && !hasCoverArt) {
                            uiHandler.postDelayed(this::setDetails, 350);
                        } else {
                            runOnUiThread(this::setDetails);
                        }
                    });
        }
    }

    public void toggleBiggerCoverArt(View view) {
        detailsBigCoverArt = !detailsBigCoverArt;
        applyBiggerCoverArt();
    }

    public void applyBiggerCoverArt() {
        ViewGroup.LayoutParams lp = detailsLayout.getLayoutParams();
        if (detailsBigCoverArt) {
            lp.height = Row.convertDpToPixels(320, getResources());
            detailsLayout.setLayoutParams(lp);
            details_right_layout.setVisibility(View.GONE);
            albumImage.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            lp.height = Row.convertDpToPixels(172, getResources());
            detailsLayout.setLayoutParams(lp);
            details_right_layout.setVisibility(View.VISIBLE);
            LinearLayout.LayoutParams imgLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
            imgLp.rightMargin = Row.convertDpToPixels(10, getResources());
            albumImage.setLayoutParams(imgLp);
        }
    }

    public void deleteSongFile(@NonNull RowSong song) {
        if (rows == null || song == rows.getCurrSong())
            return;
        if (!ensureAllFilesAccessForWriteOrDelete()) {
            return;
        }
        String songPath = song.getPath();
        new AlertDialog.Builder(this)
                .setTitle(R.string.action_delete_song)
                .setMessage(getString(R.string.action_ask_delete_song, songPath))
                .setIcon(android.R.drawable.ic_dialog_alert)
                .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                    if (rows.deleteSongFile(song)) {
                        if (songAdt != null) songAdt.notifyDataSetChanged();
                        updateEmptyAndWarningState();
                        Toast.makeText(Main.this,
                                getString(R.string.action_delete_song_ok, songPath),
                                Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(Main.this,
                                getString(R.string.action_delete_song_nok, songPath),
                                Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(android.R.string.no, null).show();
    }

    public void ratingClick(View view) {
        if (!ensureAllFilesAccessForWriteOrDelete()) {
            return;
        }
        for (int i = 0; i < ratingButtons.size(); i++) {
            if (view == ratingButtons.get(i)) {
                rateCurrSong(i + 1);
                break;
            }
        }
    }

    private void rateCurrSong(int rating) {
        if (!serviceBound || rows == null)
            return;
        rows.rateCurrSong(rating);
        setRatingDetails();
        if (songAdt != null) songAdt.notifyDataSetChanged();
    }

    private void openEditGroupMenu(int position, @NonNull RowGroup row) {
        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(R.drawable.ic_action_edit);
        altBld.setTitle(getString(R.string.ic_action_edit_folder, cutLongStringAndDots(row.getName(), 40)));
        final CharSequence[] items = {
                getString(R.string.action_play),
                getString(R.string.action_rate_group),
                getString(R.string.action_rate_group_overwrite),
                getString(R.string.action_rescan),
        };

        altBld.setItems(items, (DialogInterface dialog, int item) -> {
            if (musicSrv != null) {
                switch (item) {
                    case 0:
                        longClickOnRow(position);
                        break;
                    case 1:
                        if (ensureAllFilesAccessForWriteOrDelete()) {
                            openRateRowMenu(row.getName(), position, false);
                        }
                        break;
                    case 2:
                        if (ensureAllFilesAccessForWriteOrDelete()) {
                            openRateRowMenu(row.getName(), position, true);
                        }
                        break;
                    case 3:
                        rescan(row);
                        break;
                }
            }
        });
        altBld.create().show();
    }

    private String cutLongStringAndDots(String str, int maxLength) {
        if (str == null) return "";
        final String dots = "…";
        if (str.length() > maxLength) {
            return str.substring(0, Math.max(0, maxLength - dots.length())) + dots;
        }
        return str;
    }

    private void openRateRowMenu(String rowName, int pos, boolean overwriteRating) {
        if (musicSrv == null || rows == null)
            return;
        Row row = rows.get(pos);
        final boolean isRowGroup = row instanceof RowGroup;

        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(R.drawable.ic_star_5_highlight);
        altBld.setTitle(getString(isRowGroup ? R.string.action_set_rating_folder : R.string.action_set_rating_song,
                cutLongStringAndDots(rowName, 40)));
        CharSequence[] items = { "1 ★", "2 ★", "3 ★", "4 ★", "5 ★" };
        if (row instanceof RowSong) {
            int rate = ((RowSong) row).getRating();
            int idx = rate - 1;
            if (idx >= 0 && idx < items.length)
                items[idx] = items[idx] + "  (" + getString(R.string.current_rating_idx) + ")";
        }
        altBld.setItems(items, (DialogInterface dialog, int itemPos) ->
                rows.rateSongs(pos, itemPos + 1, overwriteRating, (nbChanged, errorMsg) ->
                        runOnUiThread(() -> {
                            if (errorMsg == null || errorMsg.isEmpty()) {
                                if (nbChanged > 0) {
                                    setRatingDetails();
                                    if (songAdt != null) songAdt.notifyDataSetChanged();
                                }
                                if (isRowGroup) {
                                    Toast.makeText(Main.this,
                                            getString(R.string.songs_have_been_rated, nbChanged),
                                            Toast.LENGTH_SHORT).show();
                                }
                            } else {
                                Toast.makeText(Main.this, errorMsg, Toast.LENGTH_LONG).show();
                            }
                        })));
        altBld.create().show();
    }

    private void openEditSongMenu(int position, @NonNull RowSong row) {
        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(R.drawable.ic_action_edit);
        altBld.setTitle(getString(R.string.ic_action_edit_song,
                cutLongStringAndDots(row.getTitle(), 40)));

        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Integer> actions = new ArrayList<>();
        final int ACT_PLAY = 0, ACT_LOCATE = 1, ACT_RATE = 2, ACT_DETAILS = 3, ACT_DELETE = 4;

        labels.add(getString(R.string.action_play));
        actions.add(ACT_PLAY);
        if (rows != null && rows.isSearching()) {
            labels.add(getString(R.string.action_locate_in_tree));
            actions.add(ACT_LOCATE);
        }
        labels.add(getString(R.string.action_rate_song));
        actions.add(ACT_RATE);
        labels.add(getString(R.string.show_song_details));
        actions.add(ACT_DETAILS);
        if (rows != null && row != rows.getCurrSong()) {
            labels.add(getString(R.string.action_delete_song));
            actions.add(ACT_DELETE);
        }

        altBld.setItems(labels.toArray(new CharSequence[0]), (DialogInterface dialog, int idx) -> {
            if (musicSrv == null || idx < 0 || idx >= actions.size()) return;
            switch (actions.get(idx)) {
                case ACT_PLAY:
                    clickOnRow(position);
                    break;
                case ACT_LOCATE:
                    locateSongInTree(row);
                    break;
                case ACT_RATE:
                    if (ensureAllFilesAccessForWriteOrDelete()) {
                        openRateRowMenu(row.getTitle(), position, true);
                    }
                    break;
                case ACT_DETAILS:
                    showPopupSongInfo(row);
                    break;
                case ACT_DELETE:
                    deleteSongFile(row);
                    break;
            }
        });
        altBld.create().show();
    }

    private void locateSongInTree(@NonNull RowSong row) {
        closeSearchBar(null);
        if (rows != null) {
            rows.selectSong(row);
            unfoldAndscrollToCurrSong();
        }
    }

    private void showPopupSongInfo(RowSong rowSong) {
        String ratingText = rowSong.getRating() > 0
                ? String.valueOf(rowSong.getRating()) + " ★"
                : getString(R.string.popup_song_rating_unset);
        String yearText = rowSong.getYear() > 1000
                ? String.valueOf(rowSong.getYear())
                : getString(R.string.popup_song_year_unknown);
        String trackText = rowSong.getTrack() > 0
                ? String.valueOf(rowSong.getTrack())
                : getString(R.string.popup_song_track_unknown);

        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.popup_song_title, rowSong.getTitle())).append('\n');
        sb.append(getString(R.string.popup_song_artist, rowSong.getArtist())).append('\n');
        sb.append(getString(R.string.popup_song_album, rowSong.getAlbum())).append('\n');
        sb.append(getString(R.string.popup_song_duration, RowSong.msToMinutes(rowSong.getDurationMs()))).append('\n');
        sb.append(getString(R.string.popup_song_track, trackText)).append('\n');
        sb.append(getString(R.string.popup_song_year, yearText)).append('\n');
        sb.append(getString(R.string.popup_song_rating, ratingText)).append('\n');
        sb.append(getString(R.string.popup_song_mime, rowSong.getMime() != null ? rowSong.getMime() : "")).append('\n');
        sb.append(getString(R.string.popup_song_filename, rowSong.getFilename())).append('\n');
        sb.append(getString(R.string.popup_song_path, rowSong.getPath()));

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.popup_song_info_title)
                .setMessage(sb.toString())
                .setPositiveButton(R.string.close, null);
        if (rows != null && rows.isSearching()) {
            builder.setNeutralButton(R.string.action_locate_in_tree, (d, w) -> locateSongInTree(rowSong));
        }
        builder.show();
    }

    private void rescan(@NonNull RowGroup rowGroup) {
        Toast.makeText(this, getString(R.string.start_rescan) + rowGroup.getPath(), Toast.LENGTH_SHORT).show();
        Path.scanMediaFolder(getApplicationContext(), rowGroup.getPath(), (String path, Uri uri) ->
                runOnUiThread(() -> {
                    Toast.makeText(Main.this, getString(R.string.rescanned) + path, Toast.LENGTH_LONG).show();
                    if (rows != null) {
                        rows.reinit();
                        if (songAdt != null) songAdt.notifyDataSetChanged();
                        updateEmptyAndWarningState();
                    }
                    unfoldAndscrollToCurrSong();
                }));
    }

    private void openSortMenu() {
        if (rows == null) return;
        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(getSortResId());
        altBld.setTitle(getString(R.string.action_sort));
        final CharSequence[] items = {
                getString(R.string.action_sort_tree),
                getString(R.string.action_sort_folder),
                getString(R.string.action_sort_artist)
        };

        int checkedItem;
        if (rows.getFilter() == Filter.TREE)
            checkedItem = 0;
        else if (rows.getFilter() == Filter.FOLDER)
            checkedItem = 1;
        else
            checkedItem = 2;

        altBld.setSingleChoiceItems(items, checkedItem, (DialogInterface dialog, int item) -> {
            if (musicSrv != null && rows != null) {
                Filter oldFilter = rows.getFilter();
                switch (item) {
                    case 0: rows.setFilter(Filter.TREE); break;
                    case 1: rows.setFilter(Filter.FOLDER); break;
                    case 2: rows.setFilter(Filter.ARTIST); break;
                }
                if (oldFilter != rows.getFilter()) {
                    if (songAdt != null) songAdt.notifyDataSetChanged();
                    unfoldAndscrollToCurrSong();
                    setSortButton();
                }
                dialog.dismiss();
            }
        });
        altBld.create().show();
    }

    private void openRepeatMenu() {
        if (rows == null) return;
        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(getRepeatResId());
        altBld.setTitle(getString(R.string.action_repeat_title));
        final CharSequence[] items = {
                getString(R.string.action_repeat_all),
                getString(R.string.action_repeat_group),
                getString(R.string.action_repeat_one),
                getString(R.string.action_repeat_not),
                getString(R.string.action_stop_at_end_of_track),
        };

        int checkedItem;
        if (rows.getRepeatMode() == RepeatMode.REPEAT_ALL) checkedItem = 0;
        else if (rows.getRepeatMode() == RepeatMode.REPEAT_GROUP) checkedItem = 1;
        else if (rows.getRepeatMode() == RepeatMode.REPEAT_ONE) checkedItem = 2;
        else if (rows.getRepeatMode() == RepeatMode.REPEAT_NOT) checkedItem = 3;
        else checkedItem = 4;

        altBld.setSingleChoiceItems(items, checkedItem, (DialogInterface dialog, int item) -> {
            if (musicSrv != null && rows != null) {
                switch (item) {
                    case 0: rows.setRepeatMode(RepeatMode.REPEAT_ALL); break;
                    case 1: rows.setRepeatMode(RepeatMode.REPEAT_GROUP); break;
                    case 2: rows.setRepeatMode(RepeatMode.REPEAT_ONE); break;
                    case 3: rows.setRepeatMode(RepeatMode.REPEAT_NOT); break;
                    case 4: rows.setRepeatMode(RepeatMode.STOP_AT_END_OF_TRACK); break;
                }
                dialog.dismiss();
                setRepeatButton();
            }
        });
        altBld.create().show();
    }

    private void openRatingMenu() {
        if (musicSrv == null) return;
        AlertDialog.Builder altBld = new AlertDialog.Builder(this);
        altBld.setIcon(getMinRatingResId());
        altBld.setTitle(getString(R.string.action_min_rating));
        final CharSequence[] items = { "1 ★+", "2 ★+", "3 ★+", "4 ★+", "5 ★" };

        altBld.setSingleChoiceItems(items, Math.max(0, Math.min(4, musicSrv.getMinRating() - 1)),
                (DialogInterface dialog, int item) -> {
                    if (musicSrv != null) {
                        musicSrv.setMinRating(item + 1);
                        setMinRatingButton();
                        dialog.dismiss();
                    }
                });
        altBld.create().show();
    }

    private void openPlaybackSpeedDialog() {
        if (SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, R.string.playback_speed_unsupported, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!serviceBound || musicSrv == null) return;
        final float[] presets = { 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f };
        final CharSequence[] labels = { "0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "1.75x", "2.0x", "2.5x" };
        float curr = musicSrv.getPlaybackSpeed();
        int checked = 2;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < presets.length; i++) {
            float diff = Math.abs(presets[i] - curr);
            if (diff < bestDiff) {
                bestDiff = diff;
                checked = i;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.playback_speed_dialog_title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    musicSrv.setPlaybackSpeed(presets[which]);
                    setPlaybackSpeedText();
                    Toast.makeText(Main.this,
                            getString(R.string.playback_speed_toast, labels[which]),
                            Toast.LENGTH_SHORT).show();
                    dialog.dismiss();
                })
                .show();
    }

    private int getRepeatResId() {
        if (rows == null) return R.drawable.ic_menu_repeat_all;
        switch (rows.getRepeatMode()) {
            case REPEAT_ONE: return R.drawable.ic_menu_repeat_one;
            case REPEAT_GROUP: return R.drawable.ic_menu_repeat_group;
            case REPEAT_ALL: return R.drawable.ic_menu_repeat_all;
            case REPEAT_NOT: return R.drawable.ic_menu_repeat_not;
            default: return R.drawable.ic_menu_stop_at_end_of_track;
        }
    }

    private int getTextSizeResId() {
        return params.getChoosedTextSize() ? R.drawable.ic_menu_text_big : R.drawable.ic_menu_text_regular;
    }

    private int getSortResId() {
        if (rows == null) return R.drawable.ic_menu_tree;
        switch (rows.getFilter()) {
            case ARTIST: return R.drawable.ic_menu_artist;
            case FOLDER: return R.drawable.ic_menu_folder;
            default: return R.drawable.ic_menu_tree;
        }
    }

    private int getMinRatingResId() {
        if (musicSrv == null) return R.drawable.ic_star_1_highlight;
        switch (musicSrv.getMinRating()) {
            case 5: return R.drawable.ic_star_5_highlight;
            case 4: return R.drawable.ic_star_4_highlight;
            case 3: return R.drawable.ic_star_3_highlight;
            case 2: return R.drawable.ic_star_2_highlight;
            default: return R.drawable.ic_star_1_highlight;
        }
    }

    private int getShuffleResId() {
        return params.getShuffle() ? R.drawable.ic_menu_shuffle : R.drawable.ic_menu_no_shuffle;
    }

    private void setRepeatButton() {
        ImageView img = findViewById(R.id.repeat_button);
        if (img != null) img.setImageResource(getRepeatResId());
    }

    private void setTextSizeButton() {
        ImageView img = findViewById(R.id.text_size_button);
        if (img != null) img.setImageResource(getTextSizeResId());
    }

    private void setSortButton() {
        ImageView img = findViewById(R.id.sort_button);
        if (img != null) img.setImageResource(getSortResId());
    }

    private void setShuffleButton() {
        ImageView shuffleButton = findViewById(R.id.shuffle_button);
        if (shuffleButton != null) shuffleButton.setImageResource(getShuffleResId());
    }

    private void setMinRatingButton() {
        ImageView img = findViewById(R.id.rating_button);
        if (img != null) img.setImageResource(getMinRatingResId());
    }

    public void applyLock() {
        if (noLock) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
        }
    }

    public void fold() {
        if (musicSrv != null && rows != null) {
            if (rows.isSearching()) {
                closeSearchBar(null);
            }
            rows.fold();
            if (songAdt != null) songAdt.notifyDataSetChanged();
            unfoldAndscrollToCurrSong();
        }
    }

    public void unfold() {
        if (musicSrv != null && rows != null) {
            rows.unfold();
            if (songAdt != null) songAdt.notifyDataSetChanged();
            scrollToCurrSong();
        }
    }

    public void playOrPause(View view) {
        if (!serviceBound || musicSrv == null)
            return;

        if (musicSrv.isInState(PlayerState.Started)) {
            musicSrv.pause();
        } else if (musicSrv.isInState(PlayerState.Paused)) {
            musicSrv.start();
        } else {
            musicSrv.playSong();
        }
        updatePlayButton();
    }

    public void playNext(View view) {
        if (!serviceBound || musicSrv == null)
            return;

        coverArtNum = 0;
        musicSrv.playNext();
        updatePlayButton();
        disableTrackLooper(false);
        if (followSong && rows != null && !rows.isSearching())
            unfoldAndscrollToCurrSong();
    }

    public void playPrev(View view) {
        if (!serviceBound || musicSrv == null)
            return;

        coverArtNum = 0;
        musicSrv.playPrev();
        updatePlayButton();
        disableTrackLooper(false);
        if (followSong && rows != null && !rows.isSearching())
            unfoldAndscrollToCurrSong();
    }

    public void seek(View view) {
        if (!serviceBound || musicSrv == null)
            return;
        long newPosMs = musicSrv.getCurrentPositionMs();
        int viewId = view.getId();
        if (viewId == R.id.m5_button) {
            newPosMs -= 5000;
        } else if (viewId == R.id.p5_button) {
            newPosMs += 5000;
        } else if (viewId == R.id.m20_button || viewId == R.id.m20_text) {
            newPosMs -= 20000;
        } else if (viewId == R.id.p20_button || viewId == R.id.p20_text) {
            newPosMs += 20000;
        }

        newPosMs = Math.max(0, newPosMs);
        int dur = musicSrv.getDurationMs();
        if (dur > 0 && newPosMs >= dur)
            playNext(null);
        else
            musicSrv.seekTo(newPosMs);
    }

    private final long trackLooperDisabledVal = -1;
    private long trackLooperAPosMs = trackLooperDisabledVal;
    private long trackLooperBPosMs = trackLooperDisabledVal;

    public void trackLooperClick(View view) {
        if (!serviceBound || musicSrv == null)
            return;
        ImageButton trackLooperBtn = findViewById(R.id.track_looper_button);
        if (trackLooperAPosMs == trackLooperDisabledVal) {
            trackLooperAPosMs = musicSrv.getCurrentPositionMs();
            trackLooperBtn.setImageResource(R.drawable.ic_track_looper_a);
            Toast.makeText(this,
                    getString(R.string.track_looper_set_a, RowSong.msToMinutes(trackLooperAPosMs)),
                    Toast.LENGTH_SHORT).show();
        } else if (trackLooperBPosMs == trackLooperDisabledVal) {
            long candidateB = musicSrv.getCurrentPositionMs();
            if (musicSrv.enableTrackLooper(trackLooperAPosMs, candidateB)) {
                trackLooperBPosMs = candidateB;
                trackLooperBtn.setImageResource(R.drawable.ic_track_looper_ab);
                Toast.makeText(this,
                        getString(R.string.track_looper_set_ab,
                                RowSong.msToMinutes(trackLooperAPosMs),
                                RowSong.msToMinutes(trackLooperBPosMs)),
                        Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, R.string.track_looper_invalid_range, Toast.LENGTH_SHORT).show();
            }
        } else {
            disableTrackLooper(true);
        }
    }

    public void disableTrackLooper() {
        disableTrackLooper(false);
    }

    public void disableTrackLooper(boolean showToast) {
        boolean wasActive = trackLooperAPosMs != trackLooperDisabledVal;
        trackLooperAPosMs = trackLooperDisabledVal;
        trackLooperBPosMs = trackLooperDisabledVal;
        if (serviceBound && musicSrv != null)
            musicSrv.disableTrackLooper();
        ImageButton trackLooperBtn = findViewById(R.id.track_looper_button);
        if (trackLooperBtn != null)
            trackLooperBtn.setImageResource(R.drawable.ic_track_looper);
        if (showToast && wasActive) {
            Toast.makeText(this, R.string.track_looper_off, Toast.LENGTH_SHORT).show();
        }
    }

    private void changePlaybackSpeed(float step) {
        if (SDK_INT < Build.VERSION_CODES.M) {
            Toast.makeText(this, R.string.playback_speed_unsupported, Toast.LENGTH_SHORT).show();
            return;
        }
        if (serviceBound && musicSrv != null) {
            musicSrv.changePlaybackSpeed(step);
            setPlaybackSpeedText();
        }
    }

    private void setPlaybackSpeedText() {
        if (serviceBound && musicSrv != null && playbackSpeedText != null) {
            DecimalFormat decimalFormat = new DecimalFormat("0.##x", DecimalFormatSymbols.getInstance(Locale.US));
            float speed = musicSrv.getPlaybackSpeed();
            String formatted = Math.abs(speed - Math.round(speed)) < 0.01f
                    ? String.format(Locale.US, "%.1fx", speed)
                    : decimalFormat.format(speed);
            playbackSpeedText.setText(formatted);
        }
    }

    private final View.OnTouchListener touchListener = (v, event) -> {
        if (event.getAction() == MotionEvent.ACTION_DOWN) {
            vibrate();
        }
        return false;
    };

    private final View.OnLongClickListener gotoSongLongListener = v -> {
        fold();
        return true;
    };

    private final View.OnLongClickListener nextGroupLongListener = v -> {
        if (!serviceBound || musicSrv == null) return false;
        coverArtNum = 0;
        musicSrv.playNextGroup();
        updatePlayButton();
        disableTrackLooper(false);
        if (followSong && rows != null && !rows.isSearching())
            unfoldAndscrollToCurrSong();
        return true;
    };

    private final View.OnLongClickListener prevGroupLongListener = v -> {
        if (!serviceBound || musicSrv == null) return false;
        coverArtNum = 0;
        musicSrv.playPrevGroup();
        updatePlayButton();
        disableTrackLooper(false);
        if (followSong && rows != null && !rows.isSearching())
            unfoldAndscrollToCurrSong();
        return true;
    };

    private final RepeatingImageButton.RepeatListener rewindListener = (view, durationMs, repeatcount) -> {
        if (repeatcount <= 0 || !serviceBound || musicSrv == null) return;
        long newPosMs = Math.max(0, musicSrv.getCurrentPositionMs() - getSeekOffsetMs(view, durationMs));
        musicSrv.seekTo(newPosMs);
    };

    private long getSeekOffsetMs(View view, long durationMs) {
        int viewId = view.getId();
        if (viewId == R.id.m5_button || viewId == R.id.p5_button) {
            return 5000;
        } else if (viewId == R.id.m20_button || viewId == R.id.m20_text
                || viewId == R.id.p20_button || viewId == R.id.p20_text) {
            if (durationMs < 5000) {
                return durationMs * 10;
            } else {
                return 50000 + (durationMs - 5000) * 40;
            }
        }
        return 0;
    }

    private final RepeatingImageButton.RepeatListener forwardListener = (view, durationMs, repeatcount) -> {
        if (repeatcount <= 0 || !serviceBound || musicSrv == null) return;
        long newPosMs = musicSrv.getCurrentPositionMs() + getSeekOffsetMs(view, durationMs);
        int dur = musicSrv.getDurationMs();
        if (dur > 0 && newPosMs >= dur)
            playNext(null);
        else
            musicSrv.seekTo(newPosMs);
    };

    public void gotoCurrSong(View view) {
        if (rows != null && rows.isSearching()) {
            closeSearchBar(null);
        }
        unfoldAndscrollToCurrSong();
    }

    public void toggleMoreButtons(View view) {
        if (isEditModeEnabled()) {
            stopCloseMoreButtonsTimer();
            moreButtonsLayout.setVisibility(View.GONE);
        } else {
            moreButtonsLayout.setVisibility(View.VISIBLE);
            startCloseMoreButtonsTimer();
        }
    }

    private boolean isEditModeEnabled() {
        return moreButtonsLayout.getVisibility() == View.VISIBLE;
    }

    private void startCloseMoreButtonsTimer() {
        stopCloseMoreButtonsTimer();
        uiHandler.postDelayed(autoCloseMoreButtonsRunnable, 16_000L);
    }

    private void stopCloseMoreButtonsTimer() {
        uiHandler.removeCallbacks(autoCloseMoreButtonsRunnable);
    }

    public void openSettings(View view) {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivityForResult(intent, SETTINGS_ACTION);
        startCloseMoreButtonsTimer();
    }

    public void openSort(View view) {
        openSortMenu();
        startCloseMoreButtonsTimer();
    }

    public void openRepeat(View view) {
        openRepeatMenu();
        startCloseMoreButtonsTimer();
    }

    // One-tap Shuffle toggle (GitLab #119) with instant localized Toast feedback
    public void openShuffle(View view) {
        boolean nextState = !params.getShuffle();
        params.setShuffle(nextState);
        setShuffleButton();
        Toast.makeText(this,
                nextState ? R.string.shuffle_enabled_toast : R.string.shuffle_disabled_toast,
                Toast.LENGTH_SHORT).show();
        startCloseMoreButtonsTimer();
    }

    public void openTextSize(View view) {
        params.setChooseTextSize(!params.getChoosedTextSize());
        applyTextSize();
        setTextSizeButton();
        startCloseMoreButtonsTimer();
    }

    public void openMinRating(View view) {
        openRatingMenu();
        startCloseMoreButtonsTimer();
    }

    public void unfoldAndscrollToCurrSong() {
        if (rows == null) return;
        if (rows.unfoldCurrPos() && songAdt != null)
            songAdt.notifyDataSetChanged();
        scrollToSong(rows.getCurrPos());
        updateRatings();
    }

    public void scrollToCurrSong() {
        if (rows != null) {
            scrollToSong(rows.getCurrPos());
        }
    }

    public void scrollToSong(int gotoSong) {
        if (rows == null || rows.size() == 0 || gotoSong < 0 || gotoSong >= rows.size())
            return;

        int first = songView.getFirstVisiblePosition();
        int last = songView.getLastVisiblePosition();
        int nbRow = last - first;
        if (nbRow < 0) {
            nbRow = 1;
            last = first + 1;
        }

        int showAroundTop = Math.max(1, nbRow / 5);
        int showAroundBottom = Math.max(1, nbRow / 2);

        int offset = 0;
        if (gotoSong > last) offset = gotoSong - last;
        if (gotoSong < first) offset = first - gotoSong;

        if (offset > 50) {
            gotoSong = Math.max(0, gotoSong - showAroundTop);
            songView.setSelection(gotoSong);
        } else {
            if (gotoSong + showAroundBottom >= last) {
                gotoSong = Math.min(rows.size() - 1, gotoSong + showAroundBottom);
            } else {
                gotoSong = Math.max(0, gotoSong - showAroundTop);
            }
            songView.smoothScrollToPosition(gotoSong);
        }
    }

    public MusicService getMusicSrv() {
        return musicSrv;
    }

    public void applyTextSize() {
        int textSize = !params.getChoosedTextSize()
                ? params.getNormalTextSize()
                : params.getBigTextSize();

        RowSong.textSize = textSize;
        RowGroup.textSize = (int) (textSize * params.getTextSizeRatio());
        if (songAdt != null)
            songAdt.notifyDataSetChanged();
    }

    private void restore() {
        noLock = params.getNoLock();
        followSong = params.getFollowSong();
        applyTextSize();
    }

    private void save() {
        params.setNoLock(noLock);
    }

    private void vibrate() {
        if (!params.getVibrate() || vibrator == null) return;
        try {
            if (SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                @SuppressWarnings("deprecation")
                long dur = 18;
                vibrator.vibrate(dur);
            }
        } catch (Exception ignored) {
        }
    }
}
