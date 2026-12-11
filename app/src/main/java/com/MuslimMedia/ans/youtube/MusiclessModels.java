// SPDX-License-Identifier: GPL-3.0-or-later
package com.MuslimMedia.ans.youtube;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

/** Downloads and verifies the open Spleeter voice/accompaniment models on first use. */
final class MusiclessModels {
    enum Status { NOT_DOWNLOADED, DOWNLOADING, READY, FAILED }

    interface Listener {
        void onModelStatusChanged();
    }

    private static final String BASE_URL =
            "https://github.com/yshalsager/newtube-musicless/releases/download/musicless-models-v1";
    private static final String[] NAMES = {"vocals.onnx", "accompaniment.onnx"};
    private static final String[] HASHES = {
            "f6fce89a06c9a98846e1b38e45dcd79ade2c256c3ce11119b33474da726be552",
            "5e3f3048bf2936658a9ab3a9742b2e24765a06cc6c6c7de638aa93ea86330a45"
    };
    private static final ExecutorService DOWNLOAD_EXECUTOR =
            Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "musicless-models"));
    private static MusiclessModels instance;

    private final File directory;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private boolean running;
    volatile Status status;
    volatile int progress;
    volatile String error;

    static synchronized MusiclessModels get(Context context) {
        if (instance == null) {
            instance = new MusiclessModels(
                    new File(context.getApplicationContext().getNoBackupFilesDir(), "musicless"));
        }
        return instance;
    }

    private MusiclessModels(File directory) {
        this.directory = directory;
        status = filesReady() ? Status.READY : Status.NOT_DOWNLOADED;
    }

    synchronized void addListener(Listener listener) {
        listeners.add(listener);
    }

    synchronized void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    synchronized void start() {
        if (running || status == Status.READY) {
            return;
        }
        running = true;
        error = null;
        progress = 0;
        publish(Status.DOWNLOADING);
        DOWNLOAD_EXECUTOR.execute(this::download);
    }

    synchronized void awaitReady() throws IOException, InterruptedException {
        start();
        while (status == Status.DOWNLOADING) {
            wait();
        }
        if (status != Status.READY) {
            throw new IOException(error == null ? "Voice-separation models are unavailable" : error);
        }
    }

    String modelPath(int index) {
        return new File(directory, HASHES[index] + "-" + NAMES[index]).getAbsolutePath();
    }

    private void download() {
        try {
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("Cannot create model directory");
            }
            for (int i = 0; i < NAMES.length; i++) {
                if (!new File(modelPath(i)).isFile()) {
                    fetchAndVerify(i);
                }
            }
            progress = 100;
            publish(Status.READY);
        } catch (Exception failure) {
            error = "تعذّر تنزيل نموذج إزالة الموسيقى: " + failure.getMessage();
            publish(Status.FAILED);
        } finally {
            synchronized (this) {
                running = false;
                notifyAll();
            }
        }
    }

    private void fetchAndVerify(int index) throws Exception {
        File compressed = new File(directory, NAMES[index] + ".gz.part");
        File unpacked = new File(directory, NAMES[index] + ".part");
        compressed.delete();
        unpacked.delete();
        HttpURLConnection connection = (HttpURLConnection) new URL(
                BASE_URL + "/" + NAMES[index] + ".gz").openConnection();
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept-Encoding", "identity");
        try {
            int responseCode = connection.getResponseCode();
            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("Model server returned HTTP " + responseCode);
            }
            long contentLength = connection.getContentLengthLong();
            try (InputStream input = connection.getInputStream();
                    FileOutputStream output = new FileOutputStream(compressed)) {
                byte[] buffer = new byte[65536];
                long received = 0;
                int count;
                while ((count = input.read(buffer)) != -1) {
                    received += count;
                    if (received > 100_000_000L) {
                        throw new IOException("Compressed model exceeds size limit");
                    }
                    output.write(buffer, 0, count);
                    if (contentLength > 0) {
                        progress = Math.min(99, (int) (((index + received / (double) contentLength)
                                * 100) / NAMES.length));
                        publish(Status.DOWNLOADING);
                    }
                }
                output.getFD().sync();
            }
        } finally {
            connection.disconnect();
        }

        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = new GZIPInputStream(new FileInputStream(compressed));
                FileOutputStream output = new FileOutputStream(unpacked)) {
            byte[] buffer = new byte[65536];
            long size = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                size += count;
                if (size > 100_000_000L) {
                    throw new IOException("Uncompressed model exceeds size limit");
                }
                digest.update(buffer, 0, count);
                output.write(buffer, 0, count);
            }
            output.getFD().sync();
        } catch (Exception failure) {
            compressed.delete();
            unpacked.delete();
            throw failure;
        }
        StringBuilder actualHash = new StringBuilder();
        for (byte value : digest.digest()) {
            actualHash.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        }
        if (!HASHES[index].equals(actualHash.toString())) {
            compressed.delete();
            unpacked.delete();
            throw new IOException("Downloaded model failed SHA-256 verification");
        }
        if (!unpacked.renameTo(new File(modelPath(index)))) {
            compressed.delete();
            unpacked.delete();
            throw new IOException("Cannot publish verified model");
        }
        compressed.delete();
    }

    private boolean filesReady() {
        for (int i = 0; i < NAMES.length; i++) {
            if (!new File(modelPath(i)).isFile()) {
                return false;
            }
        }
        return true;
    }

    private void publish(Status newStatus) {
        List<Listener> snapshot;
        synchronized (this) {
            status = newStatus;
            notifyAll();
            snapshot = new ArrayList<>(listeners);
        }
        for (Listener listener : snapshot) {
            mainHandler.post(() -> {
                synchronized (MusiclessModels.this) {
                    if (!listeners.contains(listener)) {
                        return;
                    }
                }
                listener.onModelStatusChanged();
            });
        }
    }
}
