package com.november.mcphone.feature.recorder.client;

import com.november.mcphone.MCphone;
import com.november.mcphone.core.client.PhoneClientSettings;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * FFmpeg subprocess pipe backend writing hardware- or libx264-encoded MP4 video
 * with optional post-muxed PCM WAV audio track.
 */
public final class FfmpegBackend implements AutoCloseable {

    private final Path finalOutput;
    private final Path videoTarget;
    private final Path audioWavPath;
    private final String ffmpegExe;
    private final Process process;
    private final BufferedOutputStream stdin;
    private final Thread stderrDrainer;
    private boolean closed = false;
    private boolean broken = false;
    private int frameCount = 0;

    private FfmpegBackend(Path finalOutput,
                          Path videoTarget,
                          Path audioWavPath,
                          String ffmpegExe,
                          Process process) {
        this.finalOutput = finalOutput;
        this.videoTarget = videoTarget;
        this.audioWavPath = audioWavPath;
        this.ffmpegExe = ffmpegExe;
        this.process = process;
        this.stdin = new BufferedOutputStream(process.getOutputStream(), 256 * 1024);
        this.stderrDrainer = new Thread(() -> drainStderr(process.getErrorStream()), "MCphone-FFmpegLog");
        this.stderrDrainer.setDaemon(true);
        this.stderrDrainer.start();
    }

    public static String resolveExecutable(String configuredPath) {
        if (configuredPath != null && !configuredPath.isBlank()) {
            Path p = Path.of(configuredPath.trim());
            if (Files.isDirectory(p)) {
                Path win = p.resolve("ffmpeg.exe");
                if (Files.isRegularFile(win)) p = win;
                else if (Files.isRegularFile(p.resolve("ffmpeg"))) p = p.resolve("ffmpeg");
            }
            if (Files.isRegularFile(p) && probeExecutable(p.toString())) {
                return p.toString();
            }
        }
        if (probeExecutable("ffmpeg")) {
            return "ffmpeg";
        }
        List<Path> candidates = new ArrayList<>();
        String ffmpegHome = System.getenv("FFMPEG_HOME");
        if (ffmpegHome != null && !ffmpegHome.isBlank()) {
            Path home = Path.of(ffmpegHome.trim());
            candidates.add(home.resolve("bin").resolve("ffmpeg.exe"));
            candidates.add(home.resolve("bin").resolve("ffmpeg"));
            candidates.add(home.resolve("ffmpeg.exe"));
            candidates.add(home.resolve("ffmpeg"));
        }
        String programFiles = System.getenv("ProgramFiles");
        if (programFiles != null && !programFiles.isBlank()) {
            Path pf = Path.of(programFiles.trim());
            candidates.add(pf.resolve("ffmpeg").resolve("bin").resolve("ffmpeg.exe"));
            candidates.add(pf.resolve("ffmpeg").resolve("ffmpeg.exe"));
        }
        candidates.add(Path.of("/usr/bin/ffmpeg"));
        candidates.add(Path.of("/usr/local/bin/ffmpeg"));
        candidates.add(Path.of("/opt/homebrew/bin/ffmpeg"));
        for (Path c : candidates) {
            if (Files.isRegularFile(c) && probeExecutable(c.toString())) {
                return c.toString();
            }
        }
        return null;
    }

