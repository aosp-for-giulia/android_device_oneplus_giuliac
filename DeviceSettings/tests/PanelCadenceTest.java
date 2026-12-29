// SPDX-License-Identifier: Apache-2.0
// Run with the OnePlusSettings Kotlin jar and kotlin-stdlib on the host classpath.
import java.util.Objects;
import org.lineageos.settings.oneplus.PanelCadence;

public class PanelCadenceTest {
    private static final long SECOND = 1_000_000_000L;
    private final PanelCadence cadence = new PanelCadence();
    private final long[] edges = new long[32];
    private long now = 60 * SECOND;

    private void pulse(long interval) {
        System.arraycopy(edges, 0, edges, 1, edges.length - 1);
        now += interval;
        edges[0] = now;
    }

    private void run(int hz, int count) {
        for (int i = 0; i < count; i++) pulse(SECOND / hz);
    }

    private void expect(Integer expected) {
        Integer actual = cadence.sample(edges, now);
        if (!Objects.equals(actual, expected)) {
            throw new AssertionError("Expected " + expected + " Hz, got " + actual + " Hz");
        }
    }

    private void expectDozeSample(long entry, boolean confirmed) {
        if ((cadence.getOneHzPeriodStart() >= entry) != confirmed) {
            throw new AssertionError("Unexpected 1 Hz confirmation after AOD entry");
        }
    }

    private void testDozeEntry() {
        run(1, 2);
        expect(1);
        long entry = now + SECOND / 2;
        pulse(SECOND);
        expect(1);
        expectDozeSample(entry, false); // Interval straddles AOD entry.

        cadence.onRedraw(now);
        run(30, 6);
        expect(1);
        expectDozeSample(entry, false); // The filter retained the old reading.
        run(30, 6);
        expect(30);
        expectDozeSample(entry, false);
        run(20, 1);
        run(10, 2);
        run(5, 3);
        expect(30);
        expectDozeSample(entry, false);
        pulse(SECOND);
        expect(1);
        expectDozeSample(entry, true);
    }

    private void test() {
        expect(null);
        pulse(SECOND);
        expect(null);
        for (int hz : new int[]{60, 90, 120, 30, 20, 15, 10, 5, 1}) {
            run(hz, 10);
            expect(hz);
        }

        // The monitor's own update must not turn an idle reading into a loop.
        cadence.onRedraw(now);
        run(120, 24);
        expect(1);
        run(20, 1);
        run(10, 2);
        run(5, 3);
        expect(1);
        run(1, 1);
        expect(1);

        // A real gesture following idle and a seamless timing change.
        run(120, 10);
        expect(120);
        cadence.onRedraw(now);
        run(90, 7);
        expect(90);
        for (int i = 0; i < 24; i++) pulse(SECOND / 90 + (i % 2 == 0 ? 250000 : -250000));
        expect(90);
        now += 3 * SECOND;
        expect(null);
    }

    public static void main(String[] args) {
        new PanelCadenceTest().test();
        new PanelCadenceTest().testDozeEntry();
    }
}
