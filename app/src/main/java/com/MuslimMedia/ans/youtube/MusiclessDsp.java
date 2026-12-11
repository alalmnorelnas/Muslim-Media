// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

/** STFT analysis and overlap-add synthesis for the Spleeter voice-separation models. */
final class MusiclessDsp {
    static final int RATE = 44100;
    static final int FFT = 4096;
    static final int HOP = 1024;
    static final int BINS = 1024;
    static final int FRAMES = 64;
    static final int OVERLAP = 2 * HOP;
    private final int frames;
    private final int window;

    private final double[] hann = new double[FFT];
    private final double[] real = new double[FFT];
    private final double[] imaginary = new double[FFT];
    private final float[] spectrum;
    private final float[] magnitude;
    private final float[][] analysis;
    private final double[] output;
    private final double[] weights;
    private final float[] result;

    MusiclessDsp(int frames) {
        this.frames = frames;
        window = frames * HOP;
        spectrum = new float[2 * (frames + 1) * BINS * 2];
        magnitude = new float[2 * frames * BINS];
        analysis = new float[][] {spectrum, magnitude};
        output = new double[window * 2];
        weights = new double[window];
        result = new float[window * 2];
        for (int i = 0; i < FFT; i++) {
            hann[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / FFT);
        }
        for (int frame = 0; frame <= frames; frame++) {
            for (int i = 0; i < FFT; i++) {
                int sample = frame * HOP - FFT / 2 + i;
                if (sample >= 0 && sample < window) {
                    weights[sample] += hann[i] * hann[i];
                }
            }
        }
    }

    float[][] analyze(float[] audio) {
        double sumSquares = 0;
        for (float sample : audio) {
            sumSquares += sample * sample;
        }
        double gain = Math.max(1 / Math.pow(10, 1.5), Math.min(Math.pow(10, 1.5),
                Math.pow(10, -1.2) / (Math.sqrt(sumSquares / audio.length) + 1e-9)));
        for (int channel = 0; channel < 2; channel++) {
            for (int frame = 0; frame <= frames; frame++) {
                for (int i = 0; i < FFT; i++) {
                    int sample = frame * HOP - FFT / 2 + i;
                    sample = sample < 0 ? -sample
                            : sample >= window ? 2 * (window - 1) - sample : sample;
                    real[i] = audio[sample * 2 + channel] * hann[i];
                    imaginary[i] = 0;
                }
                fft(false);
                for (int bin = 0; bin < BINS; bin++) {
                    int index = (channel * (frames + 1) + frame) * BINS + bin;
                    spectrum[index * 2] = (float) real[bin];
                    spectrum[index * 2 + 1] = (float) imaginary[bin];
                    if (frame < frames) {
                        magnitude[(channel * frames + frame) * BINS + bin] =
                                (float) (Math.hypot(real[bin], imaginary[bin]) * gain);
                    }
                }
            }
        }
        return analysis;
    }

    float[] synthesize(float[] spectrum, float[] mask) {
        java.util.Arrays.fill(output, 0);
        for (int channel = 0; channel < 2; channel++) {
            for (int frame = 0; frame <= frames; frame++) {
                java.util.Arrays.fill(real, 0);
                java.util.Arrays.fill(imaginary, 0);
                for (int bin = 0; bin < BINS; bin++) {
                    int index = (channel * (frames + 1) + frame) * BINS + bin;
                    float gain = mask[(channel * frames + Math.min(frame, frames - 1)) * BINS + bin];
                    real[bin] = spectrum[index * 2] * gain;
                    imaginary[bin] = spectrum[index * 2 + 1] * gain;
                    if (bin > 0) {
                        real[FFT - bin] = real[bin];
                        imaginary[FFT - bin] = -imaginary[bin];
                    }
                }
                fft(true);
                for (int i = 0; i < FFT; i++) {
                    int sample = frame * HOP - FFT / 2 + i;
                    if (sample >= 0 && sample < window) {
                        output[sample * 2 + channel] += real[i] / FFT * hann[i];
                    }
                }
            }
        }
        for (int i = 0; i < window; i++) {
            double weight = weights[i] > 1e-11 ? weights[i] : 1;
            result[i * 2] = (float) (output[i * 2] / weight);
            result[i * 2 + 1] = (float) (output[i * 2 + 1] / weight);
        }
        return result;
    }

    private void fft(boolean inverse) {
        for (int i = 1, j = 0; i < FFT; i++) {
            int bit = FFT >> 1;
            for (; (j & bit) != 0; bit >>= 1) {
                j ^= bit;
            }
            j ^= bit;
            if (i < j) {
                double value = real[i];
                real[i] = real[j];
                real[j] = value;
                value = imaginary[i];
                imaginary[i] = imaginary[j];
                imaginary[j] = value;
            }
        }
        for (int size = 2; size <= FFT; size <<= 1) {
            double angle = (inverse ? 2 : -2) * Math.PI / size;
            double stepReal = Math.cos(angle);
            double stepImaginary = Math.sin(angle);
            for (int start = 0; start < FFT; start += size) {
                double factorReal = 1;
                double factorImaginary = 0;
                for (int j = 0; j < size / 2; j++) {
                    int a = start + j;
                    int b = a + size / 2;
                    double tempReal = real[b] * factorReal - imaginary[b] * factorImaginary;
                    double tempImaginary = real[b] * factorImaginary + imaginary[b] * factorReal;
                    real[b] = real[a] - tempReal;
                    imaginary[b] = imaginary[a] - tempImaginary;
                    real[a] += tempReal;
                    imaginary[a] += tempImaginary;
                    double nextReal = factorReal * stepReal - factorImaginary * stepImaginary;
                    factorImaginary = factorReal * stepImaginary + factorImaginary * stepReal;
                    factorReal = nextReal;
                }
            }
        }
    }
}
