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

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.Log;
import android.widget.Toast;

import java.util.Timer;
import java.util.TimerTask;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.media.session.MediaButtonReceiver;

public class MusicService extends Service implements
        MediaPlayer.OnPreparedListener, MediaPlayer.OnErrorListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnSeekCompleteListener,
        AudioManager.OnAudioFocusChangeListener, SensorEventListener
{
    public static final String SERVICECMD = BuildConfig.APPLICATION_ID + ".musicservicecommand";
    public static final String CMDNAME = "command";
    public static final String CMDTOGGLEPAUSE = "togglepause";
    public static final String CMDSTOP = "stop";
    public static final String CMDPAUSE = "pause";
    public static final String CMDPLAY = "play";
    public static final String CMDPREVIOUS = "previous";
    public static final String CMDNEXT = "next";

    public static final String TOGGLEPAUSE_ACTION = BuildConfig.APPLICATION_ID + ".musicservicecommand.togglepause";
    public static final String PAUSE_ACTION       = BuildConfig.APPLICATION_ID + ".musicservicecommand.pause";
    public static final String PREVIOUS_ACTION    = BuildConfig.APPLICATION_ID + ".musicservicecommand.previous";
    public static final String NEXT_ACTION        = BuildConfig.APPLICATION_ID + ".musicservicecommand.next";
    public static final String EXTRA_FROM_WIDGET_FG = "from_widget_fg";

    public static final int SLEEP_OFF = 0;
    public static final int SLEEP_TIMED = 1;
    public static final int SLEEP_END_OF_TRACK = 2;
    public static final int SLEEP_END_OF_FOLDER = 3;
    private static final long SLEEP_FADE_DURATION_MS = 12_000L;

    public static final float MIN_PLAYBACK_SPEED = 0.5f;
    public static final float MAX_PLAYBACK_SPEED = 2.5f;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Parameters params;
    private MediaPlayer player;
    private PowerManager.WakeLock wakeLock;

    private MediaSessionCompat mediaSession;
    public static final String MediaSessionTag = "SMP_MediaSessionTag";

    private Rows rows;
    private final PlayQueueManager playQueue = new PlayQueueManager();
    private AudioEffectsController audioEffects;
    private RowSong activePlayingSong = null;

    // Pending seek from per-folder resume
    private long pendingSeekSongId = -1L;
    private int pendingSeekPosMs = 0;
    private boolean headsetReceiverRegistered = false;

    // Saved playback position restoration state (GitLab #137)
    private int savedSongPos;
    private int savedSongPosId;
    private long savedSongPosSongId;

    private boolean wasPlaying;
    private boolean changed;

    private long seekPosMsBug;

    private boolean foreground;
    private static final int NOTIFICATION_ID = 1;

    private boolean mainIsVisible;
    public void setMainIsVisible(boolean visible) { mainIsVisible = visible; }

    private final IBinder musicBind = new MusicBinder();

    private ComponentName remoteControlResponder;
    private boolean hasAudioFocus;
    private AudioManager audioManager;

    private IntentFilter noisyReceiverFilter = null;

    private PlayerState state;

    private Database database;

    private boolean seekFinished;

    private SensorManager sensorManager;
    private Sensor accelerometer;
    private long lastUpdate;
    private boolean enableShake;
    private static boolean enableRating;
    private int minRating = 1;
    private float shakeThreshold;
    private float playbackSpeed = 1.0f;
    private final long MIN_SHAKE_PERIOD = 1000L * 1000L * 1000L;
    private double accelLast;
    private double accelCurrent;
    private double accel;

    private Scrobble scrobble;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(newBase));
    }

    private final MediaSessionCompat.Callback mMediaSessionCallback = new MediaSessionCompat.Callback() {
        @Override
        public void onPlay() {
            super.onPlay();
            handleCommand(CMDPLAY);
        }

        @Override
        public void onPause() {
            super.onPause();
            handleCommand(CMDPAUSE);
        }

        @Override
        public void onStop() {
            super.onStop();
            handleCommand(CMDSTOP);
        }

        @Override
        public void onSkipToNext() {
            super.onSkipToNext();
            handleCommand(CMDNEXT);
        }

        @Override
        public void onSkipToPrevious() {
            super.onSkipToPrevious();
            handleCommand(CMDPREVIOUS);
        }

        @Override
        public void onSeekTo(long posMs) {
            super.onSeekTo(posMs);
            seekTo(posMs);
        }
    };

    private void initMediaSession() {
        if (mediaSession != null) {
            mediaSession.setActive(true);
            return;
        }
        ComponentName mediaButtonReceiver = new ComponentName(getApplicationContext(), MediaButtonReceiver.class);
        mediaSession = new MediaSessionCompat(getApplicationContext(), MediaSessionTag, mediaButtonReceiver, null);

        mediaSession.setCallback(mMediaSessionCallback);
        mediaSession.setFlags(MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS | MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS);

        Intent mediaButtonIntent = new Intent(Intent.ACTION_MEDIA_BUTTON);
        mediaButtonIntent.setClass(this, MediaButtonReceiver.class);
        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0,
                mediaButtonIntent, PendingIntent.FLAG_IMMUTABLE);
        mediaSession.setMediaButtonReceiver(pendingIntent);
        // Critical fix for GitLab #136 (wearables/Mi Band) and #121 (Bluetooth car head unit metadata)
        mediaSession.setActive(true);
    }

    private static final long MEDIA_SESSION_ACTIONS =
            PlaybackStateCompat.ACTION_PLAY
                    | PlaybackStateCompat.ACTION_PAUSE
                    | PlaybackStateCompat.ACTION_PLAY_PAUSE
                    | PlaybackStateCompat.ACTION_SKIP_TO_NEXT
                    | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                    | PlaybackStateCompat.ACTION_STOP
                    | PlaybackStateCompat.ACTION_SEEK_TO;

    private void updateMediaPlaybackState() {
        if (mediaSession == null)
            return;

        int playbackState;
        float speed = 0f;
        if (isInState(PlayerState.Started)) {
            playbackState = PlaybackStateCompat.STATE_PLAYING;
            speed = playbackSpeed;
        } else if (isInState(PlayerState.Preparing)) {
            playbackState = PlaybackStateCompat.STATE_BUFFERING;
            speed = playbackSpeed;
        } else if (isInState(PlayerState.Paused)) {
            playbackState = PlaybackStateCompat.STATE_PAUSED;
        } else {
            playbackState = PlaybackStateCompat.STATE_STOPPED;
        }

        long currPosMs = getCurrentPositionMs();
        PlaybackStateCompat.Builder stateBuilder =
                new PlaybackStateCompat.Builder()
                        .setActions(MEDIA_SESSION_ACTIONS)
                        .setState(playbackState, currPosMs, speed);
        mediaSession.setPlaybackState(stateBuilder.build());
    }

    private void updateMediaSessionMetadata() {
        if (mediaSession == null)
            return;

        RowSong rowSong = rows.getCurrSong();
        if (rowSong != null) {
            final long targetSongId = rowSong.getID();
            // Publish text metadata immediately so car radios / wearables never stay blank (#121, #136)
            mediaSession.setMetadata(rowSong.getMediaMetadata(getApplicationContext(), rowSong.getCachedAlbumBmp()));

            rowSong.getAlbumBmpAsync(getApplicationContext(), 0,
                    (rowSongId, imageNum, bitmap) -> mainHandler.post(() -> {
                        RowSong latest = rows != null ? rows.getCurrSong() : null;
                        if (mediaSession != null && latest != null && latest.getID() == targetSongId) {
                            mediaSession.setMetadata(latest.getMediaMetadata(getApplicationContext(), bitmap));
                            if (foreground && bitmap != null) {
                                startNotificationWithBitmap(latest, bitmap);
                            }
                            updateWidgets(bitmap);
                        }
                    }));
        }
    }

    private void updateWidgets(Bitmap coverOverride) {
        try {
            RowSong curr = rows != null ? rows.getCurrSong() : null;
            Bitmap bmp = coverOverride != null ? coverOverride : (curr != null ? curr.getCachedAlbumBmp() : null);
            SicMuWidgetProvider.updateAllWidgets(this, curr, playingLaunched(), bmp);
        } catch (Throwable ignored) {
        }
    }

    private void initHeadsetConnectReceiver() {
        if (headsetReceiverRegistered) return;
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_HEADSET_PLUG);
            filter.addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED);
            ContextCompat.registerReceiver(this, headsetConnectReceiver, filter, ContextCompat.RECEIVER_EXPORTED);
            headsetReceiverRegistered = true;
        } catch (Throwable t) {
            Log.w("MusicService", "Headset connect receiver unavailable: " + t.getMessage());
        }
    }

    private void unregisterHeadsetConnectReceiver() {
        if (headsetReceiverRegistered) {
            try {
                unregisterReceiver(headsetConnectReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            headsetReceiverRegistered = false;
        }
    }

    private final BroadcastReceiver headsetConnectReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || params == null || !params.getAutoPlayOnHeadset()) return;
            String action = intent.getAction();
            boolean connected = false;
            if (Intent.ACTION_HEADSET_PLUG.equals(action)) {
                if (isInitialStickyBroadcast()) return;
                connected = intent.getIntExtra("state", 0) == 1;
            } else if (BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED.equals(action)) {
                int btState = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1);
                connected = btState == BluetoothProfile.STATE_CONNECTED;
            }
            if (connected && !playingLaunched() && rows != null && rows.getCurrSong() != null) {
                handleCommand(CMDPLAY);
            }
        }
    };

    public PlayQueueManager getPlayQueue() { return playQueue; }
    public AudioEffectsController getAudioEffects() { return audioEffects; }
    public int getAudioSessionId() {
        try {
            return player != null ? player.getAudioSessionId() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private void initNoisyReceiver() {
        if (noisyReceiverFilter == null) {
            noisyReceiverFilter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
            ContextCompat.registerReceiver(this, noisyReceiver, noisyReceiverFilter, ContextCompat.RECEIVER_NOT_EXPORTED);
        }
    }

    private void unregisterNoisyReceiver() {
        if (noisyReceiverFilter != null) {
            try {
                unregisterReceiver(noisyReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            noisyReceiverFilter = null;
        }
    }

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            handleCommand(CMDPAUSE);
        }
    };

    public Rows getRows() { return rows; }

    public synchronized boolean getChanged() {
        boolean hasChanged = changed;
        changed = false;
        return hasChanged;
    }

    public synchronized void setChanged() {
        changed = true;
    }

    /*** SERVICE ***/

    @Override
    public void onCreate() {
        Log.d("MusicService", "onCreate()");
        super.onCreate();
        AppLocaleHelper.applyToApplication(getApplicationContext());
        createNotificationChannel();

        state = new PlayerState();

        changed = false;
        seekFinished = true;
        seekPosMsBug = -1;
        wasPlaying = false;

        player = null;
        remoteControlResponder = null;
        audioManager = null;
        hasAudioFocus = false;

        params = new ParametersImpl(this);
        audioEffects = new AudioEffectsController(this);
        database = new Database(getApplicationContext());
        database.cleanupSongsDB();
        rows = new Rows(getApplicationContext(), getContentResolver(), params, getResources(), database);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "souch.smp:MusicService");
        }

        synchronizeFailedRatings();
        restore();
        initHeadsetConnectReceiver();

        remoteControlResponder = new ComponentName(getPackageName(), MediaButtonIntentReceiver.class.getName());
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null) {
            try {
                @SuppressWarnings("deprecation")
                ComponentName responder = remoteControlResponder;
                audioManager.registerMediaButtonEventReceiver(responder);
            } catch (Exception ignored) {
            }
        }
        foreground = false;
        mainIsVisible = false;

        scrobble = new Scrobble(rows, params, getApplicationContext());
    }

    public Database getDatabase() {
        return database;
    }

    public class MusicBinder extends Binder {
        MusicService getService() {
            return MusicService.this;
        }
    }

    @Override
    public IBinder onBind(Intent arg0) {
        return musicBind;
    }

    @Override
    public void onDestroy() {
        Log.d("MusicService", "onDestroy");
        saveCurrentPlaybackPosition();
        save();
        rows.save();
        stopSleepTimer();
        unregisterHeadsetConnectReceiver();
        releaseAudio();

        if (!params.getMediaButtonStartAppShake() && audioManager != null && remoteControlResponder != null) {
            try {
                @SuppressWarnings("deprecation")
                ComponentName responder = remoteControlResponder;
                audioManager.unregisterMediaButtonEventReceiver(responder);
            } catch (Exception ignored) {
            }
        }
        super.onDestroy();
    }

    public void saveCurrentPlaybackPosition() {
        if (player == null) {
            return;
        }
        int curState = state.getState();
        if (curState == PlayerState.Started || curState == PlayerState.Paused || curState == PlayerState.Prepared) {
            try {
                int pos = player.getCurrentPosition();
                int dur = player.getDuration();
                RowSong curr = activePlayingSong != null ? activePlayingSong : (rows != null ? rows.getCurrSong() : null);
                if (pos > 0 && dur > 0) {
                    if (params.getSaveSongPos()) {
                        params.setSongPos(pos);
                        params.setSongPosId(dur);
                        params.setSongPosSongId(curr != null ? curr.getID() : -1L);
                    }
                    if (params.getSaveFolderPos() && curr != null) {
                        int savePos = (dur > 5000 && pos >= dur - 2000) ? 0 : pos;
                        LibraryStateStore.saveFolderCheckpoint(this, curr.getParentFolderPath(), curr.getID(), savePos);
                    }
                }
            } catch (IllegalStateException ignored) {
            }
        }
    }

    private void setPlayerVolume(float vol) {
        if (player != null) {
            try {
                float clamped = Math.max(0f, Math.min(1f, vol));
                player.setVolume(clamped, clamped);
            } catch (IllegalStateException ignored) {
            }
        }
    }

    /*** PLAYER ***/

    private MediaPlayer getPlayer() {
        seekPosMsBug = -1;

        if (!hasAudioFocus && audioManager != null) {
            @SuppressWarnings("deprecation")
            int result = audioManager.requestAudioFocus(this, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN);

            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                hasAudioFocus = true;
            } else {
                mainHandler.post(() -> Toast.makeText(MusicService.this,
                        getString(R.string.focus_error), Toast.LENGTH_LONG).show());
            }
        }

        if (player == null) {
            Log.d("MusicService", "create player");

            initMediaSession();
            initNoisyReceiver();

            player = new MediaPlayer();
            @SuppressWarnings("deprecation")
            int streamType = AudioManager.STREAM_MUSIC;
            player.setAudioStreamType(streamType);
            player.setOnPreparedListener(this);
            player.setOnCompletionListener(this);
            player.setOnErrorListener(this);
            player.setOnSeekCompleteListener(this);
            if (audioEffects != null) {
                audioEffects.attachToSession(player.getAudioSessionId());
            }

            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire(12 * 60 * 60 * 1000L); // 12h safety cap
            }
        } else if (mediaSession != null && !mediaSession.isActive()) {
            mediaSession.setActive(true);
        }
        return player;
    }

    private void releaseAudio() {
        Log.d("MusicService", "releaseAudio");

        saveCurrentPlaybackPosition();

        state.setState(PlayerState.Nope);
        seekFinished = true;
        setChanged();
        wasPlaying = false;

        cancelTrackLooperRewinder();

        if (scrobble != null) {
            scrobble.send(Scrobble.SCROBBLE_COMPLETE);
        }

        if (audioEffects != null) {
            audioEffects.release();
        }
        if (player != null) {
            try {
                if (player.isPlaying()) {
                    player.stop();
                }
            } catch (IllegalStateException ignored) {
            }
            try {
                player.release();
            } catch (Exception ignored) {
            }
            player = null;
        }
        activePlayingSong = null;
        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (Exception ignored) {
            }
        }

        if (hasAudioFocus && audioManager != null) {
            @SuppressWarnings("deprecation")
            int ignoredRes = audioManager.abandonAudioFocus(this);
            hasAudioFocus = false;
        }

        synchronizeFailedRatings();
        stopSensor();
        stopNotification();

        if (mediaSession != null) {
            try {
                updateMediaPlaybackState();
                mediaSession.setActive(false);
                mediaSession.release();
            } catch (Exception ignored) {
            }
            mediaSession = null;
        }

        unregisterNoisyReceiver();
        updateWidgets(null);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        boolean fromWidgetFg = intent != null && intent.getBooleanExtra(EXTRA_FROM_WIDGET_FG, false);
        if (fromWidgetFg && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !foreground) {
            if (rows != null && rows.getCurrSong() != null) {
                startNotification();
            } else {
                NotificationCompat.Builder b = new NotificationCompat.Builder(this, channel_id)
                        .setContentTitle(getString(R.string.app_name))
                        .setSmallIcon(R.drawable.ic_stat_music_note);
                try {
                    startForeground(NOTIFICATION_ID, b.build());
                    foreground = true;
                } catch (Exception ignored) {
                }
            }
        }

        handleCommand(intent);
        if (mediaSession != null && intent != null) {
            MediaButtonReceiver.handleIntent(mediaSession, intent);
        }

        if (!mainIsVisible && !foreground && changed && playingLaunched()) {
            startNotification();
        }
        if (fromWidgetFg && !playingLaunched() && foreground) {
            stopNotification();
        }

        return START_NOT_STICKY;
    }

    private void handleCommand(Intent intent) {
        if (intent == null)
            return;

        String action = intent.getAction();
        String cmd = intent.getStringExtra(CMDNAME);
        Log.d("MusicService", "handleCommand: " + action + " / " + cmd);
        if (NEXT_ACTION.equals(action))
            cmd = CMDNEXT;
        else if (PREVIOUS_ACTION.equals(action))
            cmd = CMDPREVIOUS;
        else if (TOGGLEPAUSE_ACTION.equals(action))
            cmd = CMDTOGGLEPAUSE;
        else if (PAUSE_ACTION.equals(action))
            cmd = CMDPAUSE;
        handleCommand(cmd);
    }

    private void handleCommand(String cmd) {
        if (cmd == null) return;
        if (CMDNEXT.equals(cmd)) {
            playNext();
            setChanged();
        } else if (CMDPREVIOUS.equals(cmd)) {
            playPrev();
            setChanged();
        } else if (CMDTOGGLEPAUSE.equals(cmd)) {
            if (isInState(PlayerState.Started)) {
                pause();
            } else if (isInState(PlayerState.Paused)) {
                start();
            } else {
                playSong();
            }
            setChanged();
        } else if (CMDSTOP.equals(cmd) || CMDPAUSE.equals(cmd)) {
            if (isInState(PlayerState.Started)) {
                pause();
                setChanged();
            }
        } else if (CMDPLAY.equals(cmd)) {
            if (isInState(PlayerState.Paused)) {
                start();
            } else if (!isInState(PlayerState.Started) && !isInState(PlayerState.Preparing)) {
                playSong();
            }
            setChanged();
        }
    }

    @Override
    public void onAudioFocusChange(int focusChange) {
        switch (focusChange) {
            case AudioManager.AUDIOFOCUS_GAIN:
                if (wasPlaying && isInState(PlayerState.Paused)) {
                    start();
                    setChanged();
                }
                wasPlaying = false;
                break;

            case AudioManager.AUDIOFOCUS_LOSS:
                releaseAudio();
                break;

            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
            case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK:
                if (player != null && isPlaying()) {
                    pause();
                    wasPlaying = true;
                    setChanged();
                } else {
                    wasPlaying = false;
                    stopSensor();
                }
                break;
        }
    }

    private int seekPosNbLoop;
    private final int seekPosMaxLoop = 15;
    private Timer trackLooperTimer = null;

    @Override
    public void onSeekComplete(MediaPlayer mp) {
        if (seekPosMsBug != -1) {
            seekPosNbLoop = seekPosMaxLoop;
            final Timer seekPosTimer = new Timer();
            seekPosTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    if (seekPosNbLoop-- <= 0 || getCurrentPositionMs() >= seekPosMsBug) {
                        seekFinished = true;
                        seekPosMsBug = -1;
                        seekPosTimer.cancel();
                    }
                }
            }, 300);
        } else {
            seekFinished = true;
        }

        startTrackLooperRewinder();
        updateMediaPlaybackState();
    }

    public void playSongAtPosition(RowSong song, int posMs) {
        if (song == null || rows == null) return;
        saveCurrentPlaybackPosition();
        rows.selectSong(song);
        pendingSeekSongId = song.getID();
        pendingSeekPosMs = Math.max(0, posMs);
        playSong();
    }

    public boolean resumeFolderFromCheckpoint(String folderPath) {
        if (rows == null || folderPath == null || folderPath.isEmpty()) return false;
        LibraryStateStore.FolderCheckpoint cp = LibraryStateStore.getFolderCheckpoint(this, folderPath);
        if (cp != null) {
            RowSong saved = rows.findSongById(cp.songId);
            if (saved != null) {
                playSongAtPosition(saved, cp.positionMs);
                return true;
            }
        }
        RowSong first = rows.findFirstSongInFolder(folderPath);
        if (first != null) {
            playSongAtPosition(first, 0);
            return true;
        }
        return false;
    }

    public void playSong() {
        RowSong rowSong = rows.getCurrSong();
        if (rowSong == null)
            return;

        if (activePlayingSong != null && activePlayingSong.getID() != rowSong.getID()) {
            saveCurrentPlaybackPosition();
        }
        activePlayingSong = rowSong;

        rows.save();
        startSensor();
        disableTrackLooper();

        MediaPlayer mp = getPlayer();
        mp.reset();
        setPlayerVolume(1.0f);
        state.setState(PlayerState.Idle);

        try {
            mp.setDataSource(getApplicationContext(), rowSong.getExternalContentUri());
        } catch (Exception e) {
            Log.e("MusicService", "Error setting data source", e);
            state.setState(PlayerState.Error);
            setChanged();
            updateMediaPlaybackState();
            mainHandler.post(() -> Toast.makeText(MusicService.this,
                    getString(R.string.playback_error), Toast.LENGTH_SHORT).show());
            return;
        }
        state.setState(PlayerState.Initialized);
        try {
            mp.prepareAsync();
            state.setState(PlayerState.Preparing);
        } catch (Exception e) {
            Log.e("MusicService", "Error prepareAsync", e);
            state.setState(PlayerState.Error);
            setChanged();
            return;
        }

        updateMediaPlaybackState();
        updateMediaSessionMetadata();
        if (foreground)
            startNotification();
        updateWidgets(null);

        synchronizeFailedRatings();
    }

    private void synchronizeFailedRatings() {
        rows.synchronizeFailedRatings();
    }

    @Override
    public void onCompletion(MediaPlayer mp) {
        if (state.compare(PlayerState.Error | PlayerState.Nope | PlayerState.Idle)) {
            return;
        }
        state.setState(PlayerState.PlaybackCompleted);
        setChanged();

        synchronizeFailedRatings();

        if (sleepMode == SLEEP_END_OF_TRACK ||
                (sleepMode == SLEEP_END_OF_FOLDER && rows.currPosIsLastSongInGroup())) {
            if (params.getSaveFolderPos() && activePlayingSong != null) {
                LibraryStateStore.saveFolderCheckpoint(this, activePlayingSong.getParentFolderPath(),
                        activePlayingSong.getID(), 0);
            }
            stopSleepTimer();
            state.setState(PlayerState.Stopped);
            setChanged();
            updateMediaPlaybackState();
            if (foreground)
                startNotification();
            updateWidgets(null);
            return;
        }

        if (rows.getRepeatMode() == RepeatMode.REPEAT_ONE) {
            playSame();
        } else if (rows.getRepeatMode() == RepeatMode.STOP_AT_END_OF_TRACK ||
                (rows.getRepeatMode() == RepeatMode.REPEAT_NOT && rows.currPosIsLastSongInGroup())) {
            state.setState(PlayerState.Stopped);
            setChanged();
            updateMediaPlaybackState();
            if (foreground)
                startNotification();
            updateWidgets(null);
        } else {
            playNext();
        }
    }

    @Override
    public boolean onError(MediaPlayer mp, int what, int extra) {
        // Return true so Android does NOT cascade into onCompletion() and silently skip songs (GitLab #145)
        Log.e("MusicService", "MediaPlayer error what=" + what + " extra=" + extra);
        state.setState(PlayerState.Error);
        seekFinished = true;
        cancelTrackLooperRewinder();
        setChanged();
        updateMediaPlaybackState();
        mainHandler.post(() -> Toast.makeText(MusicService.this,
                getString(R.string.playback_error), Toast.LENGTH_SHORT).show());
        return true;
    }

    @Override
    public void onPrepared(MediaPlayer mp) {
        RowSong currSong = rows.getCurrSong();
        int mpDuration = mp.getDuration();
        if (pendingSeekSongId > 0 && currSong != null && pendingSeekSongId == currSong.getID()) {
            if (pendingSeekPosMs > 0 && mpDuration > 0 && pendingSeekPosMs < mpDuration) {
                mp.seekTo(pendingSeekPosMs);
            }
            pendingSeekSongId = -1L;
            pendingSeekPosMs = 0;
        } else {
            boolean songMatches = (savedSongPosSongId > 0 && currSong != null && savedSongPosSongId == currSong.getID())
                    || (savedSongPosSongId <= 0 && savedSongPosId > 0 && Math.abs(savedSongPosId - mpDuration) < 2000);
            if (savedSongPos > 0 && songMatches && mpDuration > 0 && savedSongPos < mpDuration) {
                mp.seekTo(savedSongPos);
            }
        }
        params.setSongPos(0);
        params.setSongPosId(0);
        params.setSongPosSongId(-1L);
        savedSongPos = 0;
        savedSongPosId = 0;
        savedSongPosSongId = -1L;

        if (audioEffects != null) {
            audioEffects.attachToSession(mp.getAudioSessionId());
        }
        setPlayerVolume(1.0f);

        // Start first, then apply non-1.0 playback speed safely (avoids Android 15/16 MP3 codec error)
        mp.start();
        if (Math.abs(playbackSpeed - 1.0f) > 0.01f) {
            applyPlaybackSpeed(playbackSpeed);
        }
        state.setState(PlayerState.Started);
        if (currSong != null) {
            LibraryStateStore.recordPlayedSong(this, currSong.getID());
        }
        setChanged();

        updateMediaPlaybackState();
        updateMediaSessionMetadata();
        if (foreground)
            startNotification();
        updateWidgets(null);

        scrobble.send(Scrobble.SCROBBLE_COMPLETE);
        scrobble.send(Scrobble.SCROBBLE_START);
    }

    private boolean applyPlaybackSpeed(float speed) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && player != null) {
            try {
                PlaybackParams playbackParams = player.getPlaybackParams();
                playbackParams.setSpeed(speed);
                player.setPlaybackParams(playbackParams);
                return true;
            } catch (Exception e) {
                Log.e("MusicService", "setPlaybackParams failed: " + e.getMessage());
                return false;
            }
        }
        return false;
    }

    /*** PLAY ACTION ***/

    public long getCurrentPositionMs() {
        if (player == null || state.compare(PlayerState.Nope | PlayerState.Idle | PlayerState.Error | PlayerState.Initialized | PlayerState.Preparing))
            return 0;
        try {
            return Math.max(0, player.getCurrentPosition());
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public int getDurationMs() {
        if (player == null || state.compare(PlayerState.Nope | PlayerState.Idle | PlayerState.Error | PlayerState.Initialized | PlayerState.Preparing))
            return 0;
        try {
            return Math.max(0, player.getDuration());
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    public void seekTo(long posMs) {
        if (player == null)
            return;
        if (!state.compare(PlayerState.Prepared | PlayerState.Started | PlayerState.Paused | PlayerState.PlaybackCompleted))
            return;

        seekFinished = false;
        long gotoPosMs = Math.max(0, posMs);

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.HONEYCOMB)
            seekPosMsBug = gotoPosMs;

        try {
            player.seekTo((int) gotoPosMs);
        } catch (IllegalStateException e) {
            seekFinished = true;
        }
    }

    public boolean getSeekFinished() {
        return seekFinished;
    }

    private boolean trackLooperEnabled = false;
    private long trackLooperAPosMs;
    private long trackLooperBPosMs;

    public boolean enableTrackLooper(long aPosMs, long bPosMs) {
        if (bPosMs <= aPosMs + 250) {
            return false;
        }
        trackLooperAPosMs = aPosMs;
        trackLooperBPosMs = bPosMs;
        trackLooperEnabled = true;
        seekTo(trackLooperAPosMs);
        return true;
    }

    public void disableTrackLooper() {
        trackLooperEnabled = false;
        cancelTrackLooperRewinder();
    }

    public void startTrackLooperRewinder() {
        if (!trackLooperEnabled) return;
        long diffMs = trackLooperBPosMs - getCurrentPositionMs();
        if (diffMs <= 50) {
            mainHandler.post(() -> {
                if (trackLooperEnabled) {
                    seekTo(trackLooperAPosMs);
                }
            });
        } else {
            cancelTrackLooperRewinder();
            trackLooperTimer = new Timer();
            trackLooperTimer.schedule(new TimerTask() {
                @Override
                public void run() {
                    mainHandler.post(() -> {
                        if (trackLooperEnabled && isInState(PlayerState.Started)) {
                            seekTo(trackLooperAPosMs);
                        }
                    });
                }
            }, diffMs);
        }
    }

    public void cancelTrackLooperRewinder() {
        if (trackLooperTimer != null) {
            trackLooperTimer.cancel();
            trackLooperTimer = null;
        }
    }

    // unpause
    public void start() {
        MediaPlayer mp = getPlayer();
        try {
            setPlayerVolume(1.0f);
            // Start BEFORE applying non-1.0 speed so Android 15/16 MP3 resume works cleanly (GitLab #145)
            mp.start();
            if (Math.abs(playbackSpeed - 1.0f) > 0.01f) {
                applyPlaybackSpeed(playbackSpeed);
            }
            state.setState(PlayerState.Started);
        } catch (IllegalStateException e) {
            Log.e("MusicService", "start() failed, falling back to playSong()", e);
            playSong();
            return;
        }
        startSensor();
        scrobble.send(Scrobble.SCROBBLE_RESUME);
        startTrackLooperRewinder();

        updateMediaPlaybackState();
        updateMediaSessionMetadata();
        if (foreground)
            startNotification();
        updateWidgets(null);
    }

    public void pause() {
        if (player == null)
            return;

        try {
            if (player.isPlaying()) {
                player.pause();
            }
        } catch (IllegalStateException ignored) {
        }
        state.setState(PlayerState.Paused);
        stopSensor();
        scrobble.send(Scrobble.SCROBBLE_PAUSE);
        cancelTrackLooperRewinder();

        saveCurrentPlaybackPosition();

        updateMediaPlaybackState();
        updateMediaSessionMetadata();
        if (foreground)
            startNotification();
        updateWidgets(null);
    }

    public void playPrev() {
        if (params.getShuffle())
            rows.moveToRandomSongBack();
        else
            rows.moveToPrevSong();
        playSong();
    }

    public void playNext() {
        // Consume Play Next / Up Next queue first
        Long queuedId = playQueue.pollNextSongId();
        while (queuedId != null) {
            if (rows.selectSongById(queuedId)) {
                playSong();
                return;
            }
            queuedId = playQueue.pollNextSongId();
        }

        if (params.getShuffle())
            rows.moveToRandomSong();
        else
            rows.moveToNextSong();
        playSong();
    }

    public void playPrevGroup() {
        if (params.getShuffle())
            rows.moveToRandomSongBack();
        else
            rows.moveToPrevGroup();
        playSong();
    }

    public void playNextGroup() {
        if (params.getShuffle())
            rows.moveToRandomSong();
        else
            rows.moveToNextGroup();
        playSong();
    }

    public void playSame() {
        playSong();
    }

    /*** STATE ***/

    public boolean isInState(int states) {
        return state.compare(states);
    }

    public boolean playingLaunched() {
        final int states = PlayerState.Initialized |
                PlayerState.Idle |
                PlayerState.PlaybackCompleted |
                PlayerState.Prepared |
                PlayerState.Preparing |
                PlayerState.Started;
        return state.compare(states);
    }

    public boolean playingStopped() {
        final int states = PlayerState.Nope |
                PlayerState.Error |
                PlayerState.Stopped |
                PlayerState.End;
        return state.compare(states);
    }

    public boolean playingPaused() {
        return state.compare(PlayerState.Paused);
    }

    public boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    /*** NOTIFICATION ***/

    public void startNotification() {
        RowSong rowSong = rows.getCurrSong();
        if (rowSong == null)
            return;
        startNotificationWithBitmap(rowSong, rowSong.getCachedAlbumBmp());
    }

    private void startNotificationWithBitmap(RowSong rowSong, Bitmap coverBmp) {
        if (rowSong == null)
            return;

        Intent openApp = new Intent(this, Main.class);
        openApp.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, channel_id);
        builder.setContentTitle(rowSong.getTitle())
                .setContentText(rowSong.getArtist())
                .setSubText(rowSong.getAlbum())
                .setSmallIcon(R.drawable.ic_stat_music_note)
                .setContentIntent(PendingIntent.getActivity(this, 0, openApp,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE))
                .setDeleteIntent(MediaButtonReceiver.buildMediaButtonPendingIntent(getApplicationContext(),
                        PlaybackStateCompat.ACTION_STOP))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);

        if (coverBmp != null) {
            builder.setLargeIcon(coverBmp);
        }

        if (playingLaunched()) {
            builder.addAction(new NotificationCompat.Action(R.drawable.ic_notif_pause,
                    getString(R.string.action_pause),
                    MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_PLAY_PAUSE)));
        } else {
            builder.addAction(new NotificationCompat.Action(R.drawable.ic_notif_play_arrow,
                    getString(R.string.action_play),
                    MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_PLAY_PAUSE)));
        }
        builder.addAction(new NotificationCompat.Action(R.drawable.ic_notif_skip_previous,
                getString(R.string.action_prev),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS)));
        builder.addAction(new NotificationCompat.Action(R.drawable.ic_notif_skip_next,
                getString(R.string.action_next),
                MediaButtonReceiver.buildMediaButtonPendingIntent(this, PlaybackStateCompat.ACTION_SKIP_TO_NEXT)));

        if (mediaSession != null) {
            builder.setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                    .setShowActionsInCompactView(0, 1, 2)
                    .setMediaSession(mediaSession.getSessionToken()));
        }

        Notification notification = builder.build();
        try {
            foreground = true;
            startForeground(NOTIFICATION_ID, notification);
        } catch (Exception e) {
            // Guards Android 12+ ForegroundServiceStartNotAllowedException
            Log.w("MusicService", "startForeground failed: " + e.getMessage());
            foreground = false;
        }
    }

    public void stopNotification() {
        if (foreground) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE);
                } else {
                    @SuppressWarnings("deprecation")
                    boolean remove = true;
                    stopForeground(remove);
                }
            } catch (Exception ignored) {
            }
        }
        foreground = false;
    }

    public static final String channel_id = "smp_channelid";

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            CharSequence name = getString(R.string.notification_channel_name);
            String description = getString(R.string.notification_channel_desc);
            int importance = NotificationManager.IMPORTANCE_LOW;
            NotificationChannel mChannel = new NotificationChannel(channel_id, name, importance);
            mChannel.setDescription(description);
            mChannel.setShowBadge(false);
            NotificationManagerCompat.from(this).createNotificationChannel(mChannel);
        }
    }

    /*** PREFERENCES ***/

    private void restore() {
        enableShake = params.getEnableShake();
        shakeThreshold = params.getShakeThreshold() / 10f;
        if (params.getSaveSongPos()) {
            savedSongPos = params.getSongPos();
            savedSongPosId = params.getSongPosId();
            savedSongPosSongId = params.getSongPosSongId();
        } else {
            savedSongPos = -1;
            savedSongPosId = -1;
            savedSongPosSongId = -1L;
        }
        enableRating = params.getEnableRating();
        minRating = params.getMinRating();
    }

    private void save() {
        params.setEnableShake(enableShake);
    }

    /*** SENSORS ***/

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            getAccelerometer(event);
        }
    }

    private void getAccelerometer(SensorEvent event) {
        float[] values = event.values;
        float x = values[0];
        float y = values[1];
        float z = values[2];

        accelLast = accelCurrent;
        accelCurrent = Math.sqrt((double) (x * x + y * y + z * z));
        double delta = accelCurrent - accelLast;
        accel = accel * 0.9f + delta;

        if (accel > shakeThreshold) {
            final long actualTime = event.timestamp;
            if (actualTime - lastUpdate < MIN_SHAKE_PERIOD) {
                return;
            }
            lastUpdate = actualTime;

            if (playingLaunched()) {
                playNext();
                setChanged();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    public void setEnableShake(boolean shake) {
        enableShake = shake;
        if (enableShake)
            startSensor();
        else
            stopSensor();
        params.setEnableShake(enableShake);
    }

    public boolean getEnableShake() { return enableShake; }

    public static boolean getEnableRating() {
        return enableRating;
    }

    public void setEnableRating(boolean rating) {
        enableRating = rating;
        setChanged();
        params.setEnableRating(enableRating);
    }

    public int getMinRating() { return minRating; }

    public void setMinRating(int rating) {
        minRating = rating;
        params.setMinRating(minRating);
        setChanged();
    }

    public void setShakeThreshold(float threshold) {
        shakeThreshold = threshold / 10f;
    }

    public void setPlaybackSpeed(float targetSpeed) {
        float clamped = Math.max(MIN_PLAYBACK_SPEED, Math.min(MAX_PLAYBACK_SPEED, targetSpeed));
        playbackSpeed = Math.round(clamped * 100f) / 100f;
        updateMediaPlaybackState();
        if (player != null && isInState(PlayerState.Started)) {
            applyPlaybackSpeed(playbackSpeed);
        }
    }

    public void changePlaybackSpeed(float step) {
        float next = Math.round((playbackSpeed + step) * 10f) / 10f;
        setPlaybackSpeed(next);
    }

    public float getPlaybackSpeed() {
        return playbackSpeed;
    }

    private void startSensor() {
        if (enableShake && sensorManager == null) {
            accelLast = SensorManager.GRAVITY_EARTH;
            accel = 0.00f;
            accelCurrent = SensorManager.GRAVITY_EARTH;
            sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
            if (sensorManager != null) {
                accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
                if (accelerometer != null) {
                    sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
                    lastUpdate = 0;
                }
            }
        }
    }

    private void stopSensor() {
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
            sensorManager = null;
            accelerometer = null;
        }
    }

    private Timer sleepTimer = null;
    private long sleepTimerScheduleMs = 0;
    private int sleepMode = SLEEP_OFF;

    public long getSleepTimerScheduleMs() {
        return sleepTimerScheduleMs;
    }

    public int getSleepMode() {
        return sleepMode;
    }

    public long getSleepRemainingMs() {
        if (sleepMode != SLEEP_TIMED || sleepTimerScheduleMs <= 0) return 0L;
        return Math.max(0L, sleepTimerScheduleMs - System.currentTimeMillis());
    }

    public void startSleepEndOfTrack() {
        stopSleepTimer();
        sleepMode = SLEEP_END_OF_TRACK;
        setChanged();
    }

    public void startSleepEndOfFolder() {
        stopSleepTimer();
        sleepMode = SLEEP_END_OF_FOLDER;
        setChanged();
    }

    public void startSleepTimer(int delayMinutes) {
        if (delayMinutes <= 0)
            return;

        stopSleepTimer();
        final long delayMillis = (long) delayMinutes * 60_000L;
        sleepMode = SLEEP_TIMED;
        sleepTimerScheduleMs = System.currentTimeMillis() + delayMillis;
        long fadeStartDelay = Math.max(0L, delayMillis - SLEEP_FADE_DURATION_MS);

        sleepTimer = new Timer();
        sleepTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                mainHandler.post(() -> {
                    if (sleepMode != SLEEP_TIMED) {
                        stopSleepTimer();
                        return;
                    }
                    long remaining = sleepTimerScheduleMs - System.currentTimeMillis();
                    if (remaining <= 0L) {
                        pause();
                        setPlayerVolume(1.0f);
                        stopSleepTimer();
                        setChanged();
                    } else if (remaining <= SLEEP_FADE_DURATION_MS) {
                        float ratio = Math.max(0.05f, (float) remaining / (float) SLEEP_FADE_DURATION_MS);
                        setPlayerVolume(ratio);
                    }
                });
            }
        }, fadeStartDelay, 400L);
        setChanged();
    }

    public void stopSleepTimer() {
        if (sleepTimer != null) {
            sleepTimer.cancel();
            sleepTimer = null;
        }
        sleepTimerScheduleMs = 0;
        sleepMode = SLEEP_OFF;
        setPlayerVolume(1.0f);
    }
}
