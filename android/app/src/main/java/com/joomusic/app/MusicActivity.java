package com.joomusic.app;

import android.Manifest;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;

public class MusicActivity extends Activity {
    private static final int PICK_AUDIO = 10;
    private static final int REQUEST_AUDIO_PERMISSION = 11;
    private static final int REQUEST_OVERLAY_PERMISSION = 12;
    private static final int REQUEST_NOTIFICATION_PERMISSION = 13;
    private static final int WHITE = Color.WHITE;
    private static final int GREEN = Color.rgb(30, 215, 96);
    private static final int BLACK = Color.rgb(18, 18, 18);
    private static final String PREFS = "joo_music";
    private static final String KEY_TRACKS = "tracks";
    private static final String KEY_URI = "current_uri";
    private static final String KEY_TITLE = "current_title";
    private static final String KEY_ART_PATH = "current_art_path";
    private static final String KEY_PLAYING = "playing";
    private static final int ARTWORK_SIZE = 512;

    private final ArrayList<Track> tracks = new ArrayList<>();
    private final BroadcastReceiver playerReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            currentUri = intent.getStringExtra(PlaybackService.EXTRA_URI);
            currentTitle = intent.getStringExtra(PlaybackService.EXTRA_TITLE);
            currentArtworkPath = intent.getStringExtra(PlaybackService.EXTRA_ARTWORK_PATH);
            playing = intent.getBooleanExtra(PlaybackService.EXTRA_PLAYING, false);
            duration = intent.getIntExtra(PlaybackService.EXTRA_DURATION, 0);
            position = intent.getIntExtra(PlaybackService.EXTRA_POSITION, 0);
            updateMiniPlayer();
            updateFullPlayer();
            updateRows();
        }
    };

    private FrameLayout content;
    private LinearLayout playlist;
    private LinearLayout miniDock;
    private FrameLayout playlistCover;
    private TextView miniTitle;
    private TextView miniSubtitle;
    private TextView miniPlay;
    private FrameLayout miniArt;
    private FrameLayout fullArt;
    private View miniProgress;
    private TextView fullTitle;
    private TextView fullPlay;
    private SeekBar fullSeek;
    private TextView fullElapsed;
    private TextView fullDuration;
    private String currentUri;
    private String currentTitle;
    private String currentArtworkPath;
    private boolean playing;
    private boolean receiverRegistered;
    private boolean pickingAfterOverlayGrant;
    private int duration;
    private int position;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(13, 35, 25));
        getWindow().setNavigationBarColor(BLACK);
        getWindow().getDecorView().setSystemUiVisibility(0);

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentUri = prefs.getString(KEY_URI, null);
        currentTitle = prefs.getString(KEY_TITLE, null);
        currentArtworkPath = prefs.getString(KEY_ART_PATH, null);
        playing = prefs.getBoolean(KEY_PLAYING, false);
        restoreTracks(prefs.getString(KEY_TRACKS, "[]"));
        buildRoot();
        showHome();
        updateMiniPlayer();

        if (!Settings.canDrawOverlays(this)) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("مؤشر التردد العائم")
                    .setMessage("اسمح لـ Joo Music بالظهور فوق التطبيقات لإظهار المؤشر الصغير أعلى الشاشة وقت التشغيل.")
                    .setPositiveButton("السماح", (dialog, which) -> openOverlaySettings())
                    .setNegativeButton("لاحقًا", null)
                    .show();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(PlaybackService.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(playerReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(playerReceiver, filter);
        }
        receiverRegistered = true;
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        currentUri = prefs.getString(KEY_URI, currentUri);
        currentTitle = prefs.getString(KEY_TITLE, currentTitle);
        currentArtworkPath = prefs.getString(KEY_ART_PATH, currentArtworkPath);
        playing = prefs.getBoolean(KEY_PLAYING, false);
        updateMiniPlayer();
        updateRows();
    }

    @Override
    protected void onPause() {
        if (receiverRegistered) {
            unregisterReceiver(playerReceiver);
            receiverRegistered = false;
        }
        super.onPause();
    }

    private void buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BLACK);

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        miniDock = buildMiniDock();
        root.addView(miniDock);
        setContentView(root);
    }

    private LinearLayout buildMiniDock() {
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        dock.setPadding(dp(8), dp(6), dp(8), dp(5));
        dock.setBackgroundColor(BLACK);

        LinearLayout mini = new LinearLayout(this);
        mini.setGravity(Gravity.CENTER_VERTICAL);
        mini.setPadding(dp(9), dp(7), dp(8), dp(7));
        mini.setBackground(roundBackground(0xff282828, dp(7)));
        mini.setOnClickListener(view -> {
            if (currentUri != null) showFullPlayer();
        });

        miniArt = artworkView(null, 0xff236b45, dp(42));
        mini.addView(miniArt, new LinearLayout.LayoutParams(dp(42), dp(42)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, dp(44), 1);
        labelParams.setMargins(dp(10), 0, dp(8), 0);
        mini.addView(labels, labelParams);
        miniTitle = text("اختار أغنية", 14, WHITE, true);
        miniSubtitle = text("قائمة التشغيل", 11, 0xffb3b3b3, false);
        labels.addView(miniTitle);
        labels.addView(miniSubtitle);

        miniPlay = text("▶", 23, WHITE, true);
        miniPlay.setGravity(Gravity.CENTER);
        miniPlay.setOnClickListener(view -> togglePlayback());
        mini.addView(miniPlay, new LinearLayout.LayoutParams(dp(44), dp(44)));
        dock.addView(mini, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(58)));

        FrameLayout progressTrack = new FrameLayout(this);
        progressTrack.setBackgroundColor(0xff535353);
        miniProgress = new View(this);
        miniProgress.setBackgroundColor(GREEN);
        progressTrack.addView(miniProgress, new FrameLayout.LayoutParams(0, dp(2), Gravity.LEFT));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(2));
        progressParams.setMargins(dp(9), 0, dp(9), 0);
        dock.addView(progressTrack, progressParams);
        return dock;
    }

    private void showHome() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BLACK);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(22), dp(20), dp(26));
        scroll.addView(page);

        TextView greeting = text("مكتبتك", 29, WHITE, true);
        page.addView(greeting);
        TextView subtitle = text("كل أغانيك في قائمة واحدة", 14, 0xffb3b3b3, false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(5);
        page.addView(subtitle, subtitleParams);

        LinearLayout playlistCard = new LinearLayout(this);
        playlistCard.setGravity(Gravity.CENTER_VERTICAL);
        playlistCard.setPadding(dp(15), dp(15), dp(15), dp(15));
        playlistCard.setBackground(roundBackground(0xff202820, dp(10)));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(124));
        cardParams.topMargin = dp(24);
        page.addView(playlistCard, cardParams);

        playlistCover = artworkView(selectedArtworkPath(), currentColor(), dp(92));
        playlistCard.addView(playlistCover, new LinearLayout.LayoutParams(dp(92), dp(92)));

        LinearLayout cardLabels = new LinearLayout(this);
        cardLabels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cardLabelParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        cardLabelParams.setMargins(dp(14), 0, dp(10), 0);
        playlistCard.addView(cardLabels, cardLabelParams);
        cardLabels.addView(text("أغانيّ", 20, WHITE, true));
        TextView count = text(tracks.size() + " أغنية", 13, 0xffd0d0d0, false);
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        countParams.topMargin = dp(7);
        cardLabels.addView(count, countParams);

        Button add = new Button(this);
        add.setText("＋");
        add.setTextColor(BLACK);
        add.setTextSize(21);
        add.setAllCaps(false);
        add.setPadding(0, 0, 0, 0);
        add.setBackground(roundBackground(GREEN, dp(28)));
        add.setOnClickListener(view -> requestAudioAccessAndPick());
        playlistCard.addView(add, new LinearLayout.LayoutParams(dp(48), dp(48)));

        LinearLayout section = new LinearLayout(this);
        section.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams sectionParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        sectionParams.topMargin = dp(23);
        page.addView(section, sectionParams);
        TextView sectionTitle = text("قائمة التشغيل", 18, WHITE, true);
        section.addView(sectionTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView trackCount = text(String.valueOf(tracks.size()), 13, 0xffb3b3b3, false);
        section.addView(trackCount);

        playlist = new LinearLayout(this);
        playlist.setOrientation(LinearLayout.VERTICAL);
        page.addView(playlist);
        rebuildRows();

        if (tracks.isEmpty()) {
            TextView empty = text("اضغط ＋ لإضافة أغاني من جهازك", 14, 0xffb3b3b3, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(24), 0, dp(24));
            page.addView(empty);
        }

        content.removeAllViews();
        content.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    private void rebuildRows() {
        if (playlist == null) return;
        playlist.removeAllViews();
        for (int i = 0; i < tracks.size(); i++) {
            final int index = i;
            Track track = tracks.get(i);

            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(7), dp(6), dp(8), dp(6));
            row.setBackground(roundBackground(index == currentIndex() ? 0xff1e2a22 : BLACK, dp(7)));
            row.setOnClickListener(view -> startTrack(index));

            FrameLayout art = artworkView(track.artworkPath, track.color, dp(52));
            row.addView(art, new LinearLayout.LayoutParams(dp(52), dp(52)));

            LinearLayout labels = new LinearLayout(this);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0, dp(54), 1);
            labelsParams.setMargins(dp(12), 0, dp(8), 0);
            row.addView(labels, labelsParams);
            TextView title = text(track.title, 15, WHITE, false);
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title);
            TextView artist = text("ملف من جهازك", 12, 0xffb3b3b3, false);
            LinearLayout.LayoutParams artistParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            artistParams.topMargin = dp(5);
            labels.addView(artist, artistParams);

            TextView play = text(index == currentIndex() && playing ? "Ⅱ" : "▶",
                    17, index == currentIndex() ? GREEN : 0xffb3b3b3, false);
            play.setGravity(Gravity.CENTER);
            row.addView(play, new LinearLayout.LayoutParams(dp(36), dp(48)));

            playlist.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(64)));
        }
    }

    private void showFullPlayer() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(22), dp(10), dp(22), dp(16));
        page.setBackgroundColor(BLACK);

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("⌄", 30, WHITE, false);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(view -> showHome());
        top.addView(back, new LinearLayout.LayoutParams(dp(42), dp(42)));
        TextView label = text("يتم التشغيل من قائمتك", 12, 0xffdedede, true);
        label.setGravity(Gravity.CENTER);
        top.addView(label, new LinearLayout.LayoutParams(0, dp(42), 1));
        TextView menu = text("⋮", 22, WHITE, false);
        menu.setGravity(Gravity.CENTER);
        top.addView(menu, new LinearLayout.LayoutParams(dp(34), dp(42)));
        page.addView(top);

        fullArt = artworkView(selectedArtworkPath(), currentColor(), -1);
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
        artParams.topMargin = dp(24);
        artParams.bottomMargin = dp(24);
        page.addView(fullArt, artParams);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        page.addView(titleRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(64)));
        LinearLayout titleStack = new LinearLayout(this);
        titleStack.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleStackParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        titleRow.addView(titleStack, titleStackParams);
        fullTitle = text(currentTitle == null ? "اختار أغنية" : currentTitle, 21, WHITE, true);
        fullTitle.setSingleLine(true);
        fullTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleStack.addView(fullTitle);
        TextView artist = text("ملف من جهازك", 13, 0xffb3b3b3, false);
        LinearLayout.LayoutParams artistParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        artistParams.topMargin = dp(5);
        titleStack.addView(artist, artistParams);
        TextView save = text("♡", 27, WHITE, false);
        titleRow.addView(save);

        fullSeek = new SeekBar(this);
        fullSeek.setMax(Math.max(1, duration));
        fullSeek.setProgress(Math.min(position, Math.max(1, duration)));
        fullSeek.setProgressTintList(ColorStateList.valueOf(GREEN));
        fullSeek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff555555));
        fullSeek.setThumbTintList(ColorStateList.valueOf(WHITE));
        fullSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser) position = value;
                updateTimeLabels();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                Intent intent = new Intent(MusicActivity.this, PlaybackService.class);
                intent.setAction(PlaybackService.ACTION_SEEK);
                intent.putExtra(PlaybackService.EXTRA_POSITION, seekBar.getProgress() * 1000);
                startService(intent);
            }
        });
        page.addView(fullSeek, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(35)));

        LinearLayout times = new LinearLayout(this);
        times.setGravity(Gravity.CENTER_VERTICAL);
        fullElapsed = text("0:00", 11, 0xffb3b3b3, false);
        fullDuration = text(formatTime(duration), 11, 0xffb3b3b3, false);
        times.addView(fullElapsed, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        times.addView(fullDuration);
        page.addView(times);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams controlsParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(84));
        controlsParams.topMargin = dp(6);
        page.addView(controls, controlsParams);
        TextView previous = text("|◀", 23, WHITE, true);
        previous.setGravity(Gravity.CENTER);
        previous.setOnClickListener(view -> playRelative(-1));
        controls.addView(previous, new LinearLayout.LayoutParams(dp(68), dp(68)));
        fullPlay = text(playing ? "Ⅱ" : "▶", 26, BLACK, true);
        fullPlay.setGravity(Gravity.CENTER);
        fullPlay.setBackground(roundBackground(WHITE, dp(36)));
        fullPlay.setOnClickListener(view -> togglePlayback());
        LinearLayout.LayoutParams fullPlayParams = new LinearLayout.LayoutParams(dp(58), dp(58));
        fullPlayParams.setMargins(dp(18), 0, dp(18), 0);
        controls.addView(fullPlay, fullPlayParams);
        TextView next = text("▶|", 23, WHITE, true);
        next.setGravity(Gravity.CENTER);
        next.setOnClickListener(view -> playRelative(1));
        controls.addView(next, new LinearLayout.LayoutParams(dp(68), dp(68)));

        content.removeAllViews();
        content.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        updateFullPlayer();
    }

    private void updateMiniPlayer() {
        if (miniTitle == null) return;
        boolean hasTrack = currentUri != null;
        miniTitle.setText(hasTrack && currentTitle != null ? currentTitle : "اختار أغنية");
        miniSubtitle.setText(playing ? "يتم التشغيل الآن" : "قائمة التشغيل");
        miniPlay.setText(playing ? "Ⅱ" : "▶");
        miniPlay.setTextColor(WHITE);
        setArtwork(miniArt, selectedArtworkPath(), currentColor());
        if (playlistCover != null) setArtwork(playlistCover, selectedArtworkPath(), currentColor());
        if (fullArt != null) setArtwork(fullArt, selectedArtworkPath(), currentColor());
        miniDock.setVisibility(hasTrack ? View.VISIBLE : View.GONE);
        int width = duration > 0 ? Math.max(0, Math.min(1000, position * 1000 / duration)) : 0;
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) miniProgress.getLayoutParams();
        if (params == null) params = new FrameLayout.LayoutParams(0, dp(2), Gravity.LEFT);
        params.width = Math.round((getResources().getDisplayMetrics().widthPixels
                - dp(34)) * width / 1000f);
        params.width = Math.max(0, params.width);
        miniProgress.setLayoutParams(params);
    }

    private void updateFullPlayer() {
        if (fullTitle == null) return;
        fullTitle.setText(currentTitle == null ? "اختار أغنية" : currentTitle);
        fullPlay.setText(playing ? "Ⅱ" : "▶");
        if (fullSeek != null && !fullSeek.isPressed()) {
            fullSeek.setMax(Math.max(1, duration / 1000));
            fullSeek.setProgress(Math.min(position / 1000, Math.max(1, duration / 1000)));
        }
        updateTimeLabels();
    }

    private void updateTimeLabels() {
        if (fullElapsed == null || fullDuration == null) return;
        fullElapsed.setText(formatTime(position));
        fullDuration.setText(formatTime(duration));
    }

    private void updateRows() {
        if (playlist == null) return;
        int selected = currentIndex();
        for (int i = 0; i < playlist.getChildCount(); i++) {
            View child = playlist.getChildAt(i);
            if (!(child instanceof LinearLayout)) continue;
            boolean isSelected = i == selected;
            child.setBackground(roundBackground(isSelected ? 0xff1e2a22 : BLACK, dp(7)));
            if (child instanceof LinearLayout && ((LinearLayout) child).getChildCount() > 2) {
                View control = ((LinearLayout) child).getChildAt(2);
                if (control instanceof TextView) {
                    ((TextView) control).setText(isSelected && playing ? "Ⅱ" : "▶");
                    ((TextView) control).setTextColor(isSelected ? GREEN : 0xffb3b3b3);
                }
            }
        }
    }

    private void togglePlayback() {
        if (currentUri == null) {
            if (!tracks.isEmpty()) startTrack(0);
            else requestAudioAccessAndPick();
            return;
        }
        Intent intent = new Intent(this, PlaybackService.class);
        if (playing) {
            intent.setAction(PlaybackService.ACTION_PAUSE);
        } else {
            intent.setAction(PlaybackService.ACTION_RESUME);
            intent.putExtra(PlaybackService.EXTRA_URI, currentUri);
            intent.putExtra(PlaybackService.EXTRA_TITLE, currentTitle);
            intent.putExtra(PlaybackService.EXTRA_ARTWORK_PATH, currentArtworkPath);
        }
        startService(intent);
    }

    private void startTrack(int index) {
        if (index < 0 || index >= tracks.size()) return;
        Track track = tracks.get(index);
        currentUri = track.uri;
        currentTitle = track.title;
        currentArtworkPath = track.artworkPath;
        position = 0;
        duration = 0;
        saveCurrentState(false);
        updateMiniPlayer();
        updateRows();

        Intent intent = new Intent(this, PlaybackService.class);
        intent.setAction(PlaybackService.ACTION_PLAY_URI);
        intent.putExtra(PlaybackService.EXTRA_URI, track.uri);
        intent.putExtra(PlaybackService.EXTRA_TITLE, track.title);
        intent.putExtra(PlaybackService.EXTRA_ARTWORK_PATH, track.artworkPath);
        startService(intent);
    }

    private void playRelative(int offset) {
        if (tracks.isEmpty()) return;
        int index = currentIndex();
        if (index < 0) index = 0;
        else index = (index + offset + tracks.size()) % tracks.size();
        startTrack(index);
    }

    private int currentIndex() {
        if (currentUri == null) return -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (currentUri.equals(tracks.get(i).uri)) return i;
        }
        return -1;
    }

    private void requestAudioAccessAndPick() {
        if (!Settings.canDrawOverlays(this)) {
            pickingAfterOverlayGrant = true;
            openOverlaySettings();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_AUDIO_PERMISSION);
            return;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},
                    REQUEST_NOTIFICATION_PERMISSION);
            return;
        }
        openPicker();
    }

    private void openOverlaySettings() {
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
    }

    private void openPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("audio/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_AUDIO);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQUEST_AUDIO_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                requestAudioAccessAndPick();
            } else {
                Toast.makeText(this, "إذن تحليل صوت الأغنية مطلوب لعرض التردد الحقيقي.", Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQUEST_NOTIFICATION_PERMISSION) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) openPicker();
            else Toast.makeText(this, "إذن الإشعارات مطلوب لأدوات التحكم خارج التطبيق.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (Settings.canDrawOverlays(this) && pickingAfterOverlayGrant) requestAudioAccessAndPick();
            pickingAfterOverlayGrant = false;
            return;
        }
        if (requestCode != PICK_AUDIO || resultCode != RESULT_OK || data == null) return;

        ArrayList<Uri> selected = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null) {
            for (int i = 0; i < clips.getItemCount(); i++) selected.add(clips.getItemAt(i).getUri());
        } else if (data.getData() != null) selected.add(data.getData());

        for (Uri uri : selected) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                // Some document providers grant read access only for this app session.
            }
            addTrack(uri);
        }
    }

    private void addTrack(Uri uri) {
        for (Track track : tracks) if (track.uri.equals(uri.toString())) return;
        tracks.add(new Track(uri.toString(), displayName(uri), colorFor(tracks.size()),
                saveArtwork(uri)));
        saveTracks();
        showHome();
        updateMiniPlayer();
    }

    private String displayName(Uri uri) {
        String result = uri.getLastPathSegment();
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) result = cursor.getString(column);
            }
        } catch (RuntimeException ignored) {
            // Fall back to the document URI name when a provider omits metadata.
        }
        if (result == null || result.isEmpty()) return "أغنية";
        int dot = result.lastIndexOf('.');
        return dot > 0 ? result.substring(0, dot) : result;
    }

    private void restoreTracks(String value) {
        try {
            JSONArray array = new JSONArray(value);
            for (int i = 0; i < array.length(); i++) {
                JSONArray item = array.getJSONArray(i);
                String artworkPath = item.length() > 2 ? item.optString(2, null) : null;
                tracks.add(new Track(item.getString(0), item.getString(1), colorFor(i), artworkPath));
            }
        } catch (JSONException error) {
            tracks.clear();
        }
    }

    private void saveTracks() {
        JSONArray array = new JSONArray();
        for (Track track : tracks) {
            JSONArray item = new JSONArray();
            item.put(track.uri);
            item.put(track.title);
            item.put(track.artworkPath);
            array.put(item);
        }
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_TRACKS, array.toString()).apply();
    }

    private void saveCurrentState(boolean isPlaying) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putString(KEY_URI, currentUri)
                .putString(KEY_TITLE, currentTitle)
                .putString(KEY_ART_PATH, currentArtworkPath)
                .putBoolean(KEY_PLAYING, isPlaying)
                .apply();
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private GradientDrawable roundBackground(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private GradientDrawable gradientBackground(int start, int end, int radius) {
        GradientDrawable drawable = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int colorFor(int index) {
        int[] colors = {0xff236b45, 0xff6750a4, 0xff1c6780, 0xff8a4c34, 0xffa53f67};
        return colors[index % colors.length];
    }

    private int currentColor() {
        int index = currentIndex();
        return colorFor(index < 0 ? 0 : index);
    }

    private String selectedArtworkPath() {
        int index = currentIndex();
        return index < 0 ? currentArtworkPath : tracks.get(index).artworkPath;
    }

    private String saveArtwork(Uri uri) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            retriever.setDataSource(this, uri);
            byte[] embeddedPicture = retriever.getEmbeddedPicture();
            if (embeddedPicture == null || embeddedPicture.length == 0) return null;

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(embeddedPicture, 0, embeddedPicture.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, ARTWORK_SIZE);
            Bitmap bitmap = BitmapFactory.decodeByteArray(embeddedPicture, 0,
                    embeddedPicture.length, options);
            if (bitmap == null) return null;

            File artworkDirectory = new File(getFilesDir(), "album-art");
            if (!artworkDirectory.exists() && !artworkDirectory.mkdirs()) {
                bitmap.recycle();
                return null;
            }
            File artworkFile = new File(artworkDirectory,
                    Integer.toHexString(uri.toString().hashCode()) + ".jpg");
            try (FileOutputStream output = new FileOutputStream(artworkFile)) {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output);
                output.flush();
            } catch (IOException error) {
                android.util.Log.w("JooMusic", "Couldn't save embedded album art.", error);
                bitmap.recycle();
                return null;
            }
            bitmap.recycle();
            return artworkFile.getAbsolutePath();
        } catch (RuntimeException error) {
            android.util.Log.w("JooMusic", "Couldn't read embedded album art.", error);
            return null;
        } finally {
            try {
                retriever.release();
            } catch (IOException | RuntimeException error) {
                android.util.Log.w("JooMusic", "Couldn't release metadata reader.", error);
            }
        }
    }

    private int sampleSize(int width, int height, int requestedSize) {
        int sample = 1;
        while (width / sample > requestedSize * 2 || height / sample > requestedSize * 2) {
            sample *= 2;
        }
        return sample;
    }

    private FrameLayout artworkView(String path, int fallbackColor, int size) {
        FrameLayout frame = new FrameLayout(this);
        if (size > 0) {
            frame.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        }
        TextView fallback = text("♫", size > 0 && size <= dp(52) ? 22 : 64, WHITE, true);
        fallback.setGravity(Gravity.CENTER);
        fallback.setBackground(gradientBackground(fallbackColor, darken(fallbackColor), dp(5)));
        frame.addView(fallback, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setVisibility(View.GONE);
        frame.addView(image, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setArtwork(frame, path, fallbackColor);
        return frame;
    }

    private void setArtwork(FrameLayout frame, String path, int fallbackColor) {
        if (frame == null || frame.getChildCount() < 2) return;
        TextView fallback = (TextView) frame.getChildAt(0);
        ImageView image = (ImageView) frame.getChildAt(1);
        String artworkKey = (path == null ? "" : path) + "#" + fallbackColor;
        if (artworkKey.equals(image.getTag())) return;
        image.setTag(artworkKey);
        fallback.setBackground(gradientBackground(fallbackColor, darken(fallbackColor), dp(5)));
        Bitmap bitmap = path == null ? null : BitmapFactory.decodeFile(path);
        if (bitmap == null) {
            image.setImageDrawable(null);
            image.setVisibility(View.GONE);
            fallback.setVisibility(View.VISIBLE);
        } else {
            image.setImageBitmap(bitmap);
            image.setVisibility(View.VISIBLE);
            fallback.setVisibility(View.GONE);
        }
    }

    private int darken(int color) {
        return Color.rgb((int) (Color.red(color) * .55f),
                (int) (Color.green(color) * .55f), (int) (Color.blue(color) * .55f));
    }

    private String formatTime(int milliseconds) {
        int seconds = Math.max(0, milliseconds / 1000);
        return (seconds / 60) + ":" + String.format(java.util.Locale.US, "%02d", seconds % 60);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class Track {
        final String uri;
        final String title;
        final int color;
        final String artworkPath;

        Track(String uri, String title, int color, String artworkPath) {
            this.uri = uri;
            this.title = title;
            this.color = color;
            this.artworkPath = artworkPath;
        }
    }
}
