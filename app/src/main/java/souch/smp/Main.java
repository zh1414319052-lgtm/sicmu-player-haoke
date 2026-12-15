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
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.AnimationDrawable;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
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
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Timer;
import java.util.TimerTask;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import souch.smp.update.HaokeUpdateDialog;
import souch.smp.update.HaokeUpdateManager;
import souch.smp.update.HaokeUpdateModels;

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
    private boolean isIndustrialTheme;

    private Vibrator vibrator;
    private ImageButton appButton;
    private AnimationDrawable appAnimation;
    private HaokeUpdateManager updateManager;
    private AlertDialog activeUpdateDialog;
    private final HaokeUpdateManager.AutoPromptListener autoUpdatePromptListener =
            new HaokeUpdateManager.AutoPromptListener() {
                @Override
                public boolean isSafeToPrompt() {
                    boolean searchOpen = searchBarLayout != null && searchBarLayout.getVisibility() == View.VISIBLE;
                    boolean moreOpen = moreButtonsLayout != null && moreButtonsLayout.getVisibility() == View.VISIBLE;
                    boolean playingNow = serviceBound && musicSrv != null && musicSrv.isInState(PlayerState.Started);
                    return !isFinishing()
                            && !isActivityDestroyed()
                            && activeUpdateDialog == null
                            && !detailsOpened
                            && !searchOpen
                            && !moreOpen
                            && !playingNow;
                }

                @Override
                public void onPresentAutoUpdate(@NonNull HaokeUpdateModels.ReleaseInfo release) {
                    if (!isSafeToPrompt()) return;
                    activeUpdateDialog = HaokeUpdateDialog.show(
                            Main.this, release, updateManager, () -> activeUpdateDialog = null);
                }
            };
    private final Runnable attachUpdateCheckRunnable = () -> {
        if (updateManager != null && !isFinishing() && !isActivityDestroyed()) {
            updateManager.attachForeground(autoUpdatePromptListener);
        }
    };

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
    private static final int M3U_IMPORT_REQUEST_CODE = 1031;
    private static final int M3U_EXPORT_REQUEST_CODE = 1032;

    private boolean hadAudioPermissionOnCreate = false;
    private Uri pendingExternalUri = null;
    private boolean autoPlayOnOpenTriggered = false;

    // Sleep timer badge & queue label & segmented tabs
    private TextView sleepBadge;
    private TextView queueLabel;
    private TextView chipFolderTree;
    private TextView chipRecentAdded;
    private TextView chipRecentPlayed;
    private TextView chipOpenQueue;

    // Offline LRC & Embedded Lyrics panel
    private View detailsCoverContainer;
    private View detailsLyricsContainer;
    private TextView tabCoverBtn;
    private TextView tabLyricsBtn;
    private TextView lyricsHintText;
    private TextView lyricsEmptyText;
    private ListView lyricsListView;
    private boolean showingLyricsTab = false;
    private long loadedLyricsSongId = -1L;
    private LyricsParser.LyricsDocument currentLyricsDoc = null;
    private int activeLyricIndex = -1;
    private LyricsAdapter lyricsAdapter;

    // Pending M3U export list
    private List<RowSong> pendingM3uExportSongs = null;

    // Volume-key long-press skip state
    private boolean volumeKeyLongTriggered = false;
    private int activeVolumeKeyCode = 0;
    private final Runnable volumeKeyLongPressRunnable = () -> {
        volumeKeyLongTriggered = true;
        vibrate();
        if (activeVolumeKeyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            playNext(null);
        } else if (activeVolumeKeyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            playPrev(null);
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        params = new ParametersImpl(this);
        appliedThemePref = params.getTheme();
        isIndustrialTheme = Theme.isIndustrial(this, appliedThemePref);
        setTheme(Theme.resolveThemeResId(this, appliedThemePref));

        super.onCreate(savedInstanceState);
        Log.d("Main", "onCreate");

        setContentView(R.layout.activity_main);
        finishing = false;
        updateManager = SicMuApplication.getUpdateManager(this);

        applySystemBarAppearanceAndInsets();
        hideSystemBars();

        songView = findViewById(R.id.song_list);
        playButton = findViewById(R.id.play_button);
        int initPlayIcon = getPlayIconResId();
        playButton.setImageResource(initPlayIcon);
        playButton.setTag(initPlayIcon);
        playButton.setOnTouchListener(keycapTouchListener);

        ImageButton gotoButton = findViewById(R.id.goto_button);
        gotoButton.setOnTouchListener(keycapTouchListener);
        gotoButton.setOnLongClickListener(gotoSongLongListener);

        ImageButton moreButton = findViewById(R.id.more_button);
        if (moreButton != null) {
            moreButton.setOnTouchListener(keycapTouchListener);
        }
        ImageButton searchToggleBtn = findViewById(R.id.search_toggle_button);
        if (searchToggleBtn != null) {
            searchToggleBtn.setOnTouchListener(keycapTouchListener);
        }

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
        sleepBadge = findViewById(R.id.sleep_badge);
        queueLabel = findViewById(R.id.queue_label);
        chipFolderTree = findViewById(R.id.chip_folder_tree);
        chipRecentAdded = findViewById(R.id.chip_recent_added);
        chipRecentPlayed = findViewById(R.id.chip_recent_played);
        chipOpenQueue = findViewById(R.id.chip_open_queue);
        setupSearchInput();
        updateSegmentedTabsState();

        detailsLayout = findViewById(R.id.details_layout);
        detailsLayout.setVisibility(View.GONE);
        detailsToggledFollowAuto = !isIndustrialTheme;
        detailsCoverContainer = findViewById(R.id.details_cover_container);
        detailsLyricsContainer = findViewById(R.id.details_lyrics_container);
        tabCoverBtn = findViewById(R.id.tab_cover_btn);
        tabLyricsBtn = findViewById(R.id.tab_lyrics_btn);
        lyricsHintText = findViewById(R.id.lyrics_hint_text);
        lyricsEmptyText = findViewById(R.id.lyrics_empty_text);
        lyricsListView = findViewById(R.id.lyrics_list);
        lyricsAdapter = new LyricsAdapter();
        lyricsListView.setAdapter(lyricsAdapter);
        lyricsListView.setOnItemClickListener((parent, view, position, id) -> {
            if (!serviceBound || musicSrv == null || currentLyricsDoc == null || !currentLyricsDoc.synced) return;
            if (position >= 0 && position < currentLyricsDoc.lines.size()) {
                long targetMs = currentLyricsDoc.lines.get(position).timeMs;
                if (targetMs >= 0) {
                    vibrate();
                    musicSrv.seekTo(targetMs);
                    activeLyricIndex = position;
                    lyricsAdapter.notifyDataSetChanged();
                }
            }
        });

        final int repeatDelta = 260;
        ImageButton prevButton = findViewById(R.id.prev_button);
        prevButton.setOnLongClickListener(prevGroupLongListener);
        prevButton.setOnTouchListener(keycapTouchListener);
        ImageButton nextButton = findViewById(R.id.next_button);
        nextButton.setOnLongClickListener(nextGroupLongListener);
        nextButton.setOnTouchListener(keycapTouchListener);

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

        appButton = findViewById(R.id.app_button);
        if (isIndustrialTheme) {
            appAnimation = null;
            appButton.setBackground(null);
            appButton.setImageResource(R.mipmap.ic_launcher);
        } else {
            appButton.setImageDrawable(null);
            appButton.setBackgroundResource(R.drawable.ic_actionbar_launcher_anim);
            appAnimation = (AnimationDrawable) appButton.getBackground();
        }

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
        Row.industrialStyle = isIndustrialTheme;
        Row.levelOffset = isIndustrialTheme ? 16 : 14;
        Row.backgroundColor = getColorFromAttr(R.attr.colorRowGroup);
        Row.accentColor = getColorFromAttr(R.attr.colorTextPlaying);
        Row.ratingOffColor = getColorFromAttr(R.attr.colorRatingOff);
        Row.treeLineColor = isIndustrialTheme
                ? ContextCompat.getColor(this, R.color.IndTreeLine)
                : getColorFromAttr(R.attr.colorDivider);

        RowSong.backgroundSongColor = getColorFromAttr(R.attr.colorRowSong);
        RowSong.backgroundPlayingSongColor = getColorFromAttr(R.attr.colorRowPlayingBg);
        RowSong.normalSongTextColor = getColorFromAttr(R.attr.colorTextNotPlaying);
        RowSong.playingSongTextColor = getColorFromAttr(R.attr.colorTextPlaying);
        RowSong.normalSongDurationTextColor = getColorFromAttr(R.attr.colorTextSecondary);

        RowGroup.normalTextColor = getColorFromAttr(R.attr.colorTextNotPlaying);
        RowGroup.secondaryTextColor = getColorFromAttr(R.attr.colorTextSecondary);
        RowGroup.playingTextColor = getColorFromAttr(R.attr.colorTextPlaying);
        RowGroup.backgroundOverrideColor = getColorFromAttr(R.attr.colorRowGroup2nd);

        if (seekbar instanceof IndustrialSeekBar) {
            ((IndustrialSeekBar) seekbar).setStyleColors(
                    isIndustrialTheme,
                    Row.accentColor,
                    isIndustrialTheme
                            ? ContextCompat.getColor(this, R.color.IndTreeLine)
                            : getColorFromAttr(R.attr.colorTextSecondary),
                    isIndustrialTheme
                            ? ContextCompat.getColor(this, R.color.IndBorder)
                            : getColorFromAttr(R.attr.colorDivider));
        }
    }

    private int getPlayIconResId() {
        return isIndustrialTheme ? R.drawable.ic_key_play : R.drawable.ic_action_play;
    }

    private int getPauseIconResId() {
        return isIndustrialTheme ? R.drawable.ic_key_pause : R.drawable.ic_action_pause;
    }

    private void updateSegmentedTabsState() {
        if (chipFolderTree == null || chipRecentAdded == null || chipRecentPlayed == null) return;
        Filter f = rows != null ? rows.getFilter() : Filter.TREE;
        boolean treeActive = (f != Filter.RECENT_ADDED && f != Filter.RECENT_PLAYED);
        boolean addedActive = (f == Filter.RECENT_ADDED);
        boolean playedActive = (f == Filter.RECENT_PLAYED);

        styleSegmentedTab(chipFolderTree, getString(R.string.chip_folder_tree), treeActive);
        styleSegmentedTab(chipRecentAdded, getString(R.string.chip_recent_added), addedActive);
        styleSegmentedTab(chipRecentPlayed, getString(R.string.chip_recent_played), playedActive);
    }

    private void styleSegmentedTab(TextView tab, String label, boolean active) {
        if (tab == null) return;
        if (active) {
            tab.setBackgroundResource(R.drawable.bg_ind_tab_active);
            String full = label + " •";
            SpannableString sp = new SpannableString(full);
            sp.setSpan(new ForegroundColorSpan(Row.accentColor),
                    full.length() - 1, full.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tab.setText(sp);
            tab.setTextColor(ContextCompat.getColor(this, R.color.White));
            tab.setTypeface(null, Typeface.BOLD);
        } else {
            tab.setBackgroundResource(R.drawable.bg_ind_tab_inactive);
            tab.setText(label);
            tab.setTextColor(getColorFromAttr(R.attr.colorTextNotPlaying));
            tab.setTypeface(null, Typeface.NORMAL);
        }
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

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (params != null && params.getVolumeKeySkip() && serviceBound && musicSrv != null) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (event.getRepeatCount() == 0) {
                        volumeKeyLongTriggered = false;
                        activeVolumeKeyCode = code;
                        uiHandler.removeCallbacks(volumeKeyLongPressRunnable);
                        uiHandler.postDelayed(volumeKeyLongPressRunnable, 420L);
                    }
                    return true;
                } else if (event.getAction() == KeyEvent.ACTION_UP) {
                    uiHandler.removeCallbacks(volumeKeyLongPressRunnable);
                    if (!volumeKeyLongTriggered) {
                        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                        if (am != null) {
                            int dir = code == KeyEvent.KEYCODE_VOLUME_UP
                                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
                            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
                        }
                    }
                    volumeKeyLongTriggered = false;
                    activeVolumeKeyCode = 0;
                    return true;
                }
            }
        }
        return super.dispatchKeyEvent(event);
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
                if (rows.getFilter() == Filter.RECENT_PLAYED) {
                    emptyStateTitle.setText(R.string.empty_recent_played_title);
                    emptyStateSubtitle.setText(R.string.empty_recent_played_subtitle);
                    emptyStateSubtitle.setVisibility(View.VISIBLE);
                    emptyStateActions.setVisibility(View.GONE);
                } else {
                    emptyStateTitle.setText(R.string.empty_library_title);
                    emptyStateSubtitle.setText(R.string.empty_library_subtitle);
                    emptyStateSubtitle.setVisibility(View.VISIBLE);
                    emptyStateActions.setVisibility(View.VISIBLE);
                    Button includeAllBtn = findViewById(R.id.empty_include_all_button);
                    if (includeAllBtn != null) {
                        includeAllBtn.setVisibility(params.getIncludeAllAudio() ? View.GONE : View.VISIBLE);
                    }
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
            } else if (!autoPlayOnOpenTriggered && params.getAutoPlayOnOpen()
                    && !musicSrv.playingLaunched() && rows.getCurrSong() != null) {
                autoPlayOnOpenTriggered = true;
                playAlreadySelectedSong();
            }
            setPlaybackSpeedText();
            updateSleepAndQueueBadges();
            updateSegmentedTabsState();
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
                if (updateManager != null) updateManager.notifyBusyAudioActivity();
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
        } else if (requestCode == M3U_IMPORT_REQUEST_CODE && resultCode == RESULT_OK) {
            if (data != null && data.getData() != null && serviceBound && musicSrv != null && rows != null) {
                final Uri uri = data.getData();
                new Thread(() -> {
                    int added = musicSrv.getPlayQueue().importM3u(getApplicationContext(), uri, rows);
                    runOnUiThread(() -> {
                        updateSleepAndQueueBadges();
                        if (added > 0) {
                            Toast.makeText(Main.this,
                                    getString(R.string.m3u_import_success, added),
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(Main.this, R.string.m3u_import_none, Toast.LENGTH_LONG).show();
                        }
                    });
                }, "SicMuImportM3u").start();
            }
        } else if (requestCode == M3U_EXPORT_REQUEST_CODE && resultCode == RESULT_OK) {
            if (data != null && data.getData() != null && pendingM3uExportSongs != null) {
                final Uri uri = data.getData();
                final List<RowSong> toExport = new ArrayList<>(pendingM3uExportSongs);
                pendingM3uExportSongs = null;
                new Thread(() -> {
                    boolean ok = PlayQueueManager.exportM3u(getApplicationContext(), uri, toExport);
                    runOnUiThread(() -> Toast.makeText(Main.this,
                            ok ? getString(R.string.m3u_export_success, toExport.size())
                                    : getString(R.string.m3u_export_failed),
                            Toast.LENGTH_SHORT).show());
                }, "SicMuExportM3u").start();
            }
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
        uiHandler.removeCallbacks(attachUpdateCheckRunnable);
        uiHandler.postDelayed(attachUpdateCheckRunnable, 750L);
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(attachUpdateCheckRunnable);
        if (updateManager != null) {
            updateManager.detachForeground();
        }
        super.onPause();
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
        if (activeUpdateDialog != null && activeUpdateDialog.isShowing()) {
            try {
                activeUpdateDialog.dismiss();
            } catch (Exception ignored) {
            }
            activeUpdateDialog = null;
        }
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
                    updateActiveLyricHighlight(currPosMs);
                }
            }
            updateSleepAndQueueBadges();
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
                int pauseIcon = getPauseIconResId();
                playButton.setImageResource(pauseIcon);
                playButton.setTag(pauseIcon);
                if (appAnimation != null) appAnimation.start();
            } else {
                int playIcon = getPlayIconResId();
                playButton.setImageResource(playIcon);
                playButton.setTag(playIcon);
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
        if (isIndustrialTheme) {
            seekbar.setMax(100);
            seekbar.setProgress(0);
            seekbar.setVisibility(View.VISIBLE);
            if (appButton != null) {
                appButton.setImageResource(R.mipmap.ic_launcher);
            }
        } else {
            seekbar.setVisibility(View.INVISIBLE);
        }
        currDuration.setText(R.string.app_name);
        int playIcon = getPlayIconResId();
        playButton.setImageResource(playIcon);
        playButton.setTag(playIcon);
        if (!seekButtonsOpened)
            posButton.setImageDrawable(null);
        if (appAnimation != null) appAnimation.stop();
    }

    private void openSeekButtons(boolean open) {
        seekButtonsOpened = open;
        if (open) {
            posButton.setImageResource(isIndustrialTheme ? R.drawable.ic_ind_chevron_up : R.drawable.ic_action_close_pos);
            seekButtonsLayout.setVisibility(View.VISIBLE);
        } else {
            posButton.setImageResource(isIndustrialTheme ? R.drawable.ic_ind_chevron_down : R.drawable.ic_action_open_pos);
            seekButtonsLayout.setVisibility(View.GONE);
        }
    }

    public void toggleSeekButtons(View view) {
        openSeekButtons(!seekButtonsOpened);
    }

    private void openDetails(boolean open) {
        detailsOpened = open;
        if (open) {
            detailsLayout.setAlpha(0f);
            detailsLayout.setVisibility(View.VISIBLE);
            detailsLayout.animate().alpha(1f).setDuration(150L).start();
        } else {
            detailsLayout.setVisibility(View.GONE);
        }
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
                if (isIndustrialTheme && imageNum == 0 && appButton != null) {
                    appButton.setImageBitmap(bitmap);
                }
            } else {
                albumImage.setImageResource(R.drawable.ic_default_coverart);
                if (isIndustrialTheme && imageNum == 0 && appButton != null) {
                    appButton.setImageResource(R.mipmap.ic_launcher);
                }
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

            String artist = rowSong.getArtist();
            if (artist == null || artist.isEmpty() || "<unknown>".equalsIgnoreCase(artist) || Rows.defaultStr.equals(artist)) {
                String folder = rowSong.getFolder();
                if (folder != null && !folder.isEmpty() && !".".equals(folder)) {
                    songArtist.setText(folder);
                    songArtist.setVisibility(View.VISIBLE);
                } else {
                    songArtist.setText("");
                    songArtist.setVisibility(View.GONE);
                }
            } else {
                songArtist.setText(artist);
                songArtist.setVisibility(View.VISIBLE);
            }

            String album = rowSong.getAlbum();
            if (rowSong.getYear() > 1000)
                album = rowSong.getYear() + " - " + album;
            songAlbum.setText(album);

            songMime.setText(rowSong.getMime() != null ? rowSong.getMime() : "");

            rowSong.getAlbumBmpAsync(getApplicationContext(), coverArtNum,
                    (rowSongId, imageNum, bitmap) -> setCoverArt(rowSongId, imageNum, bitmap));

            setRatingDetails();
            if (rowSong.getID() != loadedLyricsSongId) {
                loadLyricsForSongAsync(rowSong);
            }
        }
    }

    public void showCoverDetailsTab(View view) {
        showingLyricsTab = false;
        updateDetailsTabVisibility();
    }

    public void showLyricsDetailsTab(View view) {
        showingLyricsTab = true;
        updateDetailsTabVisibility();
        if (rows != null && rows.getCurrSong() != null && rows.getCurrSong().getID() != loadedLyricsSongId) {
            loadLyricsForSongAsync(rows.getCurrSong());
        }
    }

    private void updateDetailsTabVisibility() {
        if (detailsCoverContainer == null || detailsLyricsContainer == null) return;
        detailsCoverContainer.setVisibility(showingLyricsTab ? View.GONE : View.VISIBLE);
        detailsLyricsContainer.setVisibility(showingLyricsTab ? View.VISIBLE : View.GONE);
        int white = ContextCompat.getColor(this, R.color.White);
        int inactiveColor = getColorFromAttr(R.attr.colorTextSecondary);
        if (tabCoverBtn != null) {
            tabCoverBtn.setBackgroundResource(showingLyricsTab ? 0 : R.drawable.bg_ind_tab_active);
            tabCoverBtn.setTextColor(showingLyricsTab ? inactiveColor : white);
            tabCoverBtn.setTypeface(null, showingLyricsTab ? Typeface.NORMAL : Typeface.BOLD);
        }
        if (tabLyricsBtn != null) {
            tabLyricsBtn.setBackgroundResource(showingLyricsTab ? R.drawable.bg_ind_tab_active : 0);
            tabLyricsBtn.setTextColor(showingLyricsTab ? white : inactiveColor);
            tabLyricsBtn.setTypeface(null, showingLyricsTab ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (lyricsHintText != null) {
            boolean showHint = showingLyricsTab && currentLyricsDoc != null && currentLyricsDoc.synced;
            lyricsHintText.setVisibility(showHint ? View.VISIBLE : View.GONE);
        }
    }

    private void loadLyricsForSongAsync(@NonNull RowSong song) {
        final long targetId = song.getID();
        final String songPath = song.getPath();
        loadedLyricsSongId = targetId;
        activeLyricIndex = -1;
        new Thread(() -> {
            LyricsParser.LyricsDocument doc = LyricsParser.loadForSong(songPath);
            runOnUiThread(() -> {
                if (isFinishing() || isActivityDestroyed()) return;
                RowSong curr = rows != null ? rows.getCurrSong() : null;
                if (curr != null && curr.getID() != targetId) return;
                currentLyricsDoc = doc;
                activeLyricIndex = -1;
                if (lyricsAdapter != null) lyricsAdapter.notifyDataSetChanged();
                if (lyricsEmptyText != null) {
                    lyricsEmptyText.setVisibility(doc == null || doc.isEmpty() ? View.VISIBLE : View.GONE);
                }
                if (lyricsListView != null) {
                    lyricsListView.setVisibility(doc == null || doc.isEmpty() ? View.GONE : View.VISIBLE);
                }
                updateDetailsTabVisibility();
                if (serviceBound && musicSrv != null) {
                    updateActiveLyricHighlight(musicSrv.getCurrentPositionMs());
                }
            });
        }, "SicMuLyricsLoad").start();
    }

    private void updateActiveLyricHighlight(long positionMs) {
        if (!detailsOpened || !showingLyricsTab || currentLyricsDoc == null || !currentLyricsDoc.synced) {
            return;
        }
        int newIdx = currentLyricsDoc.findActiveIndex(positionMs);
        if (newIdx != activeLyricIndex) {
            activeLyricIndex = newIdx;
            if (lyricsAdapter != null) {
                lyricsAdapter.notifyDataSetChanged();
            }
            if (lyricsListView != null && newIdx >= 0) {
                int targetTop = Math.max(0, newIdx - 1);
                lyricsListView.smoothScrollToPositionFromTop(targetTop, Row.convertDpToPixels(18, getResources()), 220);
            }
        }
    }

    private class LyricsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return currentLyricsDoc == null || currentLyricsDoc.lines == null ? 0 : currentLyricsDoc.lines.size();
        }

        @Override
        public Object getItem(int position) {
            return currentLyricsDoc.lines.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            TextView tv;
            if (convertView instanceof TextView) {
                tv = (TextView) convertView;
            } else {
                tv = new TextView(Main.this);
                int padH = Row.convertDpToPixels(10, getResources());
                int padV = Row.convertDpToPixels(5, getResources());
                tv.setPadding(padH, padV, padH, padV);
                tv.setGravity(Gravity.CENTER_HORIZONTAL);
            }
            LyricsParser.LyricLine line = currentLyricsDoc.lines.get(position);
            tv.setText(line.text);
            boolean isActive = currentLyricsDoc.synced && position == activeLyricIndex;
            tv.setTextColor(getColorFromAttr(isActive ? R.attr.colorTextPlaying : R.attr.colorTextSecondary));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, isActive ? 15f : 13f);
            tv.setTypeface(null, isActive ? Typeface.BOLD : Typeface.NORMAL);
            return tv;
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
            lp.height = Row.convertDpToPixels(208, getResources());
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

        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Integer> actions = new ArrayList<>();
        final int ACT_PLAY = 0, ACT_RESUME = 1, ACT_PIN = 2, ACT_ADD_QUEUE = 3,
                ACT_EXPORT_M3U = 4, ACT_RATE_UNRATED = 5, ACT_RATE_ALL = 6, ACT_RESCAN = 7;

        labels.add(getString(R.string.action_play));
        actions.add(ACT_PLAY);

        final String folderPath = row.getPath();
        if (folderPath != null && !folderPath.isEmpty() && rows != null) {
            LibraryStateStore.FolderCheckpoint cp = LibraryStateStore.getFolderCheckpoint(this, folderPath);
            if (cp != null) {
                RowSong cpSong = rows.findSongById(cp.songId);
                if (cpSong != null) {
                    labels.add(getString(R.string.action_resume_folder_at,
                            cutLongStringAndDots(cpSong.getTitle(), 22),
                            RowSong.msToMinutes(cp.positionMs)));
                    actions.add(ACT_RESUME);
                }
            }
            if (rows.getFilter() == Filter.TREE || rows.getFilter() == Filter.FOLDER) {
                boolean pinned = LibraryStateStore.isFolderPinned(this, folderPath);
                labels.add(getString(pinned ? R.string.action_unpin_folder : R.string.action_pin_folder));
                actions.add(ACT_PIN);
            }
        }

        labels.add(getString(R.string.action_add_folder_to_queue));
        actions.add(ACT_ADD_QUEUE);
        labels.add(getString(R.string.action_export_folder_m3u));
        actions.add(ACT_EXPORT_M3U);
        labels.add(getString(R.string.action_rate_group));
        actions.add(ACT_RATE_UNRATED);
        labels.add(getString(R.string.action_rate_group_overwrite));
        actions.add(ACT_RATE_ALL);
        labels.add(getString(R.string.action_rescan));
        actions.add(ACT_RESCAN);

        altBld.setItems(labels.toArray(new CharSequence[0]), (DialogInterface dialog, int idx) -> {
            if (musicSrv == null || rows == null || idx < 0 || idx >= actions.size()) return;
            switch (actions.get(idx)) {
                case ACT_PLAY:
                    longClickOnRow(position);
                    break;
                case ACT_RESUME:
                    if (musicSrv.resumeFolderFromCheckpoint(folderPath)) {
                        updatePlayButton();
                        disableTrackLooper(false);
                        unfoldAndscrollToCurrSong();
                    }
                    break;
                case ACT_PIN: {
                    boolean nowPinned = LibraryStateStore.togglePinFolder(this, folderPath);
                    rows.reinit();
                    if (songAdt != null) songAdt.notifyDataSetChanged();
                    unfoldAndscrollToCurrSong();
                    Toast.makeText(this,
                            getString(nowPinned ? R.string.toast_folder_pinned : R.string.toast_folder_unpinned, row.getName()),
                            Toast.LENGTH_SHORT).show();
                    break;
                }
                case ACT_ADD_QUEUE: {
                    ArrayList<RowSong> songs = rows.getSongsInGroup(row);
                    musicSrv.getPlayQueue().addAllToQueue(songs);
                    updateSleepAndQueueBadges();
                    Toast.makeText(this,
                            getString(R.string.toast_folder_queue_added, songs.size()),
                            Toast.LENGTH_SHORT).show();
                    break;
                }
                case ACT_EXPORT_M3U: {
                    ArrayList<RowSong> songs = rows.getSongsInGroup(row);
                    launchM3uExport(songs, row.getName());
                    break;
                }
                case ACT_RATE_UNRATED:
                    if (ensureAllFilesAccessForWriteOrDelete()) {
                        openRateRowMenu(row.getName(), position, false);
                    }
                    break;
                case ACT_RATE_ALL:
                    if (ensureAllFilesAccessForWriteOrDelete()) {
                        openRateRowMenu(row.getName(), position, true);
                    }
                    break;
                case ACT_RESCAN:
                    rescan(row);
                    break;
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
        final int ACT_PLAY = 0, ACT_PLAY_NEXT = 1, ACT_ADD_QUEUE = 2, ACT_LOCATE = 3,
                ACT_RATE = 4, ACT_DETAILS = 5, ACT_SHARE = 6, ACT_RENAME = 7, ACT_DELETE = 8;

        labels.add(getString(R.string.action_play));
        actions.add(ACT_PLAY);
        labels.add(getString(R.string.action_play_next));
        actions.add(ACT_PLAY_NEXT);
        labels.add(getString(R.string.action_add_to_queue));
        actions.add(ACT_ADD_QUEUE);
        if (rows != null && (rows.isSearching()
                || rows.getFilter() == Filter.RECENT_ADDED
                || rows.getFilter() == Filter.RECENT_PLAYED)) {
            labels.add(getString(R.string.action_locate_in_tree));
            actions.add(ACT_LOCATE);
        }
        labels.add(getString(R.string.action_rate_song));
        actions.add(ACT_RATE);
        labels.add(getString(R.string.show_song_details));
        actions.add(ACT_DETAILS);
        labels.add(getString(R.string.action_share_song));
        actions.add(ACT_SHARE);
        if (rows != null && row != rows.getCurrSong()) {
            labels.add(getString(R.string.action_rename_song));
            actions.add(ACT_RENAME);
            labels.add(getString(R.string.action_delete_song));
            actions.add(ACT_DELETE);
        }

        altBld.setItems(labels.toArray(new CharSequence[0]), (DialogInterface dialog, int idx) -> {
            if (musicSrv == null || idx < 0 || idx >= actions.size()) return;
            switch (actions.get(idx)) {
                case ACT_PLAY:
                    clickOnRow(position);
                    break;
                case ACT_PLAY_NEXT:
                    musicSrv.getPlayQueue().playNext(row.getID());
                    updateSleepAndQueueBadges();
                    Toast.makeText(this,
                            getString(R.string.toast_play_next_added, row.getTitle()),
                            Toast.LENGTH_SHORT).show();
                    break;
                case ACT_ADD_QUEUE:
                    musicSrv.getPlayQueue().addToQueue(row.getID());
                    updateSleepAndQueueBadges();
                    Toast.makeText(this,
                            getString(R.string.toast_queue_added, row.getTitle()),
                            Toast.LENGTH_SHORT).show();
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
                case ACT_SHARE:
                    shareSongFile(row);
                    break;
                case ACT_RENAME:
                    promptRenameSongFile(row);
                    break;
                case ACT_DELETE:
                    deleteSongFile(row);
                    break;
            }
        });
        altBld.create().show();
    }

    private void shareSongFile(@NonNull RowSong song) {
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            String mime = song.getMime();
            share.setType(mime != null && !mime.isEmpty() ? mime : "audio/*");
            share.putExtra(Intent.EXTRA_STREAM, song.getExternalContentUri());
            share.putExtra(Intent.EXTRA_SUBJECT, song.getTitle());
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, getString(R.string.share_song_chooser)));
        } catch (Exception e) {
            Toast.makeText(this, R.string.share_song_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void promptRenameSongFile(@NonNull RowSong song) {
        if (rows == null || song == rows.getCurrSong()) return;
        if (!ensureAllFilesAccessForWriteOrDelete()) return;

        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint(R.string.rename_song_hint);
        input.setText(song.getFilename());
        int dot = song.getFilename().lastIndexOf('.');
        if (dot > 0) {
            input.setSelection(0, dot);
        } else {
            input.setSelection(input.getText().length());
        }
        int pad = Row.convertDpToPixels(16, getResources());
        LinearLayout box = new LinearLayout(this);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle(R.string.rename_song_title)
                .setView(box)
                .setPositiveButton(R.string.action_ok, (d, w) -> {
                    String newName = input.getText().toString().trim();
                    if (newName.isEmpty()) return;
                    if (rows.renameSongFile(song, newName)) {
                        if (songAdt != null) songAdt.notifyDataSetChanged();
                        Toast.makeText(this, getString(R.string.rename_song_ok, song.getFilename()),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, R.string.rename_song_failed, Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void locateSongInTree(@NonNull RowSong row) {
        closeSearchBar(null);
        if (rows != null) {
            if (rows.getFilter() == Filter.RECENT_ADDED || rows.getFilter() == Filter.RECENT_PLAYED) {
                rows.setFilter(Filter.TREE);
                setSortButton();
            }
            rows.selectSongById(row.getID());
            if (songAdt != null) songAdt.notifyDataSetChanged();
            updateEmptyAndWarningState();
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
                getString(R.string.action_sort_artist),
                getString(R.string.action_sort_recent_added),
                getString(R.string.action_sort_recent_played)
        };

        int checkedItem;
        switch (rows.getFilter()) {
            case TREE: checkedItem = 0; break;
            case FOLDER: checkedItem = 1; break;
            case ARTIST: checkedItem = 2; break;
            case RECENT_ADDED: checkedItem = 3; break;
            case RECENT_PLAYED: checkedItem = 4; break;
            default: checkedItem = 0; break;
        }

        altBld.setSingleChoiceItems(items, checkedItem, (DialogInterface dialog, int item) -> {
            if (musicSrv != null && rows != null) {
                Filter target;
                switch (item) {
                    case 1: target = Filter.FOLDER; break;
                    case 2: target = Filter.ARTIST; break;
                    case 3: target = Filter.RECENT_ADDED; break;
                    case 4: target = Filter.RECENT_PLAYED; break;
                    default: target = Filter.TREE; break;
                }
                switchLibraryFilter(target);
                dialog.dismiss();
            }
        });
        altBld.setNeutralButton(R.string.action_track_sort_order, (d, w) -> openSongSortOrderDialog());
        altBld.create().show();
    }

    private void openSongSortOrderDialog() {
        if (rows == null) return;
        String[] entries = getResources().getStringArray(R.array.song_sort_order_entries);
        int checked = rows.getSongSortOrder().ordinal();
        new AlertDialog.Builder(this)
                .setTitle(R.string.song_sort_order_title)
                .setSingleChoiceItems(entries, checked, (dialog, which) -> {
                    rows.setSongSortOrder(SongSortOrder.fromOrdinal(which));
                    if (songAdt != null) songAdt.notifyDataSetChanged();
                    unfoldAndscrollToCurrSong();
                    dialog.dismiss();
                })
                .show();
    }

    private void switchLibraryFilter(Filter target) {
        if (rows == null) return;
        if (rows.isSearching()) {
            searchInput.setText("");
            rows.clearSearch();
        }
        rows.setFilter(target);
        if (songAdt != null) songAdt.notifyDataSetChanged();
        updateEmptyAndWarningState();
        unfoldAndscrollToCurrSong();
        setSortButton();
        updateSegmentedTabsState();
    }

    public void showTreeView(View view) {
        switchLibraryFilter(Filter.TREE);
        closeSearchBar(null);
    }

    public void showRecentAdded(View view) {
        switchLibraryFilter(Filter.RECENT_ADDED);
        hideSoftKeyboard();
    }

    public void showRecentPlayed(View view) {
        switchLibraryFilter(Filter.RECENT_PLAYED);
        hideSoftKeyboard();
    }

    public void foldAllFromDrawer(View view) {
        fold();
        startCloseMoreButtonsTimer();
    }

    private void updateSleepAndQueueBadges() {
        if (!serviceBound || musicSrv == null) return;
        if (sleepBadge != null) {
            int mode = musicSrv.getSleepMode();
            if (mode == MusicService.SLEEP_TIMED) {
                long rem = musicSrv.getSleepRemainingMs();
                if (rem > 0) {
                    sleepBadge.setText(RowSong.msToMinutes(rem));
                    sleepBadge.setVisibility(View.VISIBLE);
                } else {
                    sleepBadge.setVisibility(View.GONE);
                }
            } else if (mode == MusicService.SLEEP_END_OF_TRACK) {
                sleepBadge.setText(R.string.sleep_badge_track);
                sleepBadge.setVisibility(View.VISIBLE);
            } else if (mode == MusicService.SLEEP_END_OF_FOLDER) {
                sleepBadge.setText(R.string.sleep_badge_folder);
                sleepBadge.setVisibility(View.VISIBLE);
            } else {
                sleepBadge.setVisibility(View.GONE);
            }
        }
        int qSize = musicSrv.getPlayQueue().size();
        if (queueLabel != null) {
            queueLabel.setText(qSize > 0
                    ? getString(R.string.label_queue) + " (" + qSize + ")"
                    : getString(R.string.label_queue));
        }
        if (chipOpenQueue != null) {
            chipOpenQueue.setText(qSize > 0
                    ? getString(R.string.chip_queue) + " (" + qSize + ")"
                    : getString(R.string.chip_queue));
        }
    }

    public void openSleepTimerDialog(View view) {
        if (!serviceBound || musicSrv == null) return;
        final ArrayList<String> labels = new ArrayList<>();
        final ArrayList<Integer> codes = new ArrayList<>();
        labels.add(getString(R.string.sleep_15m)); codes.add(15);
        labels.add(getString(R.string.sleep_30m)); codes.add(30);
        labels.add(getString(R.string.sleep_45m)); codes.add(45);
        labels.add(getString(R.string.sleep_60m)); codes.add(60);
        labels.add(getString(R.string.sleep_end_of_track)); codes.add(-1);
        labels.add(getString(R.string.sleep_end_of_folder)); codes.add(-2);
        if (musicSrv.getSleepMode() != MusicService.SLEEP_OFF) {
            labels.add(getString(R.string.sleep_cancel)); codes.add(0);
        }

        new AlertDialog.Builder(this)
                .setIcon(R.drawable.ic_menu_timer)
                .setTitle(R.string.sleep_dialog_title)
                .setItems(labels.toArray(new CharSequence[0]), (d, which) -> {
                    int c = codes.get(which);
                    if (c > 0) {
                        musicSrv.startSleepTimer(c);
                        Toast.makeText(this, getString(R.string.sleep_toast_minutes, c), Toast.LENGTH_SHORT).show();
                    } else if (c == -1) {
                        musicSrv.startSleepEndOfTrack();
                        Toast.makeText(this, R.string.sleep_toast_end_track, Toast.LENGTH_SHORT).show();
                    } else if (c == -2) {
                        musicSrv.startSleepEndOfFolder();
                        Toast.makeText(this, R.string.sleep_toast_end_folder, Toast.LENGTH_SHORT).show();
                    } else {
                        musicSrv.stopSleepTimer();
                        Toast.makeText(this, R.string.sleep_toast_cancelled, Toast.LENGTH_SHORT).show();
                    }
                    updateSleepAndQueueBadges();
                })
                .show();
        startCloseMoreButtonsTimer();
    }

    public void openQueueDialog(View view) {
        if (!serviceBound || musicSrv == null || rows == null) return;
        final PlayQueueManager pq = musicSrv.getPlayQueue();
        final List<RowSong> queued = pq.resolveSongs(rows);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(getString(R.string.queue_dialog_title, queued.size()))
                .setNeutralButton(R.string.queue_import_m3u, (d, w) -> launchM3uImport())
                .setPositiveButton(R.string.close, null);

        if (queued.isEmpty()) {
            builder.setMessage(R.string.queue_empty);
            builder.show();
        } else {
            final ArrayList<String> display = new ArrayList<>();
            for (int i = 0; i < queued.size(); i++) {
                RowSong s = queued.get(i);
                display.add((i + 1) + ". " + s.getTitle() + "  —  " + s.getArtist());
            }
            ListView lv = new ListView(this);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, display);
            lv.setAdapter(adapter);
            builder.setView(lv);
            builder.setNegativeButton(R.string.queue_clear, (d, w) -> {
                pq.clear();
                updateSleepAndQueueBadges();
                Toast.makeText(this, R.string.queue_cleared_toast, Toast.LENGTH_SHORT).show();
            });
            builder.setPositiveButton(R.string.queue_export_m3u, (d, w) -> launchM3uExport(queued, "sicmu_queue"));

            final AlertDialog dlg = builder.create();
            lv.setOnItemClickListener((parent, v, pos, id) -> {
                if (pos >= 0 && pos < queued.size()) {
                    RowSong picked = queued.get(pos);
                    pq.removeAt(pos);
                    rows.selectSongById(picked.getID());
                    playAlreadySelectedSong();
                    updateSleepAndQueueBadges();
                    dlg.dismiss();
                }
            });
            lv.setOnItemLongClickListener((parent, v, pos, id) -> {
                if (pos >= 0 && pos < queued.size()) {
                    pq.removeAt(pos);
                    queued.remove(pos);
                    display.clear();
                    for (int i = 0; i < queued.size(); i++) {
                        RowSong s = queued.get(i);
                        display.add((i + 1) + ". " + s.getTitle() + "  —  " + s.getArtist());
                    }
                    adapter.notifyDataSetChanged();
                    dlg.setTitle(getString(R.string.queue_dialog_title, queued.size()));
                    updateSleepAndQueueBadges();
                    Toast.makeText(this, R.string.queue_removed_toast, Toast.LENGTH_SHORT).show();
                    if (queued.isEmpty()) dlg.dismiss();
                    return true;
                }
                return false;
            });
            dlg.show();
        }
        startCloseMoreButtonsTimer();
    }

    private void launchM3uImport() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, M3U_IMPORT_REQUEST_CODE);
        } catch (Exception e) {
            Toast.makeText(this, R.string.m3u_import_none, Toast.LENGTH_SHORT).show();
        }
    }

    private void launchM3uExport(List<RowSong> songs, String baseName) {
        if (songs == null || songs.isEmpty()) {
            Toast.makeText(this, R.string.m3u_export_empty, Toast.LENGTH_SHORT).show();
            return;
        }
        pendingM3uExportSongs = new ArrayList<>(songs);
        String safeName = (baseName != null ? baseName : "playlist").replaceAll("[\\\\/:*?\"<>|]", "_") + ".m3u8";
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("audio/x-mpegurl");
            intent.putExtra(Intent.EXTRA_TITLE, safeName);
            startActivityForResult(intent, M3U_EXPORT_REQUEST_CODE);
        } catch (Exception e) {
            Toast.makeText(this, R.string.m3u_export_failed, Toast.LENGTH_SHORT).show();
        }
    }

    public void openEqualizerDialog(View view) {
        if (!serviceBound || musicSrv == null || musicSrv.getAudioEffects() == null) return;
        final AudioEffectsController fx = musicSrv.getAudioEffects();
        int pad = Row.convertDpToPixels(16, getResources());

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad / 2, pad, pad / 2);
        scroll.addView(root);

        // Preset selector
        String[] presetLabels = getResources().getStringArray(R.array.eq_presets);
        Spinner presetSpinner = new Spinner(this);
        ArrayAdapter<String> spinnerAdt = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, presetLabels);
        spinnerAdt.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        presetSpinner.setAdapter(spinnerAdt);
        root.addView(presetSpinner);

        final int numBands = fx.getNumberOfBands();
        final short[] range = fx.getBandLevelRange();
        final short minMb = range[0];
        final short maxMb = range[1];
        final int spanMb = Math.max(1, maxMb - minMb);
        final SeekBar[] bandBars = new SeekBar[numBands];
        final TextView[] bandLabels = new TextView[numBands];
        final boolean[] programmaticUpdate = { true };
        final int[] lastPresetPos = { fx.getPreset() };

        for (int i = 0; i < numBands; i++) {
            final short band = (short) i;
            final int freqHz = fx.getCenterFreqHz(band);
            final String freqLabel = freqHz >= 1000
                    ? String.format(Locale.US, "%.1f kHz", freqHz / 1000f)
                    : freqHz + " Hz";

            TextView label = new TextView(this);
            label.setPadding(0, Row.convertDpToPixels(8, getResources()), 0, 2);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
            bandLabels[i] = label;
            root.addView(label);

            SeekBar bar = new SeekBar(this);
            bar.setMax(spanMb);
            bandBars[i] = bar;
            root.addView(bar);

            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    short levelMb = (short) (minMb + progress);
                    label.setText(String.format(Locale.US, "%s  (%+.1f dB)", freqLabel, levelMb / 100f));
                    if (fromUser && !programmaticUpdate[0]) {
                        fx.setCustomBandLevel(band, levelMb);
                        if (presetSpinner.getSelectedItemPosition() != AudioEffectsController.PRESET_CUSTOM) {
                            programmaticUpdate[0] = true;
                            lastPresetPos[0] = AudioEffectsController.PRESET_CUSTOM;
                            presetSpinner.setSelection(AudioEffectsController.PRESET_CUSTOM);
                            programmaticUpdate[0] = false;
                        }
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
        }

        // Bass boost slider
        TextView bassLabel = new TextView(this);
        bassLabel.setPadding(0, Row.convertDpToPixels(12, getResources()), 0, 2);
        bassLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        bassLabel.setTypeface(null, Typeface.BOLD);
        root.addView(bassLabel);

        SeekBar bassBar = new SeekBar(this);
        bassBar.setMax(100);
        root.addView(bassBar);

        Runnable syncSliders = () -> {
            programmaticUpdate[0] = true;
            for (int i = 0; i < numBands; i++) {
                short lvl = fx.getCurrentBandLevel((short) i);
                int prog = Math.max(0, Math.min(spanMb, lvl - minMb));
                bandBars[i].setProgress(prog);
                int freqHz = fx.getCenterFreqHz((short) i);
                String freqLabel = freqHz >= 1000
                        ? String.format(Locale.US, "%.1f kHz", freqHz / 1000f)
                        : freqHz + " Hz";
                bandLabels[i].setText(String.format(Locale.US, "%s  (%+.1f dB)", freqLabel, lvl / 100f));
            }
            int bassPct = fx.getBassStrength() / 10;
            bassBar.setProgress(bassPct);
            bassLabel.setText(getString(R.string.eq_bass_boost, bassPct));
            programmaticUpdate[0] = false;
        };

        presetSpinner.setSelection(fx.getPreset(), false);
        syncSliders.run();

        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (programmaticUpdate[0] || position == lastPresetPos[0]) return;
                lastPresetPos[0] = position;
                fx.setPreset(position);
                syncSliders.run();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        bassBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                bassLabel.setText(getString(R.string.eq_bass_boost, progress));
                if (fromUser && !programmaticUpdate[0]) {
                    fx.setBassStrength(progress * 10);
                    if (presetSpinner.getSelectedItemPosition() == AudioEffectsController.PRESET_OFF && progress > 0) {
                        programmaticUpdate[0] = true;
                        lastPresetPos[0] = AudioEffectsController.PRESET_CUSTOM;
                        presetSpinner.setSelection(AudioEffectsController.PRESET_CUSTOM);
                        programmaticUpdate[0] = false;
                    }
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.eq_dialog_title)
                .setView(scroll)
                .setNeutralButton(R.string.eq_system_eq, (d, w) -> openSystemEqualizer())
                .setNegativeButton(R.string.eq_reset, (d, w) -> {
                    fx.setPreset(AudioEffectsController.PRESET_OFF);
                    fx.setBassStrength(0);
                })
                .setPositiveButton(R.string.close, null)
                .show();
        startCloseMoreButtonsTimer();
    }

    private void openSystemEqualizer() {
        try {
            Intent intent = new Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL);
            intent.putExtra(AudioEffect.EXTRA_PACKAGE_NAME, getPackageName());
            intent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC);
            if (musicSrv != null && musicSrv.getAudioSessionId() > 0) {
                intent.putExtra(AudioEffect.EXTRA_AUDIO_SESSION, musicSrv.getAudioSessionId());
            }
            startActivityForResult(intent, 0);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.eq_system_eq_unavailable, Toast.LENGTH_SHORT).show();
        }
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
        if (isIndustrialTheme) {
            return params.getChoosedTextSize() ? R.drawable.ic_ind_font_large : R.drawable.ic_ind_font_regular;
        }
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
            if (updateManager != null) updateManager.notifyBusyAudioActivity();
            musicSrv.start();
        } else {
            if (updateManager != null) updateManager.notifyBusyAudioActivity();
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

    private final View.OnTouchListener keycapTouchListener = (v, event) -> {
        int action = event.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            vibrate();
            v.animate().scaleX(0.95f).scaleY(0.95f).translationY(Row.convertDpToPixels(1, getResources()))
                    .setDuration(65L).start();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            v.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(95L).start();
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
            moreButtonsLayout.setAlpha(0f);
            moreButtonsLayout.setTranslationY(Row.convertDpToPixels(8, getResources()));
            moreButtonsLayout.setVisibility(View.VISIBLE);
            moreButtonsLayout.animate().alpha(1f).translationY(0f).setDuration(140L).start();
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
