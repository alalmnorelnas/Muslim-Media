// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/** On-device Spleeter voice separation for decoded PCM audio. */
@androidx.media3.common.util.UnstableApi
final class MusiclessAudioProcessor extends BaseAudioProcessor {
    private static final int WINDOW_FRAMES = MusiclessDsp.FRAMES;
    private static final int WINDOW_SAMPLES = WINDOW_FRAMES * MusiclessDsp.HOP;
    private static final int OVERLAP_SAMPLES = MusiclessDsp.OVERLAP;
    private final Context context;
    private final boolean enabled;
    private final float[] input = new float[WINDOW_SAMPLES * 2];
    private final float[] tail = new float[OVERLAP_SAMPLES * 2];
    private int filledSamples;
    private long sourceFrame;
    private double nextSample;
    private float previousLeft;
    private float previousRight;

    MusiclessAudioProcessor(Context context, boolean enabled) {
        this.context = context.getApplicationContext();
        this.enabled = enabled;
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat format) throws UnhandledAudioFormatException {
        if (!enabled) {
            return format;
        }
        if (format.encoding != C.ENCODING_PCM_16BIT
                || format.channelCount < 1 || format.channelCount > 2
                || format.sampleRate <= 0) {
            throw new UnhandledAudioFormatException(format);
        }
        return new AudioFormat(MusiclessDsp.RATE, 2, C.ENCODING_PCM_16BIT);
    }

    @Override
    public void queueInput(ByteBuffer buffer) {
        if (!enabled) {
            replaceOutputBuffer(buffer.remaining()).put(buffer).flip();
            return;
        }
        double step = inputAudioFormat.sampleRate / (double) MusiclessDsp.RATE;
        while (buffer.remaining() >= inputAudioFormat.bytesPerFrame) {
            float left = buffer.getShort() / 32768f;
            float right = inputAudioFormat.channelCount == 2 ? buffer.getShort() / 32768f : left;
            while (nextSample <= sourceFrame) {
                double fraction = sourceFrame == 0 ? 1 : nextSample - (sourceFrame - 1);
                input[filledSamples * 2] =
                        (float) (previousLeft + fraction * (left - previousLeft));
                input[filledSamples * 2 + 1] =
                        (float) (previousRight + fraction * (right - previousRight));
                filledSamples++;
                nextSample += step;
                if (filledSamples == WINDOW_SAMPLES) {
                    separate(WINDOW_SAMPLES - OVERLAP_SAMPLES);
                    return;
                }
            }
            previousLeft = left;
            previousRight = right;
            sourceFrame++;
        }
    }

    private void separate(int framesToOutput) {
        float[] separated;
        try {
            separated = MusiclessSeparator.separate(context, input);
        } catch (Exception failure) {
            throw new MusiclessSeparationException(failure);
        }
        for (int i = 0; i < OVERLAP_SAMPLES; i++) {
            float rise = (i + 0.5f) / OVERLAP_SAMPLES;
            for (int channel = 0; channel < 2; channel++) {
                int index = i * 2 + channel;
                separated[index] = tail[index] + separated[index] * rise;
            }
        }
        System.arraycopy(separated, (WINDOW_SAMPLES - OVERLAP_SAMPLES) * 2,
                tail, 0, tail.length);
        for (int i = 0; i < OVERLAP_SAMPLES; i++) {
            float fall = 1 - (i + 0.5f) / OVERLAP_SAMPLES;
            tail[i * 2] *= fall;
            tail[i * 2 + 1] *= fall;
        }

        ByteBuffer output = replaceOutputBuffer(framesToOutput * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < framesToOutput * 2; i++) {
            float sample = Math.max(-1, Math.min(1, separated[i]));
            output.putShort((short) (sample * 32767));
        }
        output.flip();
        System.arraycopy(input, (WINDOW_SAMPLES - OVERLAP_SAMPLES) * 2,
                input, 0, OVERLAP_SAMPLES * 2);
        filledSamples = OVERLAP_SAMPLES;
    }

    @Override
    protected void onQueueEndOfStream() {
        if (enabled && filledSamples > 0) {
            int remaining = filledSamples;
            java.util.Arrays.fill(input, filledSamples * 2, input.length, 0);
            separate((int) remaining);
        }
    }

