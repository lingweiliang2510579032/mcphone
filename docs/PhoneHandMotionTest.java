import com.november.mcphone.core.client.PhoneHandMotion;

import java.util.ArrayList;
import java.util.List;

/**
 * Assertions for {@link PhoneHandMotion} raise/lower smoothstep curve and state transitions.
 */
public final class PhoneHandMotionTest {

    private static int checks = 0;
    private static final List<String> failures = new ArrayList<>();

    private static void check(boolean cond, String what) {
        checks++;
        if (!cond) failures.add(what);
    }

    private static void near(float actual, float expected, float eps, String what) {
        checks++;
        if (Math.abs(actual - expected) > eps) {
            failures.add(what + " expected=" + expected + " actual=" + actual);
        }
    }

    public static void main(String[] args) {
        PhoneHandMotion.reset();
        near(PhoneHandMotion.progress(0L), 0.0f, 1e-5f, "uninitialized progress is 0");

        long t0 = 1_000_000_000L;
        PhoneHandMotion.setRaised(false, t0);
        near(PhoneHandMotion.progress(t0), 0.0f, 1e-5f, "first initialization lowered stays 0");

        PhoneHandMotion.setRaised(true, t0);
        near(PhoneHandMotion.progress(t0), 0.0f, 1e-5f, "at t0 raise starts at 0");

        long d = PhoneHandMotion.DURATION_NS;
        float q1 = PhoneHandMotion.progress(t0 + d / 4L);
        float mid = PhoneHandMotion.progress(t0 + d / 2L);
        float q3 = PhoneHandMotion.progress(t0 + (d * 3L) / 4L);
        float done = PhoneHandMotion.progress(t0 + d + 1_000L);

        check(q1 > 0.0f && q1 < mid, "quarter progress strictly in (0, mid)");
        near(mid, 0.5f, 1e-4f, "midpoint smoothstep is 0.5");
        check(q3 > mid && q3 < 1.0f, "three-quarter progress strictly in (mid, 1)");
        near(done, 1.0f, 1e-5f, "after duration progress reaches 1");

        // Mid-transition reversal preserves current progress and smoothly returns
        long tMid = t0 + d + 10_000L;
        PhoneHandMotion.setRaised(false, tMid);
        float atDropMid = PhoneHandMotion.progress(tMid + d / 2L);
        near(atDropMid, 0.5f, 1e-4f, "lower midpoint smoothstep is 0.5");
        PhoneHandMotion.setRaised(true, tMid + d / 2L);
        float immediate = PhoneHandMotion.progress(tMid + d / 2L);
        near(immediate, 0.5f, 1e-3f, "interrupt preserves progress without jump");
        near(PhoneHandMotion.progress(tMid + d * 2L), 1.0f, 1e-5f, "after interruption completes to 1");

        PhoneHandMotion.reset();
        near(PhoneHandMotion.progress(tMid + d * 3L), 0.0f, 1e-5f, "reset returns 0");

        if (!failures.isEmpty()) {
            System.err.println("FAIL " + failures.size() + " / " + checks);
            failures.forEach(f -> System.err.println("  - " + f));
            System.exit(1);
        }
        System.out.println("PhoneHandMotionTest PASS (" + checks + " checks)");
    }
}
