// SPDX-License-Identifier: GPL-3.0-or-later
package local.whalelab;

public class BeatBudgetTest {
    public static void main(String[] args) {
        assert !BeatBudget.overLimit(BeatBudget.LIVE, -1);
        assert !BeatBudget.overLimit(BeatBudget.BEATNET, 2000);
        assert BeatBudget.overLimit(BeatBudget.LIVE, 2001);
        assert !BeatBudget.overLimit(BeatBudget.SPECTRUM, 1600);
        assert BeatBudget.overLimit(BeatBudget.SPECTRUM, 1601);
        BeatBudget live = new BeatBudget(0, 0);
        BeatBudget beatNet = new BeatBudget(0, 0);
        assert live.averageHundredths() == -1;
        live.add(0);
        live.add(10_000_000);
        live.add(50_000_000);
        assert live.averageHundredths() == 3000;
        assert beatNet.averageHundredths() == -1;
        long[] saved = live.snapshot();
        BeatBudget restored = new BeatBudget(saved[0], saved[1]);
        restored.add(15_000_000);
        assert restored.averageHundredths() == 2500;
        beatNet.add(456_000);
        assert beatNet.averageHundredths() == 46;
        for (int i = 0; i < 200; i++) live.add(40_000_000);
        assert live.averageHundredths() > 2000;
    }
}
