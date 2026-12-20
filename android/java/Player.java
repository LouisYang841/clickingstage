// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
import static android.opengl.EGL14.*;

import android.graphics.SurfaceTexture;
import android.opengl.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.nio.charset.StandardCharsets;
final class Player extends FrameLayout implements TextureView.SurfaceTextureListener {
    final Lab host;
    final TextureView screen;
    final boolean overlay;
    final TextView speech;
    final int mask, ms, base, padX, padY, span;
    // The extra pixels are drawing space only. Keep the original touch target.
    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (overlay && Build.VERSION.SDK_INT >= 35) {
            post(() -> {
                if (!isAttachedToWindow())
                    return;
                android.view.AttachedSurfaceControl root = getRootSurfaceControl();
                if (root != null)
                    root.setTouchableRegion(
                        new android.graphics.Region(padX, padY, padX + base, padY + base));
            });
        }
    }
    Handler worker;
    final Runnable hide = () -> hideBubble();
    void hideBubble() {
        speech.setVisibility(INVISIBLE);
    }
    public void accept(int i, byte[] data) {
        String text = new String(data, StandardCharsets.UTF_8);
        post(() -> {
            speech.setText(text);
            speech.setVisibility(VISIBLE);
            removeCallbacks(hide);
            postDelayed(hide, ms);
        });
    }
    void beat(float strength, float interval, float amplitude) {
        Handler h = worker;
        if (h != null)
            h.post(() -> Reports.guard(host, host.tr(R.string.music_error),
                () -> Motion.beat(strength, interval, amplitude)));
    }

    void event(int code, float x, float y) {
        Handler h = worker;
        if (h != null)
            h.post(()
                       -> Reports.guard(
                           getContext(), host.tr(R.string.interact_failed), () -> Motion.event(this, code, x, y)));
    }
    Player(Lab ctx, int flags, int duration, int basePixels, boolean overlay) {
        super(ctx);
        host = ctx;
        this.overlay = overlay;
        mask = flags;
        ms = Math.min(10000, Math.max(500, duration));
        screen = new TextureView(ctx);
        screen.setOpaque(false);
        screen.setSurfaceTextureListener(this);
        base = basePixels;
        padX = Math.round(base * (overlay ? 90f : 56f) / 220);
        padY = overlay ? Math.round(base * 64f / 220) : padX;
        span = base + 2 * padX;
        LayoutParams sp = new LayoutParams(span, span, Gravity.TOP | Gravity.LEFT);
        addView(screen, sp);
        speech = new TextView(ctx);
        speech.setTextSize(13);
        speech.setMaxLines(4);
        speech.setTextColor(0xffffffff);
        speech.setGravity(Gravity.CENTER);
        int pad = (int) (getResources().getDisplayMetrics().density * 5);
        speech.setPadding(pad * 2, pad, pad * 2, pad);
        android.graphics.drawable.GradientDrawable bg =
            new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xf0183756);
        bg.setCornerRadius(pad * 2);
        speech.setBackground(bg);
        LayoutParams label = new LayoutParams(base, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        label.topMargin = padY;
        addView(speech, label);
        hideBubble();
    }
    class Session implements Choreographer.FrameCallback {
        final SurfaceTexture surface;
        final int size;
        EGLDisplay display;
        EGLContext context;
        EGLSurface window;
        Choreographer clock;
        Session(SurfaceTexture s, int n) {
            surface = s;
            size = n;
        }
        volatile boolean detached;
        IllegalStateException eglError(String step) {
            return new IllegalStateException(
                step + " (EGL 0x" + Integer.toHexString(eglGetError()) + ")");
        }
        void fail(Throwable problem) {
            if (detached)
                return;
            Reports.error(getContext(), overlay ? host.tr(R.string.render_failed) : host.tr(R.string.preview_failed), problem);
            post(() -> {
                if (session != this)
                    return;
                speech.setText(host.tr(R.string.reload));
                speech.setVisibility(VISIBLE);
            });
        }
        void start() {
            display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
            int[] tmp = new int[2];
            if (!eglInitialize(display, tmp, 0, tmp, 1))
                throw eglError("eglInitialize");
            EGLConfig[] cfg = new EGLConfig[1];
            int[] attrs = {EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
                EGL_RENDERABLE_TYPE, 64, EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_NONE};
            if (!eglChooseConfig(display, attrs, 0, cfg, 0, 1, tmp, 0) || tmp[0] < 1)
                throw eglError("eglChooseConfig GLES 3");
            context = eglCreateContext(display, cfg[0], EGL_NO_CONTEXT,
                new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE}, 0);
            if (context == EGL_NO_CONTEXT)
                throw eglError("eglCreateContext");
            window = eglCreateWindowSurface(display, cfg[0], surface, new int[] {EGL_NONE}, 0);
            if (window == EGL_NO_SURFACE)
                throw eglError("eglCreateWindowSurface");
            if (!eglMakeCurrent(display, window, window, context))
                throw eglError("eglMakeCurrent");
            int result = Motion.init(base, mask);
            if (result != 0)
                throw Motion.failure("Clickling GL", result);
            clock = Choreographer.getInstance();
            clock.postFrameCallback(this);
        }
        public void doFrame(long frameTimeNanos) {
            if (detached)
                return;
            try {
                if (Motion.draw(size, padX, padY))
                    Motion.event(Player.this, 7, 0, 0);
                if (!eglSwapBuffers(display, window))
                    throw eglError("eglSwapBuffers");
                clock.postFrameCallback(this);
            } catch (RuntimeException | LinkageError e) {
                fail(e);
            }
        }
        void close() {
            if (clock != null)
                clock.removeFrameCallback(this);
            if (display != null) {
                eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
                if (window != null)
                    eglDestroySurface(display, window);
                if (context != null)
                    eglDestroyContext(display, context);
                eglReleaseThread();
                eglTerminate(display);
            }
            surface.release();
            Looper.myLooper().quit();
        }
    }
    Session session;
    public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
        HandlerThread thread = new HandlerThread("Clickling-GL");
        thread.start();
        worker = new Handler(thread.getLooper());
        Session run = new Session(s, Math.min(w, h));
        session = run;
        worker.post(() -> {
            try {
                run.start();
            } catch (RuntimeException | LinkageError e) {
                run.fail(e);
            }
        });
    }
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        Session run = session;
        run.detached = true;
        worker.post(run::close);
        worker = null;
        session = null;
        return false;
    }
    public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
    public void onSurfaceTextureUpdated(SurfaceTexture s) {}
}
