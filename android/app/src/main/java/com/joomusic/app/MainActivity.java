package com.joomusic.app;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class MainActivity extends Activity {
    private static final int PICK_AUDIO = 10;
    private static final int REQUEST_AUDIO_PERMISSION = 11;
    private static final int REQUEST_OVERLAY_PERMISSION = 12;
    private static final int REQUEST_NOTIFICATION_PERMISSION = 13;

    private LinearLayout playlist;
    private boolean pickingAfterOverlayGrant;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(Color.rgb(18, 18, 18));
        getWindow().setNavigationBarColor(Color.rgb(18, 18, 18));
        buildScreen();

        if (!Settings.canDrawOverlays(this)) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("إظهار مؤشر التردد")
                    .setMessage("اسمح لـ Joo Music بالظهور فوق التطبيقات ليظل مؤشر التردد ظاهرًا أثناء تشغيل الأغنية.")
                    .setPositiveButton("السماح", (dialog, which) -> {
                        pickingAfterOverlayGrant = false;
                        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + getPackageName()));
                        startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
                    })
                    .setNegativeButton("لاحقًا", null)
                    .show();
        }
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(16));
        root.setBackgroundColor(Color.rgb(18, 18, 18));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView heading = new TextView(this);
        heading.setText("Joo Music");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(28);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(heading);

        TextView subtitle = new TextView(this);
        subtitle.setText("اختار أغاني من جهازك وشغّلها");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setTextSize(15);
        subtitle.setPadding(0, dp(8), 0, dp(18));
        root.addView(subtitle);

        Button choose = new Button(this);
        choose.setText("＋  إضافة أغاني");
        choose.setTextColor(Color.rgb(18, 18, 18));
        choose.setAllCaps(false);
        choose.setTextSize(16);
        choose.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        choose.setBackground(roundBackground(Color.rgb(30, 215, 96), dp(28)));
        choose.setOnClickListener(view -> requestAudioAccessAndPick());
        root.addView(choose, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(52)));

        TextView label = new TextView(this);
        label.setText("قائمة التشغيل");
        label.setTextColor(Color.WHITE);
        label.setTextSize(19);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setPadding(0, dp(24), 0, dp(8));
        root.addView(label);

        ScrollView scroll = new ScrollView(this);
        playlist = new LinearLayout(this);
        playlist.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(playlist);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        TextView note = new TextView(this);
        note.setText("المؤشر العائم يختفي عند إغلاق التطبيق من شاشة التطبيقات الأخيرة.");
        note.setTextColor(Color.GRAY);
        note.setTextSize(12);
        note.setGravity(Gravity.CENTER);
        note.setPadding(0, dp(12), 0, 0);
        root.addView(note);
        setContentView(root);
    }

    private void requestAudioAccessAndPick() {
        if (!Settings.canDrawOverlays(this)) {
            pickingAfterOverlayGrant = true;
            Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivityForResult(intent, REQUEST_OVERLAY_PERMISSION);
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
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                openPicker();
            } else {
                Toast.makeText(this, "إذن الإشعارات مطلوب لعرض أدوات التحكم خارج التطبيق.", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_OVERLAY_PERMISSION) {
            if (Settings.canDrawOverlays(this) && pickingAfterOverlayGrant) {
                requestAudioAccessAndPick();
            }
            pickingAfterOverlayGrant = false;
            return;
        }
        if (requestCode != PICK_AUDIO || resultCode != RESULT_OK || data == null) return;

        ArrayList<Uri> selected = new ArrayList<>();
        ClipData clips = data.getClipData();
        if (clips != null) {
            for (int i = 0; i < clips.getItemCount(); i++) selected.add(clips.getItemAt(i).getUri());
        } else if (data.getData() != null) {
            selected.add(data.getData());
        }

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
        String title = displayName(uri);
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(roundBackground(Color.rgb(29, 29, 29), dp(12)));

        TextView disc = new TextView(this);
        disc.setText("♫");
        disc.setTextColor(Color.rgb(30, 215, 96));
        disc.setTextSize(26);
        disc.setGravity(Gravity.CENTER);
        row.addView(disc, new LinearLayout.LayoutParams(dp(42), dp(42)));

        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(Color.WHITE);
        name.setTextSize(15);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        nameParams.setMargins(dp(10), 0, dp(8), 0);
        row.addView(name, nameParams);

        TextView play = new TextView(this);
        play.setText("▶");
        play.setTextColor(Color.rgb(30, 215, 96));
        play.setTextSize(22);
        play.setGravity(Gravity.CENTER);
        row.addView(play, new LinearLayout.LayoutParams(dp(40), dp(48)));
        row.setOnClickListener(view -> startTrack(uri, title));

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(68));
        rowParams.bottomMargin = dp(8);
        playlist.addView(row, rowParams);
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

    private void startTrack(Uri uri, String title) {
        Intent intent = new Intent(this, PlaybackService.class);
        intent.setAction(PlaybackService.ACTION_PLAY_URI);
        intent.putExtra(PlaybackService.EXTRA_URI, uri.toString());
        intent.putExtra(PlaybackService.EXTRA_TITLE, title);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
        else startService(intent);
    }

    private GradientDrawable roundBackground(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
