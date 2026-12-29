import com.november.mcphone.feature.recorder.client.BuiltinAviBackend;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Verifies pure-Java RIFF MJPEG/PCM AVI muxing structure without needing Minecraft runtime.
 */
public final class BuiltinAviBackendTest {

    private static int checks = 0;
    private static final List<String> failures = new ArrayList<>();

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) failures.add(what);
    }

    private static int readIntLE(byte[] b, int off) {
        return (b[off] & 0xFF)
                | ((b[off + 1] & 0xFF) << 8)
                | ((b[off + 2] & 0xFF) << 16)
                | ((b[off + 3] & 0xFF) << 24);
    }

    private static boolean containsAscii(byte[] haystack, String needle) {
        byte[] n = needle.getBytes(StandardCharsets.US_ASCII);
        outer:
        for (int i = 0; i <= haystack.length - n.length; i++) {
            for (int j = 0; j < n.length; j++) {
                if (haystack[i + j] != n[j]) continue outer;
            }
            return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        Path out = Files.createTempFile("mcphone-avi-test-", ".avi");
        try {
            int w = 64;
            int h = 48;
            byte[] rgb = new byte[w * h * 3];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int p = (y * w + x) * 3;
                    rgb[p] = (byte) ((x * 4) & 0xFF);
                    rgb[p + 1] = (byte) ((y * 5) & 0xFF);
                    rgb[p + 2] = (byte) 0x80;
                }
            }
            byte[] pcm = new byte[1470 * 2];
            for (int i = 0; i < pcm.length; i += 2) {
                short sample = (short) (Math.sin(i * 0.1) * 4000);
                pcm[i] = (byte) (sample & 0xFF);
                pcm[i + 1] = (byte) ((sample >> 8) & 0xFF);
            }

            try (BuiltinAviBackend avi = new BuiltinAviBackend(out, w, h, 30, 0.8f, true)) {
                avi.writeRgbFrame(rgb);
                avi.writeRgbFrame(rgb);
                avi.writeRgbFrame(rgb);
                avi.writeAudioPcm(pcm, pcm.length);
                check(avi.frameCount() == 3, "wrote 3 video frames");
                avi.finish();
            }

            byte[] bytes = Files.readAllBytes(out);
            check(bytes.length > 512, "AVI file is non-empty");
            check(new String(bytes, 0, 4, StandardCharsets.US_ASCII).equals("RIFF"), "RIFF header");
            check(new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("AVI "), "AVI fourCC");
            check(readIntLE(bytes, 4) == bytes.length - 8, "RIFF chunk size matches file size - 8");
            check(containsAscii(bytes, "hdrl"), "hdrl list present");
            check(containsAscii(bytes, "movi"), "movi list present");
            check(containsAscii(bytes, "idx1"), "idx1 index present");
            check(containsAscii(bytes, "00dc"), "video frame chunk present");
            check(containsAscii(bytes, "01wb"), "audio PCM chunk present");
        } finally {
            Files.deleteIfExists(out);
        }

        if (!failures.isEmpty()) {
            System.err.println("FAIL " + failures.size() + " / " + checks);
            failures.forEach(f -> System.err.println("  - " + f));
            System.exit(1);
        }
        System.out.println("BuiltinAviBackendTest PASS (" + checks + " checks)");
    }
}
