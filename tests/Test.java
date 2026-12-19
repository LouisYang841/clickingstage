// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
public class Test {
    public void accept(int index, byte[] b) {}
    static native int verify();
    public static void main(String[] args) {
        if (Motion.load(args[0], -1, new Test()) < 1 || verify() != 180)
            throw new AssertionError();
        System.out.println("180 frames passed");
    }
}
