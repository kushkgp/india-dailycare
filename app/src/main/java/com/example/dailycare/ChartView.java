package com.example.dailycare;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.List;

/** Small line chart, oldest value on the left, spaced by date, with gridlines and dashed target lines. */
public class ChartView extends View {
    private final List<int[]> series;
    private final int[] colors;
    private final int[] targets;
    /** Where each value sits from left (0) to right (1). */
    private final float[] at;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ChartView(Context c, List<int[]> series, float[] at, int[] colors, int[] targets) {
        super(c);
        this.at = at;
        this.series = series;
        this.colors = colors;
        this.targets = targets;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (int[] s : series) {
            for (int v : s) {
                min = Math.min(min, v);
                max = Math.max(max, v);
            }
        }
        if (min > max) return;
        for (int t : targets) {
            min = Math.min(min, t);
            max = Math.max(max, t);
        }
        min -= 10;
        max += 10;

        float density = getResources().getDisplayMetrics().density;
        float left = 36 * density;
        float right = getWidth() - 8 * density;
        float height = getHeight();

        paint.setTextSize(12 * density);
        paint.setStyle(Paint.Style.FILL);
        int muted = getContext().getColor(R.color.muted);
        paint.setColor(getContext().getColor(R.color.line));
        paint.setStrokeWidth(density);
        for (int i = 0; i <= 4; i++) {
            float y = i * (height - density) / 4;
            canvas.drawLine(left, y, right, y, paint);
        }
        for (int i = 0; i < targets.length; i++) {
            float y = y(targets[i], min, max, height);
            paint.setColor(muted);
            paint.setStrokeWidth(density);
            for (float x = left; x < right; x += 12 * density) {
                canvas.drawLine(x, y, Math.min(x + 6 * density, right), y, paint);
            }
            canvas.drawText(String.valueOf(targets[i]), 2 * density, y + 4 * density, paint);
        }
        for (int s = 0; s < series.size(); s++) {
            int[] values = series.get(s);
            paint.setColor(colors[s]);
            paint.setStrokeWidth(2.5f * density);
            for (int i = 0; i < values.length; i++) {
                float x = left + (right - left) * at[i];
                float y = y(values[i], min, max, height);
                canvas.drawCircle(x, y, (i == values.length - 1 ? 5 : 3) * density, paint);
                if (i > 0) canvas.drawLine(left + (right - left) * at[i - 1], y(values[i - 1], min, max, height),
                        x, y, paint);
            }
        }
    }

    private static float y(int value, int min, int max, float height) {
        return height - (value - min) * height / (max - min);
    }
}
