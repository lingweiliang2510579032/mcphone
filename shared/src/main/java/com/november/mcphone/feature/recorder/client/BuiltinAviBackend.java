package com.november.mcphone.feature.recorder.client;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Zero-dependency pure-Java RIFF MJPEG + 16-bit PCM AVI container writer.
 * Generates standard playable .avi files without requiring external executables.
 */
public final class BuiltinAviBackend implements AutoCloseable {

    private record IndexEntry(String fourCC, int offsetFromMovi, int size) {}

    private final Path outputPath;
    private final int width;
    private final int height;
    private final int fps;
    private final float jpegQuality;
    private final boolean hasAudio;
    private final BufferedOutputStream out;
    private final List<IndexEntry> index = new ArrayList<>();

    private long filePos = 0L;
    private long moviListSizePos = -1L;
    private long moviFourCCPos = -1L;
    private long avihTotalFramesPos = -1L;
    private long avihMaxBytesPos = -1L;
    private long avihSugBufPos = -1L;
    private long vidStrhLengthPos = -1L;
    private long vidStrhSugBufPos = -1L;
    private long audStrhLengthPos = -1L;

    private int frameCount = 0;
    private long totalAudioBytes = 0L;
    private int maxFrameBytes = 65536;
    private boolean finished = false;

    public BuiltinAviBackend(Path outputPath, int width, int height, int fps, float jpegQuality, boolean hasAudio)
            throws IOException {
        if (width <= 0 || height <= 0 || fps <= 0) {
            throw new IllegalArgumentException("Invalid AVI video dimensions or fps");
        }
        this.outputPath = outputPath;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.jpegQuality = Math.max(0.25f, Math.min(0.98f, jpegQuality));
        this.hasAudio = hasAudio;
        Files.createDirectories(outputPath.getParent());
        this.out = new BufferedOutputStream(Files.newOutputStream(outputPath), 128 * 1024);
        writeHeaders();
    }

