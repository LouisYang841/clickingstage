// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import android.content.Context;
import android.graphics.*;
import android.view.View;

// A quiet illustrated sky behind the live GLES preview.
final class Backdrop extends View {
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private Shader sky;
    private static final float[][] STARS = {{.15f, .23f, 8}, {.29f, .13f, 4}, {.78f, .21f, 5},
        {.89f, .45f, 9}, {.16f, .61f, 5}, {.75f, .63f, 4}, {.36f, .25f, 3}, {.64f, .12f, 4}};
    Backdrop(Context c) {
        super(c);
    }
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        sky = new LinearGradient(0, 0, w * .5f, h, new int[] {0xffd5d9ff, 0xffeee6ff, 0xffffefdf}, null,
            Shader.TileMode.CLAMP);
    }
    void cloud(Canvas c, float x, float y, float s) {
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        shape.reset();
        shape.moveTo(-86, 0);
        shape.cubicTo(-86, -30, -66, -32, -53, -31);
        shape.cubicTo(-44, -83, 18, -79, 24, -33);
        shape.cubicTo(53, -39, 65, -20, 68, 0);
        shape.close();
        ink.setColor(0x84ffffff);
        c.drawPath(shape, ink);
        c.restore();
    }
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), u = Math.min(w, h) / 400;
        ink.setShader(sky);
        c.drawRect(0, 0, w, h, ink);
        ink.setShader(null);
        cloud(c, w * .04f, h * .45f, u);
        cloud(c, w * .97f, h * .34f, .78f * u);
        ink.setColor(0x6bffffff);
        c.drawOval(-w * .26f, h * .74f, w * .96f, h * 1.35f, ink);
        c.drawOval(w * .32f, h * .70f, w * 1.36f, h * 1.28f, ink);
        for (float[] star : STARS) {
            float x = w * star[0], y = h * star[1], r = u * star[2];
            ink.setColor(0xfaffffff);
            shape.reset();
            shape.moveTo(x, y - r);
            shape.quadTo(x, y, x + r, y);
            shape.quadTo(x, y, x, y + r);
            shape.quadTo(x, y, x - r, y);
            shape.quadTo(x, y, x, y - r);
            c.drawPath(shape, ink);
            c.drawCircle(x + 13 * u, y - 10 * u, 1.8f * u, ink);
        }
    }
}
