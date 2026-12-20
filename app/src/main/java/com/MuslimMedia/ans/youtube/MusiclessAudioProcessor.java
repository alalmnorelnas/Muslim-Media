// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.MuslimMedia.ans.crash.CrashReporter;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * فصل الصوت البشري عن الموسيقى (Spleeter) على الجهاز.
 *
 * التغيير الجوهري: الفصل كان يُنفَّذ داخل queueInput على خيط التشغيل نفسه (الذي يرسم الفيديو أيضًا)،
 * فيتجمّد الفيديو لحظة كل نافذة (~1.4 ثانية). الآن تُرسَل كل نافذة إلى خيط خلفي،
 * ويقرأ المشغّل النتائج الجاهزة فقط، مع هامش استباق (عدة نوافذ) لامتصاص تذبذب سرعة المعالجة.
 */
@androidx.media3.common.util.UnstableApi
final class MusiclessAudioProcessor extends BaseAudioProcessor {
    private static final int WINDOW_FRAMES = MusiclessDsp.FRAMES;
    private static final int WINDOW_SAMPLES = WINDOW_FRAMES * MusiclessDsp.HOP;
    private static final int OVERLAP_SAMPLES = MusiclessDsp.OVERLAP;
    /** أقصى عدد نوافذ قيد المعالجة أو الجاهزة وغير المستهلكة (~1.44 ثانية لكل نافذة). */
    private static final int MAX_OUTSTANDING = 4;
    private static final int STATS_EVERY_WINDOWS = 8;

    /** حالة جلسة تشغيل واحدة؛ تُستبدل عند seek/flush فتُهمَل نتائج الجلسة القديمة. */
    private static final class Session {
        final ConcurrentLinkedQueue<ByteBuffer> ready = new ConcurrentLinkedQueue<>();
        final AtomicInteger outstanding = new AtomicInteger();
        /** ذيل التداخل بين النوافذ؛ يملكه الخيط الخلفي فقط. */
        final float[] tail = new float[OVERLAP_SAMPLES * 2];
        volatile boolean cancelled;
        volatile Throwable failure;
        long windows;
        long totalNanos;
    }

