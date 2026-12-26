package ritmo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * "Mi Pareja": a dance partner that learns how YOU move.
 *
 * It is a Markov chain over dance moves (the four lanes). It keeps order-2 and
 * order-1 transition counts, predicts your next move from your last two,
 * and backs off to order-1, then to overall frequency, when it has not seen
 * enough. Every move you make teaches it, and the model is saved between sessions.
 */
public final class PartnerAI {
    private final int n;
    private final Map<Integer, int[]> order1 = new HashMap<>();
    private final Map<Integer, int[]> order2 = new HashMap<>();
    private final int[] freq;
    private int p1 = -1, p2 = -1;
    private int predictions, correct;

    public PartnerAI(int moves) {
        this.n = moves;
        this.freq = new int[moves];
    }

    /** Most likely next move, or -1 if it has no data yet. */
    public int predict() {
        if (p1 >= 0 && p2 >= 0) {
            int[] c = order2.get(p2 * n + p1);
            if (c != null && sum(c) >= 2) return argmax(c);
        }
        if (p1 >= 0) {
            int[] c = order1.get(p1);
            if (c != null && sum(c) >= 1) return argmax(c);
        }
        return sum(freq) > 0 ? argmax(freq) : -1;
    }

    /** Learn from a move. Returns true if the partner had predicted it. */
    public boolean observe(int move) {
        int pred = predict();
        boolean hit = pred == move;
        if (pred >= 0) {
            predictions++;
            if (hit) correct++;
        }
        if (p1 >= 0) order1.computeIfAbsent(p1, k -> new int[n])[move]++;
        if (p1 >= 0 && p2 >= 0) order2.computeIfAbsent(p2 * n + p1, k -> new int[n])[move]++;
        freq[move]++;
        p2 = p1;
        p1 = move;
        return hit;
    }

    /** Call at the start of each song so the end of one song does not leak into the next. */
    public void resetContext() {
        p1 = -1;
        p2 = -1;
    }

    public void resetStats() {
        predictions = 0;
        correct = 0;
    }

    /** Fraction of your moves the partner predicted correctly (0..1). */
    public double sync() {
        return predictions == 0 ? 0 : (double) correct / predictions;
    }

    public int predictions() { return predictions; }
    public int totalMovesLearned() { return sum(freq); }

    // ---- persistence -------------------------------------------------------

    public void save(Path file) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("f " + join(freq));
        order1.forEach((k, v) -> lines.add("o1 " + k + " " + join(v)));
        order2.forEach((k, v) -> lines.add("o2 " + k + " " + join(v)));
        if (file.getParent() != null) Files.createDirectories(file.getParent());
        Files.write(file, lines);
    }

    public void load(Path file) throws IOException {
        if (!Files.exists(file)) return;
        for (String line : Files.readAllLines(file)) {
            String[] t = line.trim().split("\\s+");
            if (t.length < 2) continue;
            switch (t[0]) {
                case "f" -> {
                    for (int i = 0; i < n && i + 1 < t.length; i++) freq[i] = Integer.parseInt(t[i + 1]);
                }
                case "o1", "o2" -> {
                    if (t.length < 2 + n) continue;
                    int key = Integer.parseInt(t[1]);
                    int[] c = new int[n];
                    for (int i = 0; i < n; i++) c[i] = Integer.parseInt(t[2 + i]);
                    (t[0].equals("o1") ? order1 : order2).put(key, c);
                }
                default -> { }
            }
        }
    }

    // ---- helpers -----------------------------------------------------------

    private static int sum(int[] a) {
        int s = 0;
        for (int v : a) s += v;
        return s;
    }

    private static int argmax(int[] a) {
        int best = 0;
        for (int i = 1; i < a.length; i++) if (a[i] > a[best]) best = i;
        return best;
    }

    private static String join(int[] a) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length; i++) sb.append(i == 0 ? "" : " ").append(a[i]);
        return sb.toString();
    }
}
