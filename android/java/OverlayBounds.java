// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

final class OverlayBounds {
    // Rotation can end a lift without another MOVE. Check the current display
    // before saving the position, even if the display callback is still queued.
    static boolean recheckOnEnd(Gesture gesture, boolean displayChanged) {
        return displayChanged || gesture == Gesture.LIFT;
    }

    // Constrain the centre of the touch target, never the padded GL surface.
    static int position(int desired, int extent, int base) {
        int half = base / 2;
        return Math.max(-half, Math.min(extent - (base - half), desired));
    }
}
