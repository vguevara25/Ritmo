package ritmo;

import java.util.ArrayList;
import java.util.List;

/**
 * Bjorklund's algorithm: spread k onsets as evenly as possible over n steps.
 * It is Euclid's GCD algorithm in disguise. E(3,8) is the tresillo,
 * E(5,8) is the cinquillo (up to rotation), and E(7,12) is the bembe bell.
 */
public final class EuclideanRhythm {
    private EuclideanRhythm() {}

    public static boolean[] generate(int k, int n) {
        if (n <= 0 || k < 0 || k > n) throw new IllegalArgumentException("need 0 <= k <= n, n > 0");
        if (k == 0) return new boolean[n];

        List<List<Boolean>> a = new ArrayList<>();
        List<List<Boolean>> b = new ArrayList<>();
        for (int i = 0; i < k; i++) a.add(new ArrayList<>(List.of(true)));
        for (int i = 0; i < n - k; i++) b.add(new ArrayList<>(List.of(false)));

        while (b.size() > 1) {
            int m = Math.min(a.size(), b.size());
            List<List<Boolean>> merged = new ArrayList<>();
            for (int i = 0; i < m; i++) {
                List<Boolean> g = new ArrayList<>(a.get(i));
                g.addAll(b.get(i));
                merged.add(g);
            }
            List<List<Boolean>> rest = a.size() > m
                    ? new ArrayList<>(a.subList(m, a.size()))
                    : new ArrayList<>(b.subList(m, b.size()));
            a = merged;
            b = rest;
        }

        boolean[] out = new boolean[n];
        int idx = 0;
        for (List<Boolean> g : a) for (boolean v : g) out[idx++] = v;
        for (List<Boolean> g : b) for (boolean v : g) out[idx++] = v;
        return out;
    }

    public static boolean[] rotate(boolean[] p, int by) {
        int n = p.length;
        boolean[] out = new boolean[n];
        for (int i = 0; i < n; i++) out[(i + by % n + n) % n] = p[i];
        return out;
    }

    public static String toString(boolean[] p) {
        StringBuilder sb = new StringBuilder();
        for (boolean v : p) sb.append(v ? 'x' : '.');
        return sb.toString();
    }
}
