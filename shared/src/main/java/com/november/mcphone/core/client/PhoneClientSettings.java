package com.november.mcphone.core.client;

import java.util.Locale;

/**
 * Shared client-side configuration cache and callbacks for extended camera, recorder, and hand-pose options.
 *
 * <p>Render and tick code read volatile fields here directly without touching loader config objects.
 * Participating platform targets bind a save handler during {@code ClientConfig} initialization so
 * non-participating targets keep compiling unchanged.
 */
public final class PhoneClientSettings {

    public enum QuickPhotoMode {
        INSTANT("instant", "mcphone.camera.quick_mode.instant"),
        VIEWFINDER("viewfinder", "mcphone.camera.quick_mode.viewfinder");

        private final String id;
        private final String translationKey;

        QuickPhotoMode(String id, String translationKey) {
            this.id = id;
            this.translationKey = translationKey;
        }

        public String id() { return id; }
        public String translationKey() { return translationKey; }

        public QuickPhotoMode next() {
            QuickPhotoMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum RecorderBackendMode {
        AUTO("auto", "mcphone.recorder.backend.auto"),
        FFMPEG("ffmpeg", "mcphone.recorder.backend.ffmpeg"),
        BUILTIN_AVI("builtin_avi", "mcphone.recorder.backend.builtin_avi");

        private final String id;
        private final String translationKey;

        RecorderBackendMode(String id, String translationKey) {
            this.id = id;
            this.translationKey = translationKey;
        }

        public String id() { return id; }
        public String translationKey() { return translationKey; }

        public RecorderBackendMode next() {
            RecorderBackendMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum ResolutionPreset {
        P720("720p", 1280, 720, "mcphone.recorder.resolution.720p"),
        P1080("1080p", 1920, 1080, "mcphone.recorder.resolution.1080p"),
        NATIVE("native", 0, 0, "mcphone.recorder.resolution.native");

        private final String id;
        private final int width;
        private final int height;
        private final String translationKey;

        ResolutionPreset(String id, int width, int height, String translationKey) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.translationKey = translationKey;
        }

        public String id() { return id; }
        public int targetWidth() { return width; }
        public int targetHeight() { return height; }
        public String translationKey() { return translationKey; }

        public ResolutionPreset next() {
            ResolutionPreset[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum QualityPreset {
        LOW("low", 28, 0.65f, "mcphone.recorder.quality.low"),
        MEDIUM("medium", 22, 0.80f, "mcphone.recorder.quality.medium"),
        HIGH("high", 17, 0.92f, "mcphone.recorder.quality.high");

        private final String id;
        private final int crf;
        private final float jpegQuality;
        private final String translationKey;

        QualityPreset(String id, int crf, float jpegQuality, String translationKey) {
            this.id = id;
            this.crf = crf;
            this.jpegQuality = jpegQuality;
            this.translationKey = translationKey;
        }

        public String id() { return id; }
        public int crf() { return crf; }
        public float jpegQuality() { return jpegQuality; }
        public String translationKey() { return translationKey; }

        public QualityPreset next() {
            QualityPreset[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public enum AudioSourceMode {
        OFF("off", "mcphone.recorder.audio.off"),
        DEFAULT_MIC("default_mic", "mcphone.recorder.audio.default_mic"),
        CUSTOM_DEVICE("custom_device", "mcphone.recorder.audio.custom");

        private final String id;
        private final String translationKey;

        AudioSourceMode(String id, String translationKey) {
            this.id = id;
            this.translationKey = translationKey;
        }

        public String id() { return id; }
        public String translationKey() { return translationKey; }

        public AudioSourceMode next() {
            AudioSourceMode[] v = values();
            return v[(ordinal() + 1) % v.length];
        }
    }

    public static final String[] ENCODER_OPTIONS = {
            "libx264", "h264_nvenc", "h264_amf", "h264_qsv"
    };

    private static volatile Runnable saveHandler = () -> {};

    private static volatile boolean handRaiseAnimation = false;
    private static volatile boolean hideHudWhileHoldingPhone = false;
    private static volatile QuickPhotoMode quickPhotoMode = QuickPhotoMode.INSTANT;
    private static volatile RecorderBackendMode recorderBackend = RecorderBackendMode.AUTO;
    private static volatile String ffmpegPath = "";
    private static volatile ResolutionPreset videoResolution = ResolutionPreset.P1080;
    private static volatile int videoFps = 30;
    private static volatile QualityPreset videoQuality = QualityPreset.MEDIUM;
    private static volatile String videoEncoder = "libx264";
    private static volatile AudioSourceMode audioSource = AudioSourceMode.OFF;
    private static volatile String audioDeviceName = "";
    private static volatile boolean recordHideHud = true;
    private static volatile boolean burnEffectsIntoVideo = true;
    private static volatile boolean recorderOverlay = true;
    private static volatile boolean replayBufferEnabled = false;
    private static volatile int replayBufferSeconds = 15;
    private static volatile String defaultPresetId = "STANDARD";
    private static volatile int nightVisionIntensity = 85;
    private static volatile int zoomSensitivity = 100;

    private PhoneClientSettings() {}

    public static void setSaveHandler(Runnable handler) {
        saveHandler = handler == null ? () -> {} : handler;
    }

    public static void loadAll(
            boolean handRaiseAnimation,
            boolean hideHudWhileHoldingPhone,
            QuickPhotoMode quickPhotoMode,
            RecorderBackendMode recorderBackend,
            String ffmpegPath,
            ResolutionPreset videoResolution,
            int videoFps,
            QualityPreset videoQuality,
            String videoEncoder,
            AudioSourceMode audioSource,
            String audioDeviceName,
            boolean recordHideHud,
            boolean burnEffectsIntoVideo,
            boolean recorderOverlay,
            boolean replayBufferEnabled,
            int replayBufferSeconds,
            String defaultPresetId,
            int nightVisionIntensity,
            int zoomSensitivity) {
        PhoneClientSettings.handRaiseAnimation = handRaiseAnimation;
        PhoneClientSettings.hideHudWhileHoldingPhone = hideHudWhileHoldingPhone;
        PhoneClientSettings.quickPhotoMode = quickPhotoMode == null ? QuickPhotoMode.INSTANT : quickPhotoMode;
        PhoneClientSettings.recorderBackend = recorderBackend == null ? RecorderBackendMode.AUTO : recorderBackend;
        PhoneClientSettings.ffmpegPath = sanitizePath(ffmpegPath);
        PhoneClientSettings.videoResolution = videoResolution == null ? ResolutionPreset.P1080 : videoResolution;
        PhoneClientSettings.videoFps = clampFps(videoFps);
        PhoneClientSettings.videoQuality = videoQuality == null ? QualityPreset.MEDIUM : videoQuality;
        PhoneClientSettings.videoEncoder = sanitizeEncoder(videoEncoder);
        PhoneClientSettings.audioSource = audioSource == null ? AudioSourceMode.OFF : audioSource;
        PhoneClientSettings.audioDeviceName = audioDeviceName == null ? "" : audioDeviceName.trim();
        PhoneClientSettings.recordHideHud = recordHideHud;
        PhoneClientSettings.burnEffectsIntoVideo = burnEffectsIntoVideo;
        PhoneClientSettings.recorderOverlay = recorderOverlay;
        PhoneClientSettings.replayBufferEnabled = replayBufferEnabled;
        PhoneClientSettings.replayBufferSeconds = clampReplaySeconds(replayBufferSeconds);
        PhoneClientSettings.defaultPresetId = sanitizePreset(defaultPresetId);
        PhoneClientSettings.nightVisionIntensity = clampRange(nightVisionIntensity, 20, 100);
        PhoneClientSettings.zoomSensitivity = clampRange(zoomSensitivity, 40, 250);
    }

    public static boolean handRaiseAnimation() { return handRaiseAnimation; }
    public static void setHandRaiseAnimation(boolean value) {
        if (handRaiseAnimation == value) return;
        handRaiseAnimation = value;
        if (!value) PhoneHandMotion.reset();
        saveHandler.run();
    }

    public static boolean hideHudWhileHoldingPhone() { return hideHudWhileHoldingPhone; }
    public static void setHideHudWhileHoldingPhone(boolean value) {
        if (hideHudWhileHoldingPhone == value) return;
        hideHudWhileHoldingPhone = value;
        saveHandler.run();
    }

    public static QuickPhotoMode quickPhotoMode() { return quickPhotoMode; }
    public static void setQuickPhotoMode(QuickPhotoMode mode) {
        QuickPhotoMode next = mode == null ? QuickPhotoMode.INSTANT : mode;
        if (quickPhotoMode == next) return;
        quickPhotoMode = next;
        saveHandler.run();
    }

    public static RecorderBackendMode recorderBackend() { return recorderBackend; }
    public static void setRecorderBackend(RecorderBackendMode mode) {
        RecorderBackendMode next = mode == null ? RecorderBackendMode.AUTO : mode;
        if (recorderBackend == next) return;
        recorderBackend = next;
        saveHandler.run();
    }

    public static String ffmpegPath() { return ffmpegPath; }
    public static void setFfmpegPath(String path) {
        String clean = sanitizePath(path);
        if (ffmpegPath.equals(clean)) return;
        ffmpegPath = clean;
        saveHandler.run();
    }

    public static ResolutionPreset videoResolution() { return videoResolution; }
    public static void setVideoResolution(ResolutionPreset res) {
        ResolutionPreset next = res == null ? ResolutionPreset.P1080 : res;
        if (videoResolution == next) return;
        videoResolution = next;
        saveHandler.run();
    }

    public static int videoFps() { return videoFps; }
    public static void setVideoFps(int fps) {
        int clamped = clampFps(fps);
        if (videoFps == clamped) return;
        videoFps = clamped;
        saveHandler.run();
    }

    public static void cycleVideoFps() {
        int current = videoFps;
        int next = current < 24 ? 24 : (current < 30 ? 30 : (current < 60 ? 60 : 24));
        setVideoFps(next);
    }

    public static QualityPreset videoQuality() { return videoQuality; }
    public static void setVideoQuality(QualityPreset q) {
        QualityPreset next = q == null ? QualityPreset.MEDIUM : q;
        if (videoQuality == next) return;
        videoQuality = next;
        saveHandler.run();
    }

    public static String videoEncoder() { return videoEncoder; }
    public static void setVideoEncoder(String encoder) {
        String clean = sanitizeEncoder(encoder);
        if (videoEncoder.equals(clean)) return;
        videoEncoder = clean;
        saveHandler.run();
    }

    public static void cycleVideoEncoder() {
        for (int i = 0; i < ENCODER_OPTIONS.length; i++) {
            if (ENCODER_OPTIONS[i].equals(videoEncoder)) {
                setVideoEncoder(ENCODER_OPTIONS[(i + 1) % ENCODER_OPTIONS.length]);
                return;
            }
        }
        setVideoEncoder(ENCODER_OPTIONS[0]);
    }

    public static AudioSourceMode audioSource() { return audioSource; }
    public static void setAudioSource(AudioSourceMode mode) {
        AudioSourceMode next = mode == null ? AudioSourceMode.OFF : mode;
        if (audioSource == next) return;
        audioSource = next;
        saveHandler.run();
    }

    public static String audioDeviceName() { return audioDeviceName; }
    public static void setAudioDeviceName(String name) {
        String clean = name == null ? "" : name.trim();
        if (audioDeviceName.equals(clean)) return;
        audioDeviceName = clean;
        saveHandler.run();
    }

    public static boolean recordHideHud() { return recordHideHud; }
    public static void setRecordHideHud(boolean value) {
        if (recordHideHud == value) return;
        recordHideHud = value;
        saveHandler.run();
    }

    public static boolean burnEffectsIntoVideo() { return burnEffectsIntoVideo; }
    public static void setBurnEffectsIntoVideo(boolean value) {
        if (burnEffectsIntoVideo == value) return;
        burnEffectsIntoVideo = value;
        saveHandler.run();
    }

    public static boolean recorderOverlay() { return recorderOverlay; }
    public static void setRecorderOverlay(boolean value) {
        if (recorderOverlay == value) return;
        recorderOverlay = value;
        saveHandler.run();
    }

    public static boolean replayBufferEnabled() { return replayBufferEnabled; }
    public static void setReplayBufferEnabled(boolean value) {
        if (replayBufferEnabled == value) return;
        replayBufferEnabled = value;
        saveHandler.run();
    }

    public static int replayBufferSeconds() { return replayBufferSeconds; }
    public static void setReplayBufferSeconds(int seconds) {
        int clamped = clampReplaySeconds(seconds);
        if (replayBufferSeconds == clamped) return;
        replayBufferSeconds = clamped;
        saveHandler.run();
    }

    public static String defaultPresetId() { return defaultPresetId; }
    public static void setDefaultPresetId(String presetId) {
        String clean = sanitizePreset(presetId);
        if (defaultPresetId.equals(clean)) return;
        defaultPresetId = clean;
        saveHandler.run();
    }

    public static int nightVisionIntensity() { return nightVisionIntensity; }
    public static void setNightVisionIntensity(int value) {
        int clamped = clampRange(value, 20, 100);
        if (nightVisionIntensity == clamped) return;
        nightVisionIntensity = clamped;
        saveHandler.run();
    }

    public static int zoomSensitivity() { return zoomSensitivity; }
    public static void setZoomSensitivity(int value) {
        int clamped = clampRange(value, 40, 250);
        if (zoomSensitivity == clamped) return;
        zoomSensitivity = clamped;
        saveHandler.run();
    }

    public static int clampFps(int fps) { return clampRange(fps, 15, 60); }
    public static int clampReplaySeconds(int seconds) { return clampRange(seconds, 5, 60); }
    public static int clampRange(int value, int min, int max) { return Math.max(min, Math.min(max, value)); }

    private static String sanitizePath(String s) {
        return s == null ? "" : s.trim();
    }

    private static String sanitizeEncoder(String s) {
        if (s == null || s.isBlank()) return ENCODER_OPTIONS[0];
        String norm = s.trim().toLowerCase(Locale.ROOT);
        for (String opt : ENCODER_OPTIONS) {
            if (opt.equals(norm)) return opt;
        }
        return ENCODER_OPTIONS[0];
    }

    private static String sanitizePreset(String s) {
        if (s == null || s.isBlank()) return "STANDARD";
        return s.trim().toUpperCase(Locale.ROOT);
    }
}
