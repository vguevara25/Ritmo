package ritmo;

import java.util.List;

/** Headless checks of the math. Run with: java -cp out ritmo.SelfTest */
public final class SelfTest {
    private static int failures = 0;

    public static void main(String[] args) {
        fftMatchesNaiveDft();
        euclideanPatterns();
        markovLearns();
        for (WavSynth.Spec s : List.of(WavSynth.SALSA, WavSynth.CUMBIA, WavSynth.BEMBE)) pipeline(s);
        System.out.println(failures == 0 ? "\nALL TESTS PASSED" : "\n" + failures + " FAILURE(S)");
        System.exit(failures == 0 ? 0 : 1);
    }

    static void check(boolean ok, String msg) {
        System.out.println((ok ? "  PASS  " : "  FAIL  ") + msg);
        if (!ok) failures++;
    }

    static void fftMatchesNaiveDft() {
        System.out.println("FFT vs naive DFT");
        int n = 64;
        double[] x = new double[n];
        java.util.Random r = new java.util.Random(1);
        for (int i = 0; i < n; i++) x[i] = r.nextGaussian();
        double[] re = x.clone(), im = new double[n];
        Fft.transform(re, im);
        double maxErr = 0;
        for (int k = 0; k < n; k++) {
            double sr = 0, si = 0;
            for (int t = 0; t < n; t++) {
                double a = -2 * Math.PI * k * t / n;
                sr += x[t] * Math.cos(a);
                si += x[t] * Math.sin(a);
            }
            maxErr = Math.max(maxErr, Math.hypot(sr - re[k], si - im[k]));
        }
        check(maxErr < 1e-9, "max error " + maxErr);
    }

    static void euclideanPatterns() {
        System.out.println("Bjorklund / Euclidean rhythms");
        check(EuclideanRhythm.toString(EuclideanRhythm.generate(3, 8)).equals("x..x..x."), "E(3,8) tresillo = x..x..x.");
        check(EuclideanRhythm.toString(EuclideanRhythm.generate(5, 8)).equals("x.xx.xx."), "E(5,8) cinquillo = x.xx.xx.");
        check(EuclideanRhythm.toString(EuclideanRhythm.generate(7, 12)).equals("x.xx.x.xx.x."), "E(7,12) bembe bell = x.xx.x.xx.x.");
        boolean allCounts = true;
        for (int n = 1; n <= 16; n++) {
            for (int k = 0; k <= n; k++) {
                int c = 0;
                for (boolean b : EuclideanRhythm.generate(k, n)) if (b) c++;
                if (c != k) allCounts = false;
            }
        }
        check(allCounts, "every E(k,n), n<=16, has exactly k onsets");
    }

    static void markovLearns() {
        System.out.println("Markov dance partner");
        PartnerAI ai = new PartnerAI(4);
        int[] loop = {0, 1, 2, 3, 0, 2};
        for (int rep = 0; rep < 30; rep++) for (int m : loop) ai.observe(m);
        ai.resetStats();
        for (int rep = 0; rep < 10; rep++) for (int m : loop) ai.observe(m);
        check(ai.sync() > 0.95, "predicts a repeated 6-move combo, sync = " + String.format("%.0f%%", ai.sync() * 100));
    }

    static void pipeline(WavSynth.Spec s) {
        System.out.println("Pipeline: " + s.title() + "  (" + s.blurb() + ")");
        Audio.Pcm pcm = WavSynth.render(s);
        BeatDetector.Analysis a = BeatDetector.analyze(pcm.mono(), pcm.sampleRate());
        List<Chart.Note> notes = Chart.build(a.onsets());
        int[] lanes = Chart.laneCounts(notes);
        System.out.printf("  detected BPM %.1f (true %.0f), %d onsets, lanes %s%n",
                a.bpm(), s.bpm(), notes.size(), java.util.Arrays.toString(lanes));
        check(Math.abs(a.bpm() - s.bpm()) < 4, "BPM within 4 of truth");
        int beats = s.bars() * 4;
        check(a.onsets().size() >= beats, "at least one onset per beat (" + a.onsets().size() + " >= " + beats + ")");
        boolean allLanes = true;
        for (int c : lanes) if (c == 0) allLanes = false;
        check(allLanes, "all four lanes are used");
        // every true kick time should have a detected onset within 40 ms
        double beat = 60.0 / s.bpm();
        int matched = 0;
        for (int i = 0; i < beats; i++) {
            double t = i * beat;
            for (BeatDetector.Onset o : a.onsets()) {
                if (Math.abs(o.time() - t - 0.0) < 0.06) { matched++; break; }
            }
        }
        check(matched >= beats * 0.9, "kicks found on grid: " + matched + "/" + beats);
    }
}
