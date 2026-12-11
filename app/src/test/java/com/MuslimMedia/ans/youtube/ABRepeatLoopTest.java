package com.MuslimMedia.ans.youtube;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ABRepeatLoopTest {
    @Test
    public void repeatsOnlyAfterBothMarkersAndTheEndIsReached() {
        ABRepeatLoop loop = new ABRepeatLoop();
        loop.markStart(1_000);

        assertFalse(loop.isEnabled());
        assertFalse(loop.markEnd(1_499));
        assertTrue(loop.markEnd(1_500));
        assertFalse(loop.shouldRestart(1_499));
        assertTrue(loop.shouldRestart(1_500));
    }

    @Test
    public void resettingStartAndClearingDisableThePreviousRange() {
        ABRepeatLoop loop = new ABRepeatLoop();
        loop.markStart(2_000);
        assertTrue(loop.markEnd(3_000));

        loop.markStart(5_000);
        assertFalse(loop.isEnabled());
        assertEquals(5_000, loop.getStartMs());
        assertFalse(loop.markEnd(4_000));
        assertFalse(loop.shouldRestart(10_000));

        loop.clear();
        assertFalse(loop.isEnabled());
    }
}
