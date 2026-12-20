// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

import java.util.Arrays;

public class PcmWindowTest {
    public static void main(String[] args) {
        byte[] window = new byte[1024];
        short[] hop = new short[768];
        Arrays.fill(window, (byte)128);
        PcmWindow.append(window, hop);
        for (byte b : window) assert (b & 255) == 128;
        hop[512] = Short.MIN_VALUE;
        hop[513] = Short.MAX_VALUE;
        hop[767] = -256;
        PcmWindow.append(window, hop);
        assert (window[768] & 255) == 0 && (window[769] & 255) == 255;
        Arrays.fill(hop, (short)0);
        PcmWindow.append(window, hop);
        assert (window[0] & 255) == 0 && (window[1] & 255) == 255;
        assert (window[255] & 255) == 127;
        for (int i = 256; i < 1024; i++) assert (window[i] & 255) == 128;
    }
}
