package com.joomusic.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

public class SpectrumView extends View {
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bars = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] levels = new float[32];

    public SpectrumView(Context context) {
        super(context);
        background.setColor(Color.rgb(8, 10, 9));
        background.setShadowLayer(dp(12), 0, dp(4), 0x88000000);
        outline.setColor(0xff26312a);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(dp(1));
        track.setColor(0xff14231a);
        track.setStyle(Paint.Style.FILL);
        bars.setShader(new LinearGradient(0, 0, 0, dp(36),
                new int[]{0xff25f477, 0xff1ed760, 0xff12a94d},
                null, Shader.TileMode.CLAMP));
        bars.setStyle(Paint.Style.FILL);
        setLayerType(View.LAYER_TYPE_SOFTWARE, null);
    }

    public void setLevels(float[] newLevels) {
        levels = newLevels.clone();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float inset = dp(1);
        RectF capsule = new RectF(inset, inset, getWidth() - inset, getHeight() - inset);
        float radius = getHeight() / 2f;
        canvas.drawRoundRect(capsule, radius, radius, background);
        canvas.drawRoundRect(capsule, radius, radius, outline);

        int count = levels.length;
        float gap = dp(3);
        float sidePadding = dp(16);
        float barWidth = (getWidth() - sidePadding * 2 - gap * (count - 1)) / count;
        float center = getHeight() / 2f;
        float maxHeight = Math.min(dp(34), getHeight() * .7f);
        float channelHeight = dp(34);
        float channelTop = center - channelHeight / 2f;
        for (int i = 0; i < count; i++) {
            float left = sidePadding + i * (barWidth + gap);
            RectF channel = new RectF(left, channelTop, left + barWidth, channelTop + channelHeight);
            canvas.drawRoundRect(channel, barWidth / 2f, barWidth / 2f, track);

            float height = Math.max(dp(3), levels[i] * maxHeight);
            RectF bar = new RectF(left, center - height / 2f, left + barWidth, center + height / 2f);
            canvas.drawRoundRect(bar, barWidth / 2f, barWidth / 2f, bars);
        }
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
