package com.joomusic.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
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
import android.view.View;
import android.view.WindowManager;

public class PlaybackService extends Service {
    public static final String ACTION_PLAY_URI = "com.joomusic.app.PLAY_URI";
    private static final String ACTION_TOGGLE = "com.joomusic.app.TOGGLE";
    private static final String ACTION_STOP = "com.joomusic.app.STOP";
    public static final String EXTRA_URI = "audio_uri";
    public static final String EXTRA_TITLE = "audio_title";
    private static final String CHANNEL_ID = "joo_music_playback";
    private static final int NOTIFICATION_ID = 41;
    private static final String TAG = "JooMusic";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private MediaPlayer player;
    private Visualizer visualizer;
    private MediaSession mediaSession;
    private WindowManager windowManager;
    private SpectrumView spectrumView;
    private String currentTitle = "Joo Music";

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        createNotificationChannel();
        mediaSession = new MediaSession(this, "JooMusic");
        mediaSession.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS
                | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        mediaSession.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resumePlayback(); }
            @Override public void onPause() { pausePlayback(); }
            @Override public void onStop() { stopSelf(); }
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
            else resumePlayback();
        } else if (ACTION_STOP.equals(action)) {
            stopSelf();
        } else if (ACTION_PLAY_URI.equals(action)) {
            startForegroundCompat(buildNotification(false));
            playUri(intent.getStringExtra(EXTRA_URI), intent.getStringExtra(EXTRA_TITLE));
        }
        return START_NOT_STICKY;
    }

    private void playUri(String uri, String title) {
        releasePlayer();
        currentTitle = title == null ? "Joo Music" : title;
        if (uri == null) {
            stopSelf();
            return;
        }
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
            });
            next.setOnCompletionListener(completed -> stopSelf());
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
                                                       int samplingRate, boolean isPlaying) {
                    float[] levels = analyzeFft(fft, 36);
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
        int width = dp(270);
        int height = dp(66);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                width, height, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(84);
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
            if (visualizer != null) visualizer.setEnabled(false);
            hideSpectrum();
            updateMediaSession(false);
            updateNotification(false);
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
            } catch (IllegalStateException error) {
                Log.e(TAG, "Unable to resume playback.", error);
            }
        }
    }

    private void updateMediaSession(boolean playing) {
        if (mediaSession == null) return;
        mediaSession.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Joo Music")
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Joo Music")
                .build());
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP;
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
        Intent launch = new Intent(this, MainActivity.class);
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
                .addAction(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                        playing ? "إيقاف مؤقت" : "تشغيل", toggleIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "إيقاف", stopIntent);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null) {
            builder.setStyle(new Notification.MediaStyle()
                    .setMediaSession(mediaSession.getSessionToken())
                    .setShowActionsInCompactView(0, 1));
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
        releasePlayer();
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
}
