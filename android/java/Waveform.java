// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.graphics.*;
import android.view.View;
import java.util.Arrays;

// Keep only peak-to-peak levels, one column per 32 ms. Dots mark actual beat events.
final class Waveform extends View {
    private static final int COUNT = 96;
    private final float[] levels = new float[COUNT];
    private final boolean[] beats = new boolean[COUNT];
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int inset;
    private int cursor;
    private Shader gradient;

    Waveform(Home home) {
        super(home.a);
        inset = home.dp(10);
        setBackground(home.bg(0xfff4f2ff, 14));
        ink.setStrokeCap(Paint.Cap.ROUND);
    }

    void append(int range, boolean beat) {
        levels[cursor] = range / 255f;
        beats[cursor] = beat;
        cursor = (cursor + 1) % COUNT;
        invalidate();
    }

    void clear() {
        Arrays.fill(levels, 0);
        Arrays.fill(beats, false);
        cursor = 0;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        gradient = new LinearGradient(0, 0, w, 0, 0xffb0a5f5, Home.VIOLET, Shader.TileMode.CLAMP);
    }

    @Override protected void onDraw(Canvas canvas) {
        float mid = getHeight() * 0.5f;
        float step = (getWidth() - 2f * inset) / COUNT;
        if (step <= 0) return;
        ink.setShader(null);
        ink.setColor(0xffdcd7f7);
        ink.setStrokeWidth(Math.max(1f, step * 0.25f));
        canvas.drawLine(inset, mid, getWidth() - inset, mid, ink);
        ink.setStrokeWidth(step * 0.68f);
        ink.setShader(gradient);
        for (int i = 0; i < COUNT; i++) {
            float height = levels[(cursor + i) % COUNT] * (mid - inset);
            if (height <= 0) continue;
            float x = inset + (i + 0.5f) * step;
            canvas.drawLine(x, mid - height, x, mid + height, ink);
        }
        ink.setShader(null);
        ink.setColor(0xffdf5087);
        for (int i = 0; i < COUNT; i++) {
            if (beats[(cursor + i) % COUNT])
                canvas.drawCircle(inset + (i + 0.5f) * step, inset * 0.55f, inset * 0.22f, ink);
        }
    }
}