    private static boolean probeExecutable(String cmd) {
        try {
            Process p = new ProcessBuilder(cmd, "-version")
                    .redirectErrorStream(true)
                    .start();
            try (InputStream is = p.getInputStream()) {
                is.readAllBytes();
            }
            return p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static FfmpegBackend start(String ffmpegExe,
                                      Path finalMp4,
                                      Path optionalAudioWav,
                                      int width,
                                      int height,
                                      int fps,
                                      PhoneClientSettings.QualityPreset quality,
                                      String encoder) throws IOException {
        Files.createDirectories(finalMp4.getParent());
        Path vidTarget = optionalAudioWav != null
                ? finalMp4.resolveSibling("." + finalMp4.getFileName().toString() + ".video.tmp.mp4")
                : finalMp4;

        String enc = (encoder == null || encoder.isBlank()) ? "libx264" : encoder.trim();
        List<String> args = new ArrayList<>();
        args.add(ffmpegExe);
        args.add("-y");
        args.add("-hide_banner");
        args.add("-loglevel");
        args.add("warning");
        args.add("-f");
        args.add("rawvideo");
        args.add("-pixel_format");
        args.add("rgb24");
        args.add("-video_size");
        args.add(width + "x" + height);
        args.add("-framerate");
        args.add(Integer.toString(fps));
        args.add("-i");
        args.add("pipe:0");
        args.add("-an");
        args.add("-c:v");
        args.add(enc);
        if ("libx264".equals(enc)) {
            args.add("-preset");
            args.add("veryfast");
            args.add("-crf");
            args.add(Integer.toString(quality.crf()));
        } else {
            args.add("-b:v");
            args.add(switch (quality) {
                case LOW -> "4M";
                case MEDIUM -> "8M";
                case HIGH -> "16M";
            });
        }
        args.add("-pix_fmt");
        args.add("yuv420p");
        args.add("-movflags");
        args.add("+faststart");
        args.add(vidTarget.toAbsolutePath().toString());

        Process proc = new ProcessBuilder(args).start();
        FfmpegBackend backend = new FfmpegBackend(finalMp4, vidTarget, optionalAudioWav, ffmpegExe, proc);
        if (!proc.isAlive()) {
            backend.closeQuietly();
            throw new IOException("FFmpeg exited immediately with code " + proc.exitValue());
        }
        return backend;
    }

    public synchronized boolean writeRgbFrame(byte[] rgbTopDown) {
        if (closed || broken || rgbTopDown == null) return false;
        try {
            stdin.write(rgbTopDown);
            frameCount++;
            return true;
        } catch (IOException e) {
            broken = true;
            MCphone.LOGGER.warn("[MCphone] FFmpeg pipe write failed: {}", e.toString());
            return false;
        }
    }

    public boolean isHealthy() {
        return !broken && !closed && process.isAlive();
    }

    public int frameCount() {
        return frameCount;
    }

    public synchronized Path finish() {
        if (closed) return finalOutput;
        closed = true;
        try {
            stdin.flush();
        } catch (IOException ignored) {}
        try {
            stdin.close();
        } catch (IOException ignored) {}

        try {
            if (!process.waitFor(25, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }

        if (audioWavPath != null && Files.isRegularFile(videoTarget)) {
            muxAudio(ffmpegExe, videoTarget, audioWavPath, finalOutput);
            try { Files.deleteIfExists(videoTarget); } catch (IOException ignored) {}
            try { Files.deleteIfExists(audioWavPath); } catch (IOException ignored) {}
        }
        return finalOutput;
    }

    @Override
    public void close() {
        finish();
    }

    private void closeQuietly() {
        closed = true;
        try { stdin.close(); } catch (IOException ignored) {}
        process.destroyForcibly();
    }

    private static void muxAudio(String exe, Path videoMp4, Path audioWav, Path outMp4) {
        try {
            if (Files.size(audioWav) <= 64L) {
                Files.move(videoMp4, outMp4);
                return;
            }
            Process p = new ProcessBuilder(
                    exe, "-y", "-hide_banner", "-loglevel", "warning",
                    "-i", videoMp4.toAbsolutePath().toString(),
                    "-i", audioWav.toAbsolutePath().toString(),
                    "-c:v", "copy",
                    "-c:a", "aac",
                    "-b:a", "128k",
                    "-shortest",
                    "-movflags", "+faststart",
                    outMp4.toAbsolutePath().toString())
                    .redirectErrorStream(true)
                    .start();
            drainStderr(p.getInputStream());
            if (!p.waitFor(25, TimeUnit.SECONDS) || p.exitValue() != 0 || !Files.isRegularFile(outMp4)) {
                Files.deleteIfExists(outMp4);
                Files.move(videoMp4, outMp4);
            }
        } catch (Throwable t) {
            MCphone.LOGGER.warn("[MCphone] Audio mux failed, keeping video-only track: {}", t.toString());
            try {
                if (!Files.exists(outMp4) && Files.exists(videoMp4)) {
                    Files.move(videoMp4, outMp4);
                }
            } catch (IOException ignored) {}
        }
    }

    private static void drainStderr(InputStream stream) {
        try (InputStream s = stream) {
            byte[] data = s.readAllBytes();
            if (data.length > 0) {
                String msg = new String(data, StandardCharsets.UTF_8).trim();
                if (!msg.isEmpty()) {
                    MCphone.LOGGER.info("[MCphone][FFmpeg] {}", msg);
                }
            }
        } catch (IOException ignored) {
        }
    }
}
