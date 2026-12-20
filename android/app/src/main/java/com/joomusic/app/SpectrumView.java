package com.joomusic.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

public class SpectrumView extends View {
    private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bars = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float[] levels = new float[36];

    public SpectrumView(Context context) {
        super(context);
        background.setColor(Color.BLACK);
        bars.setColor(Color.rgb(30, 215, 96));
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
        float radius = getHeight() / 2f;
        canvas.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), radius, radius, background);

        int count = levels.length;
        float gap = Math.max(2f, getResources().getDisplayMetrics().density * 2f);
        float barWidth = (getWidth() - gap * (count + 1)) / count;
        float center = getHeight() / 2f;
        float maxHeight = getHeight() * .72f;
        for (int i = 0; i < count; i++) {
            float height = Math.max(getHeight() * .06f, levels[i] * maxHeight);
            float left = gap + i * (barWidth + gap);
            RectF bar = new RectF(left, center - height / 2f, left + barWidth, center + height / 2f);
            canvas.drawRoundRect(bar, barWidth / 2f, barWidth / 2f, bars);
        }
    }
}
