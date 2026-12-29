package com.november.mcphone.feature.recorder.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.november.mcphone.MCphone;
import com.november.mcphone.core.PhonePaths;
import com.november.mcphone.core.client.ClientPaths;
import com.november.mcphone.core.client.ImageCodec;
import com.november.mcphone.platform.client.SystemFiles;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Local video archive stored under &lt;gameDir&gt;/mcphone/videos/ with sidecar PNG thumbnails.
 */
public final class VideoLibrary {

    public record Entry(Path path, String fileName, String extension, long sizeBytes, long modifiedMs, Path thumbnailPath) {}

    private static final int THUMB_MAX_SIDE = 96;

    private static List<Entry> entries = List.of();
    private static final Map<String, ImageCodec.Texture> THUMBS = new HashMap<>();

    private VideoLibrary() {}

    public static Path directory() {
        return ClientPaths.resolve(PhonePaths.VIDEOS);
    }

    public static Path ensureDirectory() {
        Path dir = directory();
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            MCphone.LOGGER.warn("[MCphone] Failed creating videos directory {}: {}", dir, e.toString());
        }
        return dir;
    }

    public static void refresh() {
        Path dir = directory();
        if (!Files.isDirectory(dir)) {
            entries = List.of();
            return;
        }
        List<Entry> found = new ArrayList<>();
        try (Stream<Path> s = Files.list(dir)) {
            for (Path p : s.toList()) {
                if (!Files.isRegularFile(p)) continue;
                String name = p.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                String ext;
                if (lower.endsWith(".mp4")) ext = "MP4";
                else if (lower.endsWith(".avi")) ext = "AVI";
                else continue;

                long size = Files.size(p);
                FileTime ft = Files.getLastModifiedTime(p);
                Path thumb = thumbPathFor(p);
                found.add(new Entry(p, name, ext, size, ft.toMillis(), thumb));
            }
        } catch (IOException e) {
            MCphone.LOGGER.warn("[MCphone] Failed scanning videos directory: {}", e.toString());
        }
        found.sort(Comparator.comparingLong(Entry::modifiedMs).reversed());
        entries = List.copyOf(found);
    }

    public static List<Entry> entries() {
        return entries;
    }

    public static int count() {
        return entries.size();
    }

    public static Entry get(int idx) {
        if (idx < 0 || idx >= entries.size()) return null;
        return entries.get(idx);
    }

    public static Path thumbPathFor(Path videoFile) {
        return videoFile.resolveSibling(videoFile.getFileName().toString() + ".thumb.png");
    }

    public static void writeThumbnailFromRgb(Path videoFile, byte[] topDownRgb, int w, int h) {
        if (videoFile == null || topDownRgb == null || w <= 0 || h <= 0) return;
        try {
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            int[] argb = new int[w * h];
            for (int i = 0, p = 0; i < argb.length && p + 2 < topDownRgb.length; i++, p += 3) {
                int r = topDownRgb[p] & 0xFF;
                int g = topDownRgb[p + 1] & 0xFF;
                int b = topDownRgb[p + 2] & 0xFF;
                argb[i] = (r << 16) | (g << 8) | b;
            }
            img.setRGB(0, 0, w, h, argb, 0, w);
            Path thumb = thumbPathFor(videoFile);
            Files.createDirectories(thumb.getParent());
            ImageIO.write(img, "png", thumb.toFile());
        } catch (Throwable t) {
            MCphone.LOGGER.debug("[MCphone] Failed saving video thumbnail: {}", t.toString());
        }
    }

    public static ImageCodec.Texture thumbnail(Entry entry) {
        if (entry == null) return null;
        String key = entry.fileName();
        ImageCodec.Texture existing = THUMBS.get(key);
        if (existing != null) return existing;
        if (!Files.isRegularFile(entry.thumbnailPath())) return null;

        NativeImage ni = ImageCodec.readAndScale(entry.thumbnailPath(), THUMB_MAX_SIDE);
        if (ni == null) return null;
        ImageCodec.Texture tex = ImageCodec.upload(ni, "video_thumb_");
        THUMBS.put(key, tex);
        return tex;
    }

    public static void openVideo(Entry entry) {
        if (entry == null) return;
        if (Files.isRegularFile(entry.path())) {
            SystemFiles.openInFileManager(entry.path());
        }
    }

    public static void openFolder() {
        SystemFiles.openInFileManager(ensureDirectory());
    }

    public static boolean delete(Entry entry) {
        if (entry == null) return false;
        boolean deleted = false;
        try {
            deleted = Files.deleteIfExists(entry.path());
            Files.deleteIfExists(entry.thumbnailPath());
        } catch (IOException e) {
            MCphone.LOGGER.warn("[MCphone] Failed deleting video {}: {}", entry.path(), e.toString());
        }
        if (deleted) {
            ImageCodec.Texture old = THUMBS.remove(entry.fileName());
            if (old != null) ImageCodec.release(old);
            refresh();
        }
        return deleted;
    }

    public static void releaseAll() {
        for (ImageCodec.Texture tex : THUMBS.values()) {
            ImageCodec.release(tex);
        }
        THUMBS.clear();
    }

    public static String formatSize(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        double kb = bytes / 1024.0;
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.0f KB", kb);
        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }
}
