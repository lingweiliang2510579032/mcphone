package com.november.mcphone.feature.recorder.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.november.mcphone.MCphone;
import com.november.mcphone.core.client.PhoneClientSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * OBS-style video recording state machine & background encoder coordinator.
 * Supports FFmpeg H.264 MP4 output, built-in zero-dependency MJPEG+PCM AVI fallback,
 * optional microphone audio capture, pause/resume, mid-recording snapshots, and replay buffer.
 */
public final class VideoRecorder {

    public enum State {
        IDLE,
        RECORDING,
        PAUSED,
        FINALIZING
    }

    private record RawFrame(byte[] bottomUpRgb, int srcW, int srcH, boolean pushToReplay, long capturedAtMs) {}

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final Object LOCK = new Object();

    private static volatile State state = State.IDLE;
    private static volatile String activeBackendLabel = "AUTO";
    private static volatile long accumulatedActiveMs = 0L;
    private static volatile long activeSegmentStartMs = 0L;
    private static volatile long droppedFrames = 0L;
    private static volatile int targetWidth = 1280;
    private static volatile int targetHeight = 720;
    private static volatile int targetFps = 30;
    private static volatile long frameIntervalNs = 33_333_333L;
    private static volatile long nextCaptureNs = 0L;
    private static volatile long nextReplayNs = 0L;
    private static volatile boolean thumbSaved = false;

    private static final FrameGrabber GRABBER = new FrameGrabber();
    private static final ReplayBuffer REPLAY_BUFFER = new ReplayBuffer();
    private static final ExecutorService REPLAY_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MCphone-ReplayWorker");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger REPLAY_IN_FLIGHT = new AtomicInteger(0);
    private static ArrayBlockingQueue<RawFrame> queue;
    private static Thread workerThread;

