import com.november.mcphone.feature.recorder.client.BuiltinAviBackend;
import com.november.mcphone.feature.recorder.client.ReplayBuffer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Assertions for {@link ReplayBuffer} window retention, memory cap eviction, and AVI export.
 */
public final class ReplayBufferTest {

    private static int checks = 0;
    private static final List<String> failures = new ArrayList<>();

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) failures.add(what);
    }

    public static void main(String[] args) throws Exception {
        // Test time-window eviction
        ReplayBuffer timeBuf = new ReplayBuffer();
        byte[] dummyJpeg = new byte[]{(byte) 0xFF, (byte) 0xD8, 1, 2, 3, (byte) 0xFF, (byte) 0xD9};
        timeBuf.pushFrame(dummyJpeg, 64, 48, 1_000L, 5);
        timeBuf.pushFrame(dummyJpeg, 64, 48, 3_000L, 5);
        timeBuf.pushFrame(dummyJpeg, 64, 48, 8_500L, 5); // cutoff = 3500 -> drops 1000 and 3000
        List<ReplayBuffer.BufferedFrame> snap = timeBuf.snapshot();
        check(snap.size() == 1, "expired frames evicted leaving 1 frame");
        check(snap.get(0).capturedAtMs() == 8_500L, "retained frame is latest");

        // Test memory cap eviction (min constructor floor is 256 KiB)
        long cap = 300L * 1024L;
        ReplayBuffer memBuf = new ReplayBuffer(cap);
        byte[] chunk = new byte[120 * 1024];
        chunk[0] = 1;
        memBuf.pushFrame(chunk, 32, 32, 100L, 60);
        memBuf.pushFrame(chunk, 32, 32, 200L, 60);
        memBuf.pushFrame(chunk, 32, 32, 300L, 60); // 360 KiB > 300 KiB -> oldest evicted -> 240 KiB
        check(memBuf.size() == 2, "over-budget frame evicted");
        check(memBuf.currentBytes() <= cap, "memory usage remains within ceiling");
        check(memBuf.snapshot().get(0).capturedAtMs() == 200L, "oldest frame evicted in FIFO order");

        memBuf.clear();
        check(memBuf.size() == 0 && memBuf.currentBytes() == 0L, "clear resets buffer");

        // Test real JPEG replay export to temp AVI file
        int w = 48;
        int h = 32;
        byte[] rgb = new byte[w * h * 3];
        byte[] realJpeg = BuiltinAviBackend.encodeRgbToJpeg(rgb, w, h, 0.8f);
        memBuf.pushFrame(realJpeg, w, h, 1000L, 10);
        memBuf.pushFrame(realJpeg, w, h, 1050L, 10);

        Path out = Files.createTempFile("mcphone-replay-test-", ".avi");
        try {
            Path written = memBuf.exportToAvi(out, 20);
            check(written != null && Files.exists(written), "exportToAvi writes output file");
            byte[] aviBytes = Files.readAllBytes(out);
            check(aviBytes.length > 256, "exported replay AVI is non-empty");
            check(new String(aviBytes, 0, 4, StandardCharsets.US_ASCII).equals("RIFF"), "exported replay starts with RIFF");
            check(new String(aviBytes, 8, 4, StandardCharsets.US_ASCII).equals("AVI "), "exported replay is AVI ");
        } finally {
            Files.deleteIfExists(out);
        }

        if (!failures.isEmpty()) {
            System.err.println("FAIL " + failures.size() + " / " + checks);
            failures.forEach(f -> System.err.println("  - " + f));
            System.exit(1);
        }
        System.out.println("ReplayBufferTest PASS (" + checks + " checks)");
    }
}
