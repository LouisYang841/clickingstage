// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;
public class Test {
    public void accept(int index, byte[] b) {}
    static native int verify();
    public static void main(String[] args) {
        if (Gesture.TAP.move(true, 1, -3) != Gesture.TAP || Gesture.TAP.move(true, 0, -8) != Gesture.TAP
            || Gesture.TAP.move(true, 28, -22) != Gesture.PAT
            || Gesture.TAP.move(true, -20, 1).move(true, 0, -40) != Gesture.PAT
            || Gesture.TAP.move(true, 2, 30) != Gesture.PAT
            || Gesture.TAP.move(false, 0, -25) != Gesture.PAT
            || Gesture.TAP.move(true, 3, -15).move(true, 80, 60) != Gesture.LIFT)
            throw new AssertionError("Gesture direction or lock");
        System.out.println("Gesture direction and lock passed");
        for (int extent : new int[]{3000, 2120, 1080}) {
            for (int size : new int[]{250, 499, 748}) {
                int left = OverlayBounds.position(-5000, extent, size);
                int right = OverlayBounds.position(5000, extent, size);
                if (left != -(size/2) || extent - right != size - size/2
                    || OverlayBounds.position(0, extent, size) != 0
                    || OverlayBounds.position(extent-size, extent, size) != extent-size)
                    throw new AssertionError("Overlay edge or visible touch area");
            }
        }
        System.out.println("Full display edges and offscreen limits passed");
        // Rotate after the last MOVE, then release or cancel at the old right edge.
        Gesture lifted = Gesture.TAP.move(true, 0, -20);
        for (boolean notified : new boolean[]{true, false}) {
            int x = OverlayBounds.position(2750, 3000, 500);
            if (OverlayBounds.recheckOnEnd(lifted, notified))
                x = OverlayBounds.position(x, 2120, 500);
            if (x != 1870) throw new AssertionError("Lift ended outside rotated display");
        }
        for (Gesture other : new Gesture[]{Gesture.TAP, Gesture.PAT}) {
            if (!OverlayBounds.recheckOnEnd(other, true) || OverlayBounds.recheckOnEnd(other, false))
                throw new AssertionError("Unexpected bounds refresh for " + other);
        }
        System.out.println("Rotation without a final move passed");
        if (!new java.io.File(args[0]).mkdir())
            throw new AssertionError("Tests require a fresh directory");
        if (Motion.load(args[0], -1, new Test()) < 1 || verify() != 180)
            throw new AssertionError();
        System.out.println("180 frames passed");
        java.nio.file.Path input = java.nio.file.Paths.get(args[0], "input.cvclk");
        try {
            java.nio.file.Files.write(input, "bad input".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            int code = Motion.load(args[0], -2, new Test());
            String reason = Motion.failure("import",code).getMessage();
            if (code != -3 || !reason.contains("Clickling import failed") || !reason.contains("cvclk")
                || Motion.failure("import",code).getMessage().contains("cvclk"))
                throw new AssertionError(reason);
            System.out.println("Invalid package preserved original JNI error once");
        } catch (java.io.IOException e) { throw new AssertionError(e); }
        java.io.File chars = new java.io.File(args[0], "characters");
        String[] ids = chars.list();
        if (ids == null || ids.length != 1)
            throw new AssertionError("Isolated smoke store");
        byte[] id = ids[0].getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (Motion.remove(args[0], id) != 1 || Motion.remove(args[0], id) >= 0
            || Motion.load(args[0], -1, new Test()) < 1)
            throw new AssertionError("Delete");
        System.out.println("JNI delete and resume passed");
    }
}
