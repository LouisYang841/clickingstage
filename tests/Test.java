// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
public class Test {
    public void accept(int index, byte[] b) {}
    static native int verify();
    public static void main(String[] args) {
        if (Gesture.TAP.move(true, 1, -3) != Gesture.TAP
            || Gesture.TAP.move(true, 0, -8) != Gesture.TAP
            || Gesture.TAP.move(true, 28, -22) != Gesture.PAT
            || Gesture.TAP.move(true, -20, 1).move(true, 0, -40) != Gesture.PAT
            || Gesture.TAP.move(true, 2, 30) != Gesture.PAT
            || Gesture.TAP.move(false, 0, -25) != Gesture.PAT
            || Gesture.TAP.move(true, 3, -15).move(true, 80, 60) != Gesture.LIFT)
            throw new AssertionError("Gesture direction or lock");
        System.out.println("Gesture direction and lock passed");
        if (Motion.load(args[0], -1, new Test()) < 1 || verify() != 180)
            throw new AssertionError();
        System.out.println("180 frames passed");
    }
}
