package com.joomusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.audiofx.Visualizer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.WindowManager;

import org.json.JSONArray;
import org.json.JSONException;

public class PlaybackService extends Service {
    public static final String ACTION_PLAY_URI = "com.joomusic.app.PLAY_URI";
    public static final String ACTION_TOGGLE = "com.joomusic.app.TOGGLE";
    public static final String ACTION_PAUSE = "com.joomusic.app.PAUSE";
    public static final String ACTION_RESUME = "com.joomusic.app.RESUME";
    public static final String ACTION_SEEK = "com.joomusic.app.SEEK";
    public static final String ACTION_STATE_CHANGED = "com.joomusic.app.STATE_CHANGED";
    private static final String ACTION_STOP = "com.joomusic.app.STOP";
    private static final String ACTION_NEXT = "com.joomusic.app.NEXT";
    private static final String ACTION_PREVIOUS = "com.joomusic.app.PREVIOUS";
    public static final String EXTRA_URI = "audio_uri";
    public static final String EXTRA_TITLE = "audio_title";
    public static final String EXTRA_ARTWORK_PATH = "artwork_path";
    public static final String EXTRA_PLAYING = "playing";
    public static final String EXTRA_POSITION = "position";
    public static final String EXTRA_DURATION = "duration";
    private static final String CHANNEL_ID = "joo_music_playback";
    private static final int NOTIFICATION_ID = 41;
    private static final String PREFS = "joo_music";
    private static final String KEY_TRACKS = "tracks";
    private static final String KEY_URI = "current_uri";
    private static final String KEY_TITLE = "current_title";
    private static final String KEY_ART_PATH = "current_art_path";
    private static final String KEY_PLAYING = "playing";
    private static final String TAG = "JooMusic";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Runnable progressTicker = new Runnable() {
        @Override public void run() {
            if (player == null || !player.isPlaying()) return;
            publishState(true, false);
            mainHandler.postDelayed(this, 500);
        }
    };
    private MediaPlayer player;
    private Visualizer visualizer;
    private MediaSession mediaSession;
    private WindowManager windowManager;
    private SpectrumView spectrumView;
    private String currentTitle = "Joo Music";
    private String currentArtworkPath;