    @Override
    protected void onFlush() {
        filledSamples = 0;
        sourceFrame = 0;
        nextSample = 0;
        previousLeft = previousRight = 0;
        java.util.Arrays.fill(input, 0);
        java.util.Arrays.fill(tail, 0);
    }
}

final class MusiclessSeparator {
    private static OrtSession vocals;
    private static OrtSession accompaniment;
    private static volatile boolean ready;
    private static boolean loading;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(
            runnable -> new Thread(runnable, "musicless-engine"));
    private static final List<PreloadCallback> callbacks = new ArrayList<>();

    interface PreloadCallback {
        void onReady();
        void onFailure(Exception failure);
    }

    private MusiclessSeparator() {
    }

    static boolean isReady() {
        return ready;
    }

    static void preload(Context context, PreloadCallback callback) {
        synchronized (MusiclessSeparator.class) {
            if (ready) {
                MAIN.post(callback::onReady);
                return;
            }
            callbacks.add(callback);
            if (loading) {
                return;
            }
            loading = true;
        }
        LOADER.execute(() -> {
            Exception failure = null;
            try {
                MusiclessModels.get(context).awaitReady();
                ensureSessions(MusiclessModels.get(context));
                ready = true;
            } catch (Exception error) {
                failure = error;
            }
            List<PreloadCallback> completed;
            synchronized (MusiclessSeparator.class) {
                loading = false;
                completed = new ArrayList<>(callbacks);
                callbacks.clear();
            }
            Exception result = failure;
            for (PreloadCallback listener : completed) {
                MAIN.post(() -> {
                    if (result == null) {
                        listener.onReady();
                    } else {
                        listener.onFailure(result);
                    }
                });
            }
        });
    }

    static synchronized float[] separate(Context context, float[] samples) throws Exception {
        MusiclessModels models = MusiclessModels.get(context);
        models.awaitReady();
        ensureSessions(models);

        MusiclessDsp dsp = new MusiclessDsp(MusiclessDsp.FRAMES);
        float[][] analysis = dsp.analyze(samples);
        int frames = MusiclessDsp.FRAMES;
        float[] mask = new float[2 * frames * MusiclessDsp.BINS];
        try (OnnxTensor input = OnnxTensor.createTensor(
                OrtEnvironment.getEnvironment(), FloatBuffer.wrap(analysis[1]),
                new long[] {2, 1, frames, MusiclessDsp.BINS})) {
            try (OrtSession.Result voiceResult = vocals.run(Collections.singletonMap(
                    vocals.getInputNames().iterator().next(), input))) {
                ((OnnxTensor) voiceResult.get(0)).getFloatBuffer().get(mask);
            }
            try (OrtSession.Result musicResult = accompaniment.run(Collections.singletonMap(
                    accompaniment.getInputNames().iterator().next(), input))) {
                FloatBuffer music = ((OnnxTensor) musicResult.get(0)).getFloatBuffer();
                for (int i = 0; i < mask.length; i++) {
                    mask[i] = (mask[i] + 5e-11f) / (mask[i] + 2 * music.get() + 1e-10f);
                }
            }
        }
        return dsp.synthesize(analysis[0], mask);
    }

    private static void ensureSessions(MusiclessModels models) throws Exception {
        if (vocals != null && accompaniment != null) {
            return;
        }
        OrtEnvironment environment = OrtEnvironment.getEnvironment();
        environment.setTelemetry(false);
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(2);
            options.setInterOpNumThreads(1);
            options.setCPUArenaAllocator(false);
            options.setMemoryPatternOptimization(false);
            options.addConfigEntry("session.intra_op.allow_spinning", "0");
            options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
            options.setSymbolicDimensionValue("num_splits", 1);
            vocals = environment.createSession(models.modelPath(0), options);
            accompaniment = environment.createSession(models.modelPath(1), options);
        } catch (Exception | LinkageError failure) {
            if (vocals != null) {
                vocals.close();
                vocals = null;
            }
            throw failure;
        }
    }
}

final class MusiclessSeparationException extends RuntimeException {
    MusiclessSeparationException(Throwable cause) {
        super("تعذّر فصل الموسيقى عن الصوت", cause);
    }
}
