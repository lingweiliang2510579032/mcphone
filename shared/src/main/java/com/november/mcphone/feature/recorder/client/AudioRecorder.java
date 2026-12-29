package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.MCphone;
import com.november.mcphone.core.client.PhoneClientSettings;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Optional background microphone / mixer audio capture for recordings (44.1kHz, 16-bit mono PCM).
 * Fails softly into silent video recording if hardware is absent or busy.
 */
public final class AudioRecorder {

    public static final int SAMPLE_RATE = 44100;
    public static final int CHANNELS = 1;
    public static final int BITS_PER_SAMPLE = 16;
    public static final int BLOCK_ALIGN = CHANNELS * (BITS_PER_SAMPLE / 8);

    @FunctionalInterface
    public interface PcmSink {
        void accept(byte[] pcmData, int length);
    }

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean paused = new AtomicBoolean(false);
    private TargetDataLine line;
    private Thread thread;
    private long capturedBytes;

    public static AudioFormat pcmFormat() {
        return new AudioFormat(
                AudioFormat.Encoding.PCM_SIGNED,
                SAMPLE_RATE,
                BITS_PER_SAMPLE,
                CHANNELS,
                BLOCK_ALIGN,
                SAMPLE_RATE,
                false);
    }

    public static List<String> availableInputMixers() {
        List<String> out = new ArrayList<>();
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, pcmFormat());
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (m.isLineSupported(info)) {
                    out.add(mi.getName());
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    public boolean start(PhoneClientSettings.AudioSourceMode mode, String customName, PcmSink sink) {
        if (mode == null || mode == PhoneClientSettings.AudioSourceMode.OFF || sink == null) {
            return false;
        }
        stop();

        try {
            AudioFormat fmt = pcmFormat();
            TargetDataLine opened = openLine(fmt, mode, customName);
            if (opened == null) return false;
            opened.open(fmt, SAMPLE_RATE * BLOCK_ALIGN / 5);
            opened.start();

            this.line = opened;
            this.capturedBytes = 0L;
            this.paused.set(false);
            this.running.set(true);

            this.thread = new Thread(() -> captureLoop(opened, sink), "MCphone-AudioCapture");
            this.thread.setDaemon(true);
            this.thread.start();
            return true;
        } catch (Throwable t) {
            MCphone.LOGGER.warn("[MCphone] Audio capture unavailable, continuing without audio: {}", t.toString());
            stop();
            return false;
        }
    }

    public void setPaused(boolean value) {
        paused.set(value);
    }

    public long capturedBytes() {
        return capturedBytes;
    }

    public void stop() {
        running.set(false);
        TargetDataLine l = line;
        line = null;
        if (l != null) {
            try { l.stop(); } catch (Throwable ignored) {}
            try { l.close(); } catch (Throwable ignored) {}
        }
        Thread t = thread;
        thread = null;
        if (t != null && t != Thread.currentThread()) {
            try { t.join(500L); } catch (InterruptedException ignored) { Thread.currentThread().interrupt(); }
        }
    }

    private void captureLoop(TargetDataLine opened, PcmSink sink) {
        byte[] buf = new byte[4410 * BLOCK_ALIGN]; // 100ms chunks
        while (running.get()) {
            try {
                int read = opened.read(buf, 0, buf.length);
                if (read > 0 && !paused.get()) {
                    capturedBytes += read;
                    byte[] copy = new byte[read];
                    System.arraycopy(buf, 0, copy, 0, read);
                    sink.accept(copy, read);
                }
            } catch (Throwable t) {
                if (running.get()) {
                    MCphone.LOGGER.debug("[MCphone] Audio capture stopped: {}", t.toString());
                }
                break;
            }
        }
    }

    private static TargetDataLine openLine(AudioFormat fmt,
                                           PhoneClientSettings.AudioSourceMode mode,
                                           String customName) throws Exception {
        DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
        if (mode == PhoneClientSettings.AudioSourceMode.CUSTOM_DEVICE
                && customName != null && !customName.isBlank()) {
            String target = customName.trim().toLowerCase(Locale.ROOT);
            for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
                if (mi.getName() != null && mi.getName().toLowerCase(Locale.ROOT).contains(target)) {
                    Mixer mixer = AudioSystem.getMixer(mi);
                    if (mixer.isLineSupported(info)) {
                        return (TargetDataLine) mixer.getLine(info);
                    }
                }
            }
        }
        if (AudioSystem.isLineSupported(info)) {
            return (TargetDataLine) AudioSystem.getLine(info);
        }
        return null;
    }

    /**
     * Minimal streaming PCM WAV writer for deferred FFmpeg audio+video muxing.
     */
    public static final class WavSink implements AutoCloseable {
        private final Path path;
        private final OutputStream out;
        private long dataBytes;
        private boolean closed;

        public WavSink(Path path) throws IOException {
            this.path = path;
            Files.createDirectories(path.getParent());
            this.out = Files.newOutputStream(path);
            this.out.write(new byte[44]); // header placeholder
        }

        public synchronized void writePcm(byte[] data, int len) {
            if (closed || data == null || len <= 0) return;
            try {
                out.write(data, 0, len);
                dataBytes += len;
            } catch (IOException ignored) {
            }
        }

        @Override
        public synchronized void close() throws IOException {
            if (closed) return;
            closed = true;
            out.close();
            if (dataBytes <= 0) return;

            byte[] header;
            try (ByteArrayOutputStream hdr = new ByteArrayOutputStream()) {
                AudioFormat fmt = pcmFormat();
                AudioInputStream ais = new AudioInputStream(new ByteArrayInputStream(new byte[0]), fmt, dataBytes / BLOCK_ALIGN);
                AudioSystem.write(ais, AudioFileFormat.Type.WAVE, hdr);
                header = hdr.toByteArray();
            }
            if (header.length >= 44) {
                try (RandomAccessFile raf = new RandomAccessFile(path.toFile(), "rw")) {
                    raf.seek(0L);
                    raf.write(header, 0, 44);
                    // Patch exact chunk sizes
                    int riffSize = (int) Math.min(Integer.MAX_VALUE, 36L + dataBytes);
                    int subchunk2 = (int) Math.min(Integer.MAX_VALUE, dataBytes);
                    raf.seek(4L);
                    writeIntLE(raf, riffSize);
                    raf.seek(40L);
                    writeIntLE(raf, subchunk2);
                }
            }
        }

        private static void writeIntLE(RandomAccessFile raf, int v) throws IOException {
            raf.write(v & 0xFF);
            raf.write((v >>> 8) & 0xFF);
            raf.write((v >>> 16) & 0xFF);
            raf.write((v >>> 24) & 0xFF);
        }
    }
}