    private final Context context;
    private final boolean enabled;
    private final float[] input = new float[WINDOW_SAMPLES * 2];
    private int filledSamples;
    private long sourceFrame;
    private double nextSample;
    private float previousLeft;
    private float previousRight;
    private boolean endQueued;
    private volatile Session session = new Session();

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
            // تمرير مباشر. مخزن فاضٍ = لا شيء نفعله: replaceOutputBuffer(0) يرجّع نفس EMPTY_BUFFER
            // المشترك فيصير put(buffer) من المخزن إلى نفسه (IllegalArgumentException).
            if (buffer.hasRemaining()) {
                replaceOutputBuffer(buffer.remaining()).put(buffer).flip();
            }
            return;
        }
        checkFailure();
        double step = inputAudioFormat.sampleRate / (double) MusiclessDsp.RATE;
        while (buffer.remaining() >= inputAudioFormat.bytesPerFrame) {
            if (filledSamples == WINDOW_SAMPLES
                    && !submitWindow(WINDOW_SAMPLES - OVERLAP_SAMPLES, false)) {
                return; // الخيط الخلفي متأخر: نترك الباقي في المخزن ليُعاد إرساله لاحقًا
            }
            float left = buffer.getShort() / 32768f;
            float right = inputAudioFormat.channelCount == 2 ? buffer.getShort() / 32768f : left;
            while (nextSample <= sourceFrame && filledSamples < WINDOW_SAMPLES) {
                double fraction = sourceFrame == 0 ? 1 : nextSample - (sourceFrame - 1);
                input[filledSamples * 2] =
                        (float) (previousLeft + fraction * (left - previousLeft));
                input[filledSamples * 2 + 1] =
                        (float) (previousRight + fraction * (right - previousRight));
                filledSamples++;
                nextSample += step;
            }
            previousLeft = left;
            previousRight = right;
            sourceFrame++;
        }
    }

    /**
     * يرسل النافذة الحالية للمعالجة الخلفية.
     *
     * @param force إرسال دون التحقق من الحد الأقصى (نهاية التيار)
     * @return false إذا كان هناك عدد كبير من النوافذ غير المستهلكة (ضغط عكسي)
     */
    private boolean submitWindow(int framesToOutput, boolean force) {
        final Session current = session;
        if (!force && current.outstanding.get() >= MAX_OUTSTANDING) {
            return false;
        }
        final float[] window = input.clone();
        current.outstanding.incrementAndGet();
        MusiclessSeparator.WORKER.execute(() -> processWindow(current, window, framesToOutput));
        // الجزء المتداخل يبقى في بداية النافذة التالية
        System.arraycopy(input, (WINDOW_SAMPLES - OVERLAP_SAMPLES) * 2,
                input, 0, OVERLAP_SAMPLES * 2);
        filledSamples = OVERLAP_SAMPLES;
        return true;
    }

    /** يعمل على الخيط الخلفي. */
    private void processWindow(Session current, float[] window, int framesToOutput) {
        if (current.cancelled) {
            current.outstanding.decrementAndGet();
            return;
        }
        try {
            long start = System.nanoTime();
            float[] separated = MusiclessSeparator.separate(context, window);
            float[] tail = current.tail;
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
            ByteBuffer output = ByteBuffer.allocateDirect(framesToOutput * 4)
                    .order(ByteOrder.nativeOrder());
            for (int i = 0; i < framesToOutput * 2; i++) {
                float sample = Math.max(-1, Math.min(1, separated[i]));
                output.putShort((short) (sample * 32767));
            }
            output.flip();
            if (current.cancelled) {
                current.outstanding.decrementAndGet();
            } else {
                current.ready.add(output);
            }
            recordTiming(current, System.nanoTime() - start);
        } catch (Throwable failure) {
            current.failure = failure;
            current.outstanding.decrementAndGet();
        }
    }

    /** يسجّل سرعة المعالجة في تقرير الأخطاء: إن تجاوز الزمن 1.0 فالجهاز أبطأ من التشغيل الفعلي. */
    private static void recordTiming(Session current, long nanos) {
        current.windows++;
        current.totalNanos += nanos;
        if (current.windows % STATS_EVERY_WINDOWS == 0) {
            double averageMs = current.totalNanos / 1e6 / current.windows;
            double audioMs = (WINDOW_SAMPLES - OVERLAP_SAMPLES) * 1000.0 / MusiclessDsp.RATE;
            CrashReporter.breadcrumb(String.format(java.util.Locale.US,
                    "musicless: معالجة النافذة %.0f ms لكل %.0f ms صوت (نسبة %.2f%s)",
                    averageMs, audioMs, averageMs / audioMs,
                    averageMs > audioMs ? " > 1 = أبطأ من التشغيل الفعلي" : ""));
        }
    }

    private void checkFailure() {
        Throwable failure = session.failure;
        if (failure != null) {
            session.failure = null;
            throw new MusiclessSeparationException(failure);
        }
    }

    @Override
    public ByteBuffer getOutput() {
        if (!enabled) {
            return super.getOutput();
        }
        checkFailure();
        Session current = session;
        ByteBuffer next = current.ready.poll();
        if (next == null) {
            return EMPTY_BUFFER;
        }
        current.outstanding.decrementAndGet();
        return next;
    }

    @Override
    public boolean isEnded() {
        if (!enabled) {
            return super.isEnded();
        }
        Session current = session;
        return endQueued && current.outstanding.get() == 0 && current.ready.isEmpty();
    }

    @Override
    protected void onQueueEndOfStream() {
        if (!enabled) {
            return;
        }
        endQueued = true;
        if (filledSamples == WINDOW_SAMPLES) {
            submitWindow(WINDOW_SAMPLES - OVERLAP_SAMPLES, true);
        }
        if (filledSamples > 0) {
            int remaining = filledSamples;
            java.util.Arrays.fill(input, filledSamples * 2, input.length, 0);
            submitWindow(remaining, true);
        }
    }

    @Override
    protected void onFlush() {
        session.cancelled = true;
        session = new Session();
        endQueued = false;
        filledSamples = 0;
        sourceFrame = 0;
        nextSample = 0;
        previousLeft = previousRight = 0;
        java.util.Arrays.fill(input, 0);
    }
}

final class MusiclessSeparator {
    /** خيط خلفي واحد: الفصل ثقيل ومتسلسل، ولا يجوز أن يحجز خيط تشغيل الفيديو. */
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND);
            runnable.run();
        }, "musicless-worker");
        thread.setDaemon(true);
        return thread;
    });

    private static OrtSession vocals;
    private static OrtSession accompaniment;
    private static volatile boolean ready;
    private static boolean loading;
    /** تُعاد استخدامها بين النوافذ لتجنّب تخصيص ملايين البايتات كل ~1.4 ثانية (كان يسبب GC متكرر). */
    private static MusiclessDsp dsp;
    private static float[] maskBuffer;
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

    /** النتيجة مصفوفة مشتركة تُستبدل في الاستدعاء التالي؛ استهلكها قبل الاستدعاء الجديد. */
    static synchronized float[] separate(Context context, float[] samples) throws Exception {
        MusiclessModels models = MusiclessModels.get(context);
        models.awaitReady();
        ensureSessions(models);

        if (dsp == null) {
            dsp = new MusiclessDsp(MusiclessDsp.FRAMES);
        }
        float[][] analysis = dsp.analyze(samples);
        int frames = MusiclessDsp.FRAMES;
        int maskSize = 2 * frames * MusiclessDsp.BINS;
        if (maskBuffer == null || maskBuffer.length != maskSize) {
            maskBuffer = new float[maskSize];
        }
        float[] mask = maskBuffer;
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
        // بعد نقل المعالجة لخيط خلفي صار آمنًا استخدام أنوية أكثر دون تجميد الواجهة
        int threads = Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
        try (OrtSession.SessionOptions options = new OrtSession.SessionOptions()) {
            options.setIntraOpNumThreads(threads);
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
