// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

final class PcmWindow {
    // Keep a 1024-sample FFT window with 256 samples of overlap. Round to
    // unsigned 8-bit for the shared analyzer, preserving exact silence at 128.
    static void append(byte[] window, short[] hop) {
        int overlap = window.length - hop.length;
        System.arraycopy(window, hop.length, window, 0, overlap);
        for (int i = 0; i < hop.length; i++)
            window[overlap + i] = (byte)Math.min(255, 128 + ((hop[i] + 128) >> 8));
    }
}