    @Override
    public void onCreate() {
        super.onCreate();
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentTitle = prefs.getString(KEY_TITLE, currentTitle);
        currentArtworkPath = prefs.getString(KEY_ART_PATH, null);
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        mediaSession = new MediaSession(this, "JooMusic");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resumeOrLoad(); }
            @Override public void onPause() { pausePlayback(); }
            @Override public void onStop() { stopSelf(); }
            @Override public void onSkipToNext() { playRelative(1); }
            @Override public void onSkipToPrevious() { playRelative(-1); }
        });
        mediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_TOGGLE.equals(action)) {
            if (player != null && player.isPlaying()) pausePlayback();
            else resumeOrLoad(intent);
        } else if (ACTION_PAUSE.equals(action)) {
            pausePlayback();
        } else if (ACTION_RESUME.equals(action)) {
            resumeOrLoad(intent);
        } else if (ACTION_SEEK.equals(action)) {
            if (player != null) {
                int target = Math.max(0, intent.getIntExtra(EXTRA_POSITION, 0));
                player.seekTo(target);
                publishState(player.isPlaying(), false);
            }
        } else if (ACTION_NEXT.equals(action)) {
            playRelative(1);
        } else if (ACTION_PREVIOUS.equals(action)) {
            playRelative(-1);
        } else if (ACTION_STOP.equals(action)) {
            stopSelf();
        } else if (ACTION_PLAY_URI.equals(action)) {
            startForegroundCompat(buildNotification(false));
            playUri(intent.getStringExtra(EXTRA_URI), intent.getStringExtra(EXTRA_TITLE),
                    intent.getStringExtra(EXTRA_ARTWORK_PATH));
        }
        return START_NOT_STICKY;
    }

    private void playUri(String uri, String title, String artworkPath) {
        releasePlayer();
        currentTitle = title == null ? "Joo Music" : title;
        currentArtworkPath = artworkPath;
        if (uri == null) {
            stopSelf();
            return;
        }
        saveState(uri, currentTitle, currentArtworkPath, false);
        publishState(false, false);
        try {
            MediaPlayer next = new MediaPlayer();
            next.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            next.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build());
            next.setOnPreparedListener(prepared -> {
                prepared.start();
                startVisualizer(prepared.getAudioSessionId());
                showSpectrum();
                updateMediaSession(true);
                updateNotification(true);
                publishState(true, true);
                mainHandler.removeCallbacks(progressTicker);
                mainHandler.post(progressTicker);
            });
            next.setOnCompletionListener(completed -> {
                if (!playRelative(1)) {
                    pausePlayback();
                    stopForeground(STOP_FOREGROUND_REMOVE);
                    stopSelf();
                }
            });
            next.setOnErrorListener((mp, what, extra) -> {
                Log.e(TAG, "Unable to play selected audio. what=" + what + ", extra=" + extra);
                stopSelf();
                return true;
            });
            next.setDataSource(this, Uri.parse(uri));
            player = next;
            next.prepareAsync();
            updateMediaSession(false);
            updateNotification(false);
        } catch (Exception error) {
            Log.e(TAG, "Unable to open selected audio.", error);
            stopSelf();
        }
    }

    private void startVisualizer(int audioSessionId) {
        releaseVisualizer();
        try {
            visualizer = new Visualizer(audioSessionId);
            int[] range = Visualizer.getCaptureSizeRange();
            visualizer.setCaptureSize(range[1]);
            visualizer.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override public void onWaveFormDataCapture(Visualizer effect, byte[] waveform,
                                                             int samplingRate) { }

                @Override public void onFftDataCapture(Visualizer effect, byte[] fft,
                                                       int samplingRate) {
                    float[] levels = analyzeFft(fft, 20);
                    mainHandler.post(() -> {
                        if (spectrumView != null) spectrumView.setLevels(levels);
                    });
                }
            }, Visualizer.getMaxCaptureRate() / 2, false, true);
            visualizer.setEnabled(true);
        } catch (Exception error) {
            Log.e(TAG, "Unable to analyze playback audio.", error);
            releaseVisualizer();
        }
    }

    private float[] analyzeFft(byte[] fft, int count) {
        float[] levels = new float[count];
        int bins = fft.length / 2;
        for (int i = 0; i < count; i++) {
            int bin = Math.min(bins - 1, Math.max(1,
                    (int) (Math.pow(bins - 1, (i + 1.0) / count) - 1)));
            int real = fft[bin * 2];
            int imaginary = fft[bin * 2 + 1];
            float magnitude = (float) Math.sqrt(real * real + imaginary * imaginary);
            levels[i] = Math.min(1f, magnitude / 52f);
        }
        return levels;
    }

    private void showSpectrum() {
        if (!Settings.canDrawOverlays(this) || spectrumView != null) return;
        spectrumView = new SpectrumView(this);
        int width = dp(142);
        int height = dp(28);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(4);
        try {
            windowManager.addView(spectrumView, params);
        } catch (RuntimeException error) {
            Log.e(TAG, "Unable to display spectrum overlay.", error);
            spectrumView = null;
        }
    }

    private void hideSpectrum() {
        if (spectrumView == null) return;
        try {
            windowManager.removeView(spectrumView);
        } catch (RuntimeException error) {
            Log.w(TAG, "Spectrum overlay was already removed.", error);
        }
        spectrumView = null;
    }

    private void pausePlayback() {
        if (player != null && player.isPlaying()) {
            player.pause();
            mainHandler.removeCallbacks(progressTicker);
            if (visualizer != null) visualizer.setEnabled(false);
            hideSpectrum();
            updateMediaSession(false);
            updateNotification(false);
            publishState(false, true);
        }
    }

    private void resumePlayback() {
        if (player != null && !player.isPlaying()) {
            try {
                player.start();
                if (visualizer != null) visualizer.setEnabled(true);
                showSpectrum();
                updateMediaSession(true);
                updateNotification(true);
                publishState(true, true);
                mainHandler.removeCallbacks(progressTicker);
                mainHandler.post(progressTicker);
            } catch (IllegalStateException error) {
                Log.e(TAG, "Unable to resume playback.", error);
            }
        }
    }

    private void resumeOrLoad() {
        resumeOrLoad(null);
    }

    private void resumeOrLoad(Intent intent) {
        if (player != null) {
            resumePlayback();
            return;
        }
        String uri = intent == null ? null : intent.getStringExtra(EXTRA_URI);
        String title = intent == null ? null : intent.getStringExtra(EXTRA_TITLE);
        String artworkPath = intent == null ? null : intent.getStringExtra(EXTRA_ARTWORK_PATH);
        if (uri == null) {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            uri = prefs.getString(KEY_URI, null);
            title = prefs.getString(KEY_TITLE, null);
            artworkPath = prefs.getString(KEY_ART_PATH, null);
        }
        if (uri != null) {
            startForegroundCompat(buildNotification(false));
            playUri(uri, title, artworkPath);
        }
    }

    private boolean playRelative(int offset) {
        try {
            JSONArray tracks = new JSONArray(getSharedPreferences(PREFS, MODE_PRIVATE)
                    .getString(KEY_TRACKS, "[]"));
            if (tracks.length() == 0) return false;
            String currentUri = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_URI, null);
            int current = -1;
            for (int i = 0; i < tracks.length(); i++) {
                if (currentUri != null && currentUri.equals(tracks.getJSONArray(i).getString(0))) {
                    current = i;
                    break;
                }
            }
            int next = current < 0 ? (offset > 0 ? 0 : tracks.length() - 1)
                    : (current + offset + tracks.length()) % tracks.length();
            JSONArray track = tracks.getJSONArray(next);
            playUri(track.getString(0), track.getString(1),
                    track.length() > 2 ? track.optString(2, null) : null);
            return true;
        } catch (JSONException error) {
            Log.e(TAG, "Unable to read the saved playlist.", error);
            return false;
        }
    }

    private void updateMediaSession(boolean playing) {
        if (mediaSession == null) return;
        MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Joo Music")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Joo Music");
        Bitmap artwork = loadArtwork(currentArtworkPath);
        if (artwork != null) {
            metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, artwork);
            metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork);
        }
        mediaSession.setMetadata(metadata.build());
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        mediaSession.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        player == null ? 0 : player.getCurrentPosition(), 1f)
                .build());
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "تشغيل الموسيقى",
                NotificationManager.IMPORTANCE_LOW);
        channel.setDescription("أدوات تشغيل Joo Music");
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    private Notification buildNotification(boolean playing) {
        Intent launch = new Intent(this, MusicActivity.class);
        PendingIntent contentIntent = PendingIntent.getActivity(this, 1, launch,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent toggleIntent = serviceIntent(ACTION_TOGGLE, 2);
        PendingIntent stopIntent = serviceIntent(ACTION_STOP, 3);

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        builder.setSmallIcon(R.drawable.ic_joo_music)
                .setContentTitle(currentTitle)
                .setContentText("Joo Music")
                .setContentIntent(contentIntent)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(playing)
                .addAction(android.R.drawable.ic_media_previous, "السابق",
                        serviceIntent(ACTION_PREVIOUS, 4))
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "إيقاف مؤقت" : "تشغيل", toggleIntent)
                .addAction(android.R.drawable.ic_media_next, "التالي",
                        serviceIntent(ACTION_NEXT, 5))
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", stopIntent);
        Bitmap artwork = loadArtwork(currentArtworkPath);
        if (artwork != null) builder.setLargeIcon(artwork);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1, 2));
        }
        return builder.build();
    }

    private PendingIntent serviceIntent(String action, int requestCode) {
        Intent intent = new Intent(this, PlaybackService.class).setAction(action);
        return PendingIntent.getService(this, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(boolean playing) {
        NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        manager.notify(NOTIFICATION_ID, buildNotification(playing));
    }

    private void releaseVisualizer() {
        if (visualizer == null) return;
        try {
            visualizer.setEnabled(false);
            visualizer.release();
        } catch (RuntimeException error) {
            Log.w(TAG, "Unable to release audio visualizer cleanly.", error);
        }
        visualizer = null;
    }

    private void releasePlayer() {
        mainHandler.removeCallbacks(progressTicker);
        releaseVisualizer();
        hideSpectrum();
        if (player != null) {
            try {
                player.release();
            } catch (RuntimeException error) {
                Log.w(TAG, "Unable to release player cleanly.", error);
            }
            player = null;
        }
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        String uri = player == null ? getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(KEY_URI, null) : null;
        int position = player == null ? 0 : player.getCurrentPosition();
        releasePlayer();
        if (uri != null) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putBoolean(KEY_PLAYING, false).apply();
        } else {
            SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
            saveState(prefs.getString(KEY_URI, null), currentTitle,
                    prefs.getString(KEY_ART_PATH, null), false);
        }
        publishState(false, false);
        if (mediaSession != null) {
            mediaSession.setActive(false);
            mediaSession.release();
            mediaSession = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void saveState(String uri, String title, String artworkPath, boolean playing) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_URI, uri)
                .putString(KEY_TITLE, title)
                .putString(KEY_ART_PATH, artworkPath)
                .putBoolean(KEY_PLAYING, playing)
                .apply();
    }

    private void publishState(boolean playing, boolean persist) {
        int position = player == null ? 0 : player.getCurrentPosition();
        int duration = player == null ? 0 : player.getDuration();
        if (persist) {
            String uri = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_URI, null);
            saveState(uri, currentTitle, currentArtworkPath, playing);
        }
        Intent state = new Intent(ACTION_STATE_CHANGED);
        state.setPackage(getPackageName());
        state.putExtra(EXTRA_URI, getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_URI, null));
        state.putExtra(EXTRA_TITLE, currentTitle);
        state.putExtra(EXTRA_ARTWORK_PATH, currentArtworkPath);
        state.putExtra(EXTRA_PLAYING, playing);
        state.putExtra(EXTRA_POSITION, position);
        state.putExtra(EXTRA_DURATION, duration);
        sendBroadcast(state);
    }

    private Bitmap loadArtwork(String path) {
        if (path == null) return null;
        Bitmap bitmap = BitmapFactory.decodeFile(path);
        if (bitmap == null) Log.w(TAG, "Saved album artwork could not be decoded: " + path);
        return bitmap;
    }
}
