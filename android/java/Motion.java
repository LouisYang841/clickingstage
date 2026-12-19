// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
final class Motion {
    static {
        System.loadLibrary("motion");
    }
    static native int load(String folder, int choice, Object receiver);
    static native int remove(String folder, byte[] id);
    static native int init(int pixels, int mask);
    static native boolean draw(int pixels, int dx, int dy);
    static native void event(Object receiver, int code, float x, float y);
}