    public static byte[] encodeRgbToJpeg(byte[] rgbTopDown, int width, int height, float quality) throws IOException {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        int[] argb = new int[width * height];
        for (int i = 0, p = 0; i < argb.length && p + 2 < rgbTopDown.length; i++, p += 3) {
            int r = rgbTopDown[p] & 0xFF;
            int g = rgbTopDown[p + 1] & 0xFF;
            int b = rgbTopDown[p + 2] & 0xFF;
            argb[i] = (r << 16) | (g << 8) | b;
        }
        img.setRGB(0, 0, width, height, argb, 0, width);

        ByteArrayOutputStream baos = new ByteArrayOutputStream(Math.max(16384, (width * height) / 8));
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            ImageIO.write(img, "jpeg", baos);
            return baos.toByteArray();
        }
        ImageWriter writer = writers.next();
        try (MemoryCacheImageOutputStream mcios = new MemoryCacheImageOutputStream(baos)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            if (param.canWriteCompressed()) {
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(Math.max(0.25f, Math.min(0.98f, quality)));
            }
            writer.setOutput(mcios);
            writer.write(null, new IIOImage(img, null, null), param);
        } finally {
            writer.dispose();
        }
        return baos.toByteArray();
    }

    public synchronized void writeRgbFrame(byte[] rgbTopDown) throws IOException {
        byte[] jpeg = encodeRgbToJpeg(rgbTopDown, width, height, jpegQuality);
        writeJpegFrame(jpeg);
    }

    public synchronized void writeJpegFrame(byte[] jpeg) throws IOException {
        if (finished || jpeg == null || jpeg.length == 0) return;
        writeChunk("00dc", jpeg, jpeg.length);
        frameCount++;
        if (jpeg.length > maxFrameBytes) maxFrameBytes = jpeg.length;
    }

    public synchronized void writeAudioPcm(byte[] pcmData, int len) throws IOException {
        if (finished || !hasAudio || pcmData == null || len <= 0) return;
        writeChunk("01wb", pcmData, len);
        totalAudioBytes += len;
    }

    public int frameCount() {
        return frameCount;
    }

    public synchronized void finish() throws IOException {
        if (finished) return;
        finished = true;

        long moviEndPos = filePos;
        long moviListSize = moviEndPos - (moviFourCCPos);

        // Write idx1 chunk
        writeFourCC("idx1");
        writeIntLE(index.size() * 16);
        for (IndexEntry e : index) {
            writeFourCC(e.fourCC());
            writeIntLE(0x10); // AVIIF_KEYFRAME
            writeIntLE(e.offsetFromMovi());
            writeIntLE(e.size());
        }
        out.flush();
        out.close();

        long totalFileSize = Files.size(outputPath);
        int riffSize = (int) Math.min(Integer.MAX_VALUE, totalFileSize - 8L);

        try (RandomAccessFile raf = new RandomAccessFile(outputPath.toFile(), "rw")) {
            // Patch RIFF size
            raf.seek(4L);
            patchIntLE(raf, riffSize);

            // Patch avih fields
            raf.seek(avihMaxBytesPos);
            patchIntLE(raf, Math.max(100000, maxFrameBytes * fps));
            raf.seek(avihTotalFramesPos);
            patchIntLE(raf, frameCount);
            raf.seek(avihSugBufPos);
            patchIntLE(raf, maxFrameBytes);

            // Patch video strh
            raf.seek(vidStrhSugBufPos);
            patchIntLE(raf, maxFrameBytes);
            raf.seek(vidStrhLengthPos);
            patchIntLE(raf, frameCount);

            // Patch optional audio strh length in samples
            if (hasAudio && audStrhLengthPos > 0) {
                int samples = (int) Math.min(Integer.MAX_VALUE, totalAudioBytes / AudioRecorder.BLOCK_ALIGN);
                raf.seek(audStrhLengthPos);
                patchIntLE(raf, samples);
            }

            // Patch LIST movi size
            raf.seek(moviListSizePos);
            patchIntLE(raf, (int) Math.min(Integer.MAX_VALUE, moviListSize));
        }
    }

    @Override
    public void close() throws IOException {
        finish();
    }

    private void writeHeaders() throws IOException {
        writeFourCC("RIFF");
        writeIntLE(0); // patched later
        writeFourCC("AVI ");

        // Calculate hdrl size
        int avihChunkSize = 64; // 8 + 56
        int vidStrlPayload = 4 + (8 + 56) + (8 + 40);
        int vidStrlChunkSize = 8 + vidStrlPayload;
        int audStrlPayload = hasAudio ? (4 + (8 + 56) + (8 + 18)) : 0;
        int audStrlChunkSize = hasAudio ? (8 + audStrlPayload) : 0;
        int hdrlPayload = 4 + avihChunkSize + vidStrlChunkSize + audStrlChunkSize;

        writeFourCC("LIST");
        writeIntLE(hdrlPayload);
        writeFourCC("hdrl");

        // avih (56 bytes)
        writeFourCC("avih");
        writeIntLE(56);
        writeIntLE(1_000_000 / fps); // dwMicroSecPerFrame
        avihMaxBytesPos = filePos;
        writeIntLE(maxFrameBytes * fps);
        writeIntLE(0); // padding granularity
        writeIntLE(0x10); // AVIF_HASINDEX
        avihTotalFramesPos = filePos;
        writeIntLE(0); // total frames patched later
        writeIntLE(0); // initial frames
        writeIntLE(hasAudio ? 2 : 1);
        avihSugBufPos = filePos;
        writeIntLE(maxFrameBytes);
        writeIntLE(width);
        writeIntLE(height);
        writeIntLE(0);
        writeIntLE(0);
        writeIntLE(0);
        writeIntLE(0);

        // Video LIST strl
        writeFourCC("LIST");
        writeIntLE(vidStrlPayload);
        writeFourCC("strl");

        // Video strh (56 bytes)
        writeFourCC("strh");
        writeIntLE(56);
        writeFourCC("vids");
        writeFourCC("MJPG");
        writeIntLE(0); // flags
        writeShortLE(0); // priority
        writeShortLE(0); // language
        writeIntLE(0); // initial frames
        writeIntLE(1); // scale
        writeIntLE(fps); // rate
        writeIntLE(0); // start
        vidStrhLengthPos = filePos;
        writeIntLE(0); // length patched later
        vidStrhSugBufPos = filePos;
        writeIntLE(maxFrameBytes);
        writeIntLE(-1); // quality
        writeIntLE(0); // sample size
        writeShortLE(0);
        writeShortLE(0);
        writeShortLE(width);
        writeShortLE(height);

        // Video strf (BITMAPINFOHEADER 40 bytes)
        writeFourCC("strf");
        writeIntLE(40);
        writeIntLE(40); // biSize
        writeIntLE(width);
        writeIntLE(height);
        writeShortLE(1); // planes
        writeShortLE(24); // bitCount
        writeFourCC("MJPG");
        writeIntLE(width * height * 3);
        writeIntLE(0);
        writeIntLE(0);
        writeIntLE(0);
        writeIntLE(0);

        if (hasAudio) {
            writeFourCC("LIST");
            writeIntLE(audStrlPayload);
            writeFourCC("strl");

            writeFourCC("strh");
            writeIntLE(56);
            writeFourCC("auds");
            writeIntLE(0); // handler
            writeIntLE(0); // flags
            writeShortLE(0);
            writeShortLE(0);
            writeIntLE(0); // initial frames
            writeIntLE(AudioRecorder.BLOCK_ALIGN); // scale
            writeIntLE(AudioRecorder.SAMPLE_RATE * AudioRecorder.BLOCK_ALIGN); // rate
            writeIntLE(0); // start
            audStrhLengthPos = filePos;
            writeIntLE(0); // sample length patched later
            writeIntLE(8820); // suggested buffer
            writeIntLE(-1);
            writeIntLE(AudioRecorder.BLOCK_ALIGN);
            writeShortLE(0);
            writeShortLE(0);
            writeShortLE(0);
            writeShortLE(0);

            writeFourCC("strf");
            writeIntLE(18);
            writeShortLE(1); // PCM
            writeShortLE(AudioRecorder.CHANNELS);
            writeIntLE(AudioRecorder.SAMPLE_RATE);
            writeIntLE(AudioRecorder.SAMPLE_RATE * AudioRecorder.BLOCK_ALIGN);
            writeShortLE(AudioRecorder.BLOCK_ALIGN);
            writeShortLE(AudioRecorder.BITS_PER_SAMPLE);
            writeShortLE(0);
        }

        // LIST movi
        writeFourCC("LIST");
        moviListSizePos = filePos;
        writeIntLE(0); // patched later
        moviFourCCPos = filePos;
        writeFourCC("movi");
    }

    private void writeChunk(String fourCC, byte[] data, int len) throws IOException {
        int relOffset = (int) (filePos - moviFourCCPos);
        writeFourCC(fourCC);
        writeIntLE(len);
        out.write(data, 0, len);
        filePos += len;
        if ((len & 1) != 0) {
            out.write(0);
            filePos++;
        }
        index.add(new IndexEntry(fourCC, relOffset, len));
    }

    private void writeFourCC(String cc) throws IOException {
        byte[] b = cc.getBytes(StandardCharsets.US_ASCII);
        out.write(b, 0, 4);
        filePos += 4;
    }

    private void writeIntLE(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        out.write((v >>> 16) & 0xFF);
        out.write((v >>> 24) & 0xFF);
        filePos += 4;
    }

    private void writeShortLE(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >>> 8) & 0xFF);
        filePos += 2;
    }

    private static void patchIntLE(RandomAccessFile raf, int v) throws IOException {
        raf.write(v & 0xFF);
        raf.write((v >>> 8) & 0xFF);
        raf.write((v >>> 16) & 0xFF);
        raf.write((v >>> 24) & 0xFF);
    }
}