    private static Path activeOutputPath;
    private static FfmpegBackend ffmpegBackend;
    private static BuiltinAviBackend aviBackend;
    private static AudioRecorder audioRecorder;
    private static AudioRecorder.WavSink wavSink;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (state == State.RECORDING || state == State.PAUSED) {
                stopAndSave(false);
            }
        }, "MCphone-RecorderShutdown"));
    }

    private VideoRecorder() {}

    public static State state() {
        return state;
    }

    public static boolean isRecordingOrPaused() {
        State s = state;
        return s == State.RECORDING || s == State.PAUSED;
    }

    public static String activeBackendLabel() {
        if (isRecordingOrPaused()) return activeBackendLabel;
        PhoneClientSettings.RecorderBackendMode mode = PhoneClientSettings.recorderBackend();
        if (mode == PhoneClientSettings.RecorderBackendMode.BUILTIN_AVI) return "AVI";
        String exe = FfmpegBackend.resolveExecutable(PhoneClientSettings.ffmpegPath());
        return exe != null ? "MP4" : "AVI";
    }

    public static long elapsedRecordingMs() {
        State s = state;
        if (s == State.IDLE) return 0L;
        if (s == State.RECORDING) {
            return accumulatedActiveMs + Math.max(0L, System.currentTimeMillis() - activeSegmentStartMs);
        }
        return accumulatedActiveMs;
    }

    public static long droppedFrames() {
        return droppedFrames;
    }

    public static int replayFrameCount() {
        return REPLAY_BUFFER.size();
    }

    public static void toggleRecording() {
        synchronized (LOCK) {
            if (state == State.RECORDING || state == State.PAUSED) {
                stopAndSave(true);
            } else if (state == State.IDLE) {
                startRecording();
            }
        }
    }

    public static void togglePause() {
        synchronized (LOCK) {
            if (state == State.RECORDING) {
                accumulatedActiveMs += Math.max(0L, System.currentTimeMillis() - activeSegmentStartMs);
                state = State.PAUSED;
                if (audioRecorder != null) audioRecorder.setPaused(true);
                notifyClient(Component.translatable("mcphone.recorder.paused"));
            } else if (state == State.PAUSED) {
                activeSegmentStartMs = System.currentTimeMillis();
                nextCaptureNs = System.nanoTime();
                state = State.RECORDING;
                if (audioRecorder != null) audioRecorder.setPaused(false);
                notifyClient(Component.translatable("mcphone.recorder.resumed"));
            }
        }
    }

    public static boolean startRecording() {
        synchronized (LOCK) {
            if (state != State.IDLE) return false;
            Minecraft mc = Minecraft.getInstance();
            RenderTarget rt = mc.getMainRenderTarget();
            if (mc.level == null || rt == null || rt.width <= 0 || rt.height <= 0) return false;

            int[] dims = resolveTargetSize(rt.width, rt.height, PhoneClientSettings.videoResolution());
            targetWidth = dims[0];
            targetHeight = dims[1];
            targetFps = PhoneClientSettings.clampFps(PhoneClientSettings.videoFps());
            frameIntervalNs = 1_000_000_000L / targetFps;

            Path videosDir = VideoLibrary.ensureDirectory();
            String stamp = LocalDateTime.now().format(FILE_TIME);

            PhoneClientSettings.RecorderBackendMode mode = PhoneClientSettings.recorderBackend();
            PhoneClientSettings.QualityPreset quality = PhoneClientSettings.videoQuality();
            PhoneClientSettings.AudioSourceMode audioMode = PhoneClientSettings.audioSource();
            boolean wantAudio = audioMode != PhoneClientSettings.AudioSourceMode.OFF;

            ffmpegBackend = null;
            aviBackend = null;
            audioRecorder = null;
            wavSink = null;

            String ffmpegExe = (mode != PhoneClientSettings.RecorderBackendMode.BUILTIN_AVI)
                    ? FfmpegBackend.resolveExecutable(PhoneClientSettings.ffmpegPath())
                    : null;

            if (ffmpegExe != null) {
                Path outMp4 = uniquePath(videosDir, "vid_" + stamp, ".mp4");
                Path tmpWav = wantAudio ? videosDir.resolve("." + outMp4.getFileName() + ".audio.tmp.wav") : null;
                try {
                    if (wantAudio) {
                        wavSink = new AudioRecorder.WavSink(tmpWav);
                        audioRecorder = new AudioRecorder();
                        if (!audioRecorder.start(audioMode, PhoneClientSettings.audioDeviceName(), wavSink::writePcm)) {
                            wavSink.close();
                            wavSink = null;
                            audioRecorder = null;
                            tmpWav = null;
                        }
                    }
                    ffmpegBackend = FfmpegBackend.start(
                            ffmpegExe, outMp4, tmpWav, targetWidth, targetHeight,
                            targetFps, quality, PhoneClientSettings.videoEncoder());
                    activeOutputPath = outMp4;
                    activeBackendLabel = "MP4 (FFmpeg)";
                } catch (Throwable t) {
                    MCphone.LOGGER.warn("[MCphone] FFmpeg start failed ({}), falling back to Built-in AVI", t.toString());
                    cleanupAudio();
                    ffmpegBackend = null;
                    if (mode == PhoneClientSettings.RecorderBackendMode.FFMPEG) {
                        notifyClient(Component.translatable("mcphone.recorder.start_failed"));
                        return false;
                    }
                }
            } else if (mode == PhoneClientSettings.RecorderBackendMode.FFMPEG) {
                notifyClient(Component.translatable("mcphone.recorder.ffmpeg_missing"));
                return false;
            }

            if (ffmpegBackend == null) {
                Path outAvi = uniquePath(videosDir, "vid_" + stamp, ".avi");
                try {
                    AudioRecorder ar = wantAudio ? new AudioRecorder() : null;
                    boolean audioReady = ar != null && ar.start(
                            audioMode,
                            PhoneClientSettings.audioDeviceName(),
                            (pcm, len) -> {
                                BuiltinAviBackend b = aviBackend;
                                if (b != null) {
                                    try { b.writeAudioPcm(pcm, len); } catch (Throwable ignored) {}
                                }
                            });
                    aviBackend = new BuiltinAviBackend(outAvi, targetWidth, targetHeight, targetFps, quality.jpegQuality(), audioReady);
                    audioRecorder = audioReady ? ar : null;
                    activeOutputPath = outAvi;
                    activeBackendLabel = "AVI";
                } catch (Throwable t) {
                    MCphone.LOGGER.error("[MCphone] Failed starting Built-in AVI recorder: {}", t.toString());
                    cleanupAudio();
                    notifyClient(Component.translatable("mcphone.recorder.start_failed"));
                    return false;
                }
            }

            accumulatedActiveMs = 0L;
            activeSegmentStartMs = System.currentTimeMillis();
            droppedFrames = 0L;
            thumbSaved = false;
            nextCaptureNs = System.nanoTime();
            queue = new ArrayBlockingQueue<>(4);
            state = State.RECORDING;

            workerThread = new Thread(VideoRecorder::encodeLoop, "MCphone-VideoEncoder");
            workerThread.setDaemon(true);
            workerThread.start();

            notifyClient(Component.translatable("mcphone.recorder.started", activeBackendLabel));
            return true;
        }
    }

    public static void stopAndSave(boolean notify) {
        Thread worker;
        FfmpegBackend ff;
        BuiltinAviBackend avi;
        Path outFile;
        synchronized (LOCK) {
            if (state != State.RECORDING && state != State.PAUSED) return;
            if (state == State.RECORDING) {
                accumulatedActiveMs += Math.max(0L, System.currentTimeMillis() - activeSegmentStartMs);
            }
            state = State.FINALIZING;
            worker = workerThread;
            ff = ffmpegBackend;
            avi = aviBackend;
            outFile = activeOutputPath;
            workerThread = null;
            ffmpegBackend = null;
            aviBackend = null;
            cleanupAudio();
        }

        if (worker != null) {
            try { worker.join(5000L); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        queue = null;

        try {
            if (ff != null) ff.finish();
            if (avi != null) avi.finish();
        } catch (Throwable t) {
            MCphone.LOGGER.warn("[MCphone] Error finalizing video file: {}", t.toString());
        }

        GRABBER.dispose();
        state = State.IDLE;
        VideoLibrary.refresh();

        if (notify && outFile != null) {
            notifyClient(Component.translatable("mcphone.recorder.saved", outFile.getFileName().toString()));
        }
    }

    /**
     * Called once per rendered game frame on the render thread.
     */
    public static void onRenderFrame(Minecraft mc) {
        if (mc == null || mc.level == null) return;
        boolean recActive = (state == State.RECORDING);
        boolean replayActive = PhoneClientSettings.replayBufferEnabled() && !recActive && state == State.IDLE;
        if (!recActive && !replayActive) return;

        long nowNs = System.nanoTime();
        if (recActive) {
            if (nowNs < nextCaptureNs) return;
            nextCaptureNs = Math.max(nowNs - frameIntervalNs, nextCaptureNs + frameIntervalNs);
            captureAndEnqueue(mc, true);
        } else {
            int replayFps = Math.min(30, PhoneClientSettings.clampFps(PhoneClientSettings.videoFps()));
            long replayIntervalNs = 1_000_000_000L / Math.max(1, replayFps);
            if (nowNs < nextReplayNs) return;
            nextReplayNs = Math.max(nowNs - replayIntervalNs, nextReplayNs + replayIntervalNs);
            RenderTarget rt = mc.getMainRenderTarget();
            byte[] raw = GRABBER.grabBottomUpRgb(rt);
            if (raw != null && REPLAY_IN_FLIGHT.get() < 2) {
                int srcW = rt.width;
                int srcH = rt.height;
                int[] dims = resolveTargetSize(srcW, srcH, PhoneClientSettings.videoResolution());
                int keepSeconds = PhoneClientSettings.replayBufferSeconds();
                long capMs = System.currentTimeMillis();
                REPLAY_IN_FLIGHT.incrementAndGet();
                REPLAY_EXECUTOR.execute(() -> {
                    try {
                        byte[] topDown = FrameGrabber.flipAndScale(raw, srcW, srcH, dims[0], dims[1]);
                        byte[] jpeg = BuiltinAviBackend.encodeRgbToJpeg(topDown, dims[0], dims[1], 0.78f);
                        REPLAY_BUFFER.pushFrame(jpeg, dims[0], dims[1], capMs, keepSeconds);
                    } catch (Throwable ignored) {
                    } finally {
                        REPLAY_IN_FLIGHT.decrementAndGet();
                    }
                });
            }
        }
    }

    private static void captureAndEnqueue(Minecraft mc, boolean isRecording) {
        RenderTarget rt = mc.getMainRenderTarget();
        byte[] raw = GRABBER.grabBottomUpRgb(rt);
        if (raw == null) return;

        ArrayBlockingQueue<RawFrame> q = queue;
        if (q == null) return;

        RawFrame frame = new RawFrame(raw, rt.width, rt.height, false, System.currentTimeMillis());
        if (!q.offer(frame)) {
            droppedFrames++;
        }
    }

    private static void encodeLoop() {
        while (state == State.RECORDING || state == State.PAUSED || (queue != null && !queue.isEmpty())) {
            ArrayBlockingQueue<RawFrame> q = queue;
            if (q == null) break;
            try {
                RawFrame frame = q.poll(50, TimeUnit.MILLISECONDS);
                if (frame == null) continue;
                byte[] topDown = FrameGrabber.flipAndScale(
                        frame.bottomUpRgb(), frame.srcW(), frame.srcH(), targetWidth, targetHeight);

                if (!thumbSaved && activeOutputPath != null) {
                    thumbSaved = true;
                    VideoLibrary.writeThumbnailFromRgb(activeOutputPath, topDown, targetWidth, targetHeight);
                }

                if (ffmpegBackend != null) {
                    if (!ffmpegBackend.writeRgbFrame(topDown)) {
                        MCphone.LOGGER.warn("[MCphone] FFmpeg pipe closed unexpectedly during recording.");
                        break;
                    }
                } else if (aviBackend != null) {
                    aviBackend.writeRgbFrame(topDown);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Throwable t) {
                MCphone.LOGGER.warn("[MCphone] Frame encoding error: {}", t.toString());
            }
        }
    }

    public static void takeSnapshot() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        Screenshot.grab(mc.gameDirectory, null, mc.getMainRenderTarget(), msg -> {
            if (mc.player != null) mc.player.displayClientMessage(msg, true);
        });
    }

    public static void saveReplayClip() {
        if (!PhoneClientSettings.replayBufferEnabled()) {
            notifyClient(Component.translatable("mcphone.recorder.replay_disabled"));
            return;
        }
        if (REPLAY_BUFFER.size() <= 1) {
            notifyClient(Component.translatable("mcphone.recorder.replay_empty"));
            return;
        }
        Path dir = VideoLibrary.ensureDirectory();
        String stamp = LocalDateTime.now().format(FILE_TIME);
        Path outFile = uniquePath(dir, "replay_" + stamp, ".avi");
        int fps = Math.min(30, PhoneClientSettings.clampFps(PhoneClientSettings.videoFps()));
        Thread exportThread = new Thread(() -> {
            try {
                Path written = REPLAY_BUFFER.exportToAvi(outFile, fps);
                if (written != null) {
                    VideoLibrary.refresh();
                    notifyClientOnRender(Component.translatable("mcphone.recorder.replay_saved", written.getFileName().toString()));
                }
            } catch (Throwable t) {
                MCphone.LOGGER.warn("[MCphone] Failed exporting replay clip: {}", t.toString());
            }
        }, "MCphone-ReplayExport");
        exportThread.setDaemon(true);
        exportThread.start();
    }

    public static void onWorldLeave() {
        stopAndSave(false);
        REPLAY_BUFFER.clear();
        GRABBER.dispose();
        VideoLibrary.releaseAll();
    }

    private static void cleanupAudio() {
        if (audioRecorder != null) {
            audioRecorder.stop();
            audioRecorder = null;
        }
        if (wavSink != null) {
            try { wavSink.close(); } catch (Throwable ignored) {}
            wavSink = null;
        }
    }

    private static int[] resolveTargetSize(int srcW, int srcH, PhoneClientSettings.ResolutionPreset preset) {
        if (preset == null || preset == PhoneClientSettings.ResolutionPreset.NATIVE) {
            return new int[] { FrameGrabber.ensureEven(srcW), FrameGrabber.ensureEven(srcH) };
        }
        int maxW = preset.targetWidth();
        int maxH = preset.targetHeight();
        double aspect = (double) srcW / Math.max(1, srcH);
        int w = maxW;
        int h = (int) Math.round(w / aspect);
        if (h > maxH) {
            h = maxH;
            w = (int) Math.round(h * aspect);
        }
        return new int[] { FrameGrabber.ensureEven(w), FrameGrabber.ensureEven(h) };
    }

    private static Path uniquePath(Path dir, String stem, String ext) {
        Path p = dir.resolve(stem + ext);
        int n = 1;
        while (java.nio.file.Files.exists(p)) {
            p = dir.resolve(stem + "_" + (n++) + ext);
        }
        return p;
    }

    private static void notifyClient(Component msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(msg, true);
        }
    }

    private static void notifyClientOnRender(Component msg) {
        Minecraft mc = Minecraft.getInstance();
        mc.execute(() -> notifyClient(msg));
    }
}
