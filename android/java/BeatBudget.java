// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

// The input hop is a reference for the display, never a reason to switch.
final class BeatBudget {
    static final int LIVE = 4, BEATNET = 2, SPECTRUM = 0;
    static final int FRAME_MS = 20;
    static int frameMs(int model) { return model == SPECTRUM ? 16 : FRAME_MS; }

    static boolean overLimit(int model, int hundredths) {
        return hundredths > frameMs(model) * 100;
    }

    private long nanos, count;

    BeatBudget(long nanos, long count) {
        if (count > 0 && nanos > 0) {
            this.nanos = nanos;
            this.count = count;
        }
    }

    synchronized void add(long elapsed) {
        if (elapsed <= 0) return;
        nanos += elapsed;
        count++;
    }

    synchronized long[] snapshot() { return new long[]{nanos, count}; }

    synchronized int averageHundredths() {
        return count == 0 ? -1 : (int)Math.round(nanos / (count * 10000.0));
    }
}
