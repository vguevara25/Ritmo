package ritmo;

import java.util.Random;

/**
 * Synthesizes the built-in demo tracks from scratch (no audio files needed).
 * Percussion lines are Euclidean rhythms, so every demo track is also a demo
 * of the number theory behind Latin music.
 */
public final class WavSynth {
    public static final int SR = 44100;

    public record Spec(String title, String blurb, double bpm, int bars, int steps,
                       int clave, int perc) {}

    public static final Spec SALSA = new Spec("Salsa Tresillo",
            "clave E(3,8) + conga E(5,8) at 100 BPM", 100, 20, 8, 3, 5);
    public static final Spec CUMBIA = new Spec("Cumbia Cinquillo",
            "clave E(5,8) + conga E(3,8) at 92 BPM", 92, 18, 8, 5, 3);
    public static final Spec BEMBE = new Spec("Bembe Bell",
            "bell E(7,12) + conga E(5,12) at 108 BPM", 108, 20, 12, 7, 5);

    private WavSynth() {}

    public static Audio.Pcm render(Spec s) {
        double beat = 60.0 / s.bpm();
        double barSec = 4 * beat;
        float[] out = new float[(int) (SR * (s.bars() * barSec + 0.6))];
        Random rng = new Random(7);

        boolean[] clave = EuclideanRhythm.generate(s.clave(), s.steps());
        boolean[] perc = EuclideanRhythm.rotate(EuclideanRhythm.generate(s.perc(), s.steps()), 1);

        for (int bar = 0; bar < s.bars(); bar++) {
            double t0 = bar * barSec;
            for (int b = 0; b < 4; b++) {
                double amp = (b == 0) ? 0.95 : 0.7;      // downbeat a bit stronger
                kick(out, t0 + b * beat, amp);
            }
            for (int st = 0; st < s.steps(); st++) {
                double t = t0 + st * barSec / s.steps();
                if (clave[st]) click(out, t, 0.55, rng);
                if (perc[st]) conga(out, t, 0.6);
            }
        }
        float peak = 1e-6f;
        for (float v : out) peak = Math.max(peak, Math.abs(v));
        for (int i = 0; i < out.length; i++) out[i] = out[i] / peak * 0.9f;
        return Audio.fromMono(s.title(), out, SR);
    }

    private static void kick(float[] o, double t, double amp) {
        int start = (int) (t * SR);
        int len = (int) (0.28 * SR);
        double phase = 0;
        for (int i = 0; i < len && start + i < o.length; i++) {
            double x = i / (double) SR;
            double f = 48 + 95 * Math.exp(-x * 32);
            phase += 2 * Math.PI * f / SR;
            o[start + i] += (float) (amp * Math.exp(-x * 13) * Math.sin(phase));
        }
    }

    private static void click(float[] o, double t, double amp, Random rng) {
        int start = (int) (t * SR);
        int len = (int) (0.07 * SR);
        for (int i = 0; i < len && start + i < o.length; i++) {
            double x = i / (double) SR;
            double tone = Math.sin(2 * Math.PI * 2500 * x) * Math.exp(-x * 75);
            double noise = (rng.nextDouble() * 2 - 1) * Math.exp(-x * 140) * 0.35;
            o[start + i] += (float) (amp * (tone + noise));
        }
    }

    private static void conga(float[] o, double t, double amp) {
        int start = (int) (t * SR);
        int len = (int) (0.2 * SR);
        double phase = 0;
        for (int i = 0; i < len && start + i < o.length; i++) {
            double x = i / (double) SR;
            double f = 230 + 90 * Math.exp(-x * 45);
            phase += 2 * Math.PI * f / SR;
            o[start + i] += (float) (amp * Math.exp(-x * 20) * Math.sin(phase));
        }
    }
}
