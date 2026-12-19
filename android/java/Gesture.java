// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

enum Gesture {
    TAP, PAT, LIFT;

    // Deltas are in dp from ACTION_DOWN. Keep the chosen gesture until release.
    Gesture move(boolean overlay, float dx, float dy) {
        if (this != TAP || Math.hypot(dx, dy) <= 5)
            return this;
        if (!overlay || -dy <= 1.4f * Math.abs(dx))
            return PAT;
        // Allow a little more travel before moving the entire window.
        return -dy >= 10 ? LIFT : TAP;
    }
}
