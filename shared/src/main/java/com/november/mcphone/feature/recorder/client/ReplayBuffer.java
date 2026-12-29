package com.november.mcphone.feature.recorder.client;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Bounded in-memory replay ring buffer retaining the most recent configurable seconds
 * of JPEG-compressed frames (strictly capped at 96 MB to protect game memory).
 */
public final class ReplayBuffer {

    public static final long MAX_MEMORY_BYTES = 96L * 1024L * 1024L;

    public record BufferedFrame(byte[] jpeg, int width, int height, long capturedAtMs) {}

    private final Deque<BufferedFrame> frames = new ArrayDeque<>();
    private final long maxMemoryBytes;
    private long currentBytes = 0L;

    public ReplayBuffer() {
        this(MAX_MEMORY_BYTES);
    }

    public ReplayBuffer(long maxMemoryBytes) {
        this.maxMemoryBytes = Math.max(256L * 1024L, maxMemoryBytes);
    }

    public synchronized void pushFrame(byte[] jpeg, int width, int height, long capturedAtMs, int retentionSeconds) {
        if (jpeg == null || jpeg.length == 0 || width <= 0 || height <= 0) return;

        BufferedFrame frame = new BufferedFrame(jpeg, width, height, capturedAtMs);
        frames.addLast(frame);
        currentBytes += jpeg.length;

        long cutoffMs = capturedAtMs - Math.max(1L, retentionSeconds) * 1000L;
        while (!frames.isEmpty()) {
            BufferedFrame head = frames.peekFirst();
            boolean expired = head.capturedAtMs() < cutoffMs && frames.size() > 1;
            boolean overBudget = currentBytes > maxMemoryBytes && frames.size() > 1;
            if (!expired && !overBudget) break;
            frames.removeFirst();
            currentBytes -= head.jpeg().length;
        }
    }

    public synchronized int size() {
        return frames.size();
    }

    public synchronized long currentBytes() {
        return currentBytes;
    }

    public synchronized void clear() {
        frames.clear();
        currentBytes = 0L;
    }

    public synchronized List<BufferedFrame> snapshot() {
        return new ArrayList<>(frames);
    }

    /**
     * Exports all buffered frames as a playable AVI clip. Returns written path, or null if buffer is empty.
     */
    public Path exportToAvi(Path outFile, int targetFps) throws IOException {
        List<BufferedFrame> snap = snapshot();
        if (snap.isEmpty()) return null;

        int w = snap.get(snap.size() - 1).width();
        int h = snap.get(snap.size() - 1).height();
        int safeFps = Math.max(1, Math.min(60, targetFps));

        try (BuiltinAviBackend avi = new BuiltinAviBackend(outFile, w, h, safeFps, 0.85f, false)) {
            for (BufferedFrame f : snap) {
                if (f.width() == w && f.height() == h) {
                    avi.writeJpegFrame(f.jpeg());
                }
            }
            avi.finish();
        }
        return outFile;
    }
}
