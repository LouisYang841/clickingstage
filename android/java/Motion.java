// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
final class Motion {
    static {
        System.loadLibrary("motion");
    }
    private static native byte[] takeDetail();
    static IllegalStateException failure(String step, int code) {
        byte[] raw = takeDetail();
        String message = raw == null ? "No additional native diagnostics"
                                     : new String(raw, java.nio.charset.StandardCharsets.UTF_8);
        return new IllegalStateException(step + " (" + code + ")\n" + message);
    }
    static native int load(String folder, int choice, Object receiver);
    static native int remove(String folder, byte[] id);
    static native void setDynamics(int durationMs, int searchMs, int bass);
    static native void resetAnalyzer();
    static native int neural(short[] pcm, int model, int filter, int sensitivity, int offset, float[] beat);
    static native int analyze(byte[] wave, int rate, long tick, int sensitivity, int suppression, int offset, float[] beat);
    static native void beat(float strength, float interval, float amplitude,
                            int bpm, float rms, float downbeat, boolean filtered);
    static native int init(int pixels, int mask);
    static native boolean draw(int pixels, int dx, int dy);
    static native void event(Object receiver, int code, float x, float y);
}
