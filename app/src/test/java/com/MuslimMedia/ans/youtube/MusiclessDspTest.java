package com.MuslimMedia.ans.youtube;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class MusiclessDspTest {
    @Test
    public void analysisAndSynthesisProduceFiniteStereoWindow() {
        MusiclessDsp dsp = new MusiclessDsp(MusiclessDsp.FRAMES);
        float[] input = new float[MusiclessDsp.FRAMES * MusiclessDsp.HOP * 2];
        for (int i = 0; i < input.length; i++) {
            input[i] = (float) Math.sin(i * 0.013);
        }

        float[][] analysis = dsp.analyze(input);
        float[] mask = new float[2 * MusiclessDsp.FRAMES * MusiclessDsp.BINS];
        java.util.Arrays.fill(mask, 1);
        float[] output = dsp.synthesize(analysis[0], mask);

        assertEquals(input.length, output.length);
        for (float sample : output) {
            assertFalse(Float.isNaN(sample));
            assertFalse(Float.isInfinite(sample));
        }
    }
}
