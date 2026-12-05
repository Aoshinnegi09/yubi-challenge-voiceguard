package voiceguard;

import java.util.*;

public final class Stats {
    private Stats() {}

    /** Wilson score interval, z = 1.96. With no data the interval is [0,1]. */
    public static double[] wilson(long successes, long n) {
        if (successes < 0 || successes > n) throw new IllegalArgumentException("need 0 <= successes <= n");
        if (n == 0) return new double[] {0, 1};
        double z = 1.959963984540054, p = successes / (double) n, z2 = z * z;
        double centre = (p + z2 / (2 * n)) / (1 + z2 / n);
        double half = z * Math.sqrt(p * (1 - p) / n + z2 / (4.0 * n * n)) / (1 + z2 / n);
        return new double[] {successes == 0 ? 0 : Math.max(0, centre - half), successes == n ? 1 : Math.min(1, centre + half)};
    }

    /** Nearest-rank percentile; 0 for an empty list. */
    public static long percentile(List<Long> values, int pct) {
        if (values.isEmpty()) return 0;
        List<Long> s = values.stream().sorted().toList();
        return s.get(Math.max(0, (int) Math.ceil(pct / 100.0 * s.size()) - 1));
    }
}
