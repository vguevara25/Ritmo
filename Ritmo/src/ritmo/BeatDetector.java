package ritmo;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the musical onsets (drum hits, bass notes, guitar strums) in raw audio.
 *
 * Method: slide a 1024-sample window over the signal, FFT each window, and
 * measure SPECTRAL FLUX, the total amount the log-magnitude spectrum went up
 * since the previous window. A sudden hit makes many frequency bins jump at
 * once, so flux spikes. Peaks above an adaptive local threshold are onsets.
 * The spectral centroid at each onset says whether it was a low thump or a
 * high click, which the chart builder uses to choose a lane.
 */
public final class BeatDetector {
    public static final int WIN = 1024;
    public static final int HOP = 512;

    public record Onset(double time, double strength, double centroid) {}

    public record Analysis(List<Onset> onsets, double bpm) {}

    private BeatDetector() {}

    public static Analysis analyze(float[] x, int sampleRate) {
        int frames = (x.length - WIN) / HOP + 1;
        if (frames < 8) return new Analysis(List.of(), 0);

        double[] flux = new double[frames];
        double[] centroid = new double[frames];
        double[] prev = new double[WIN / 2];
        double[] buf = new double[WIN];

        for (int f = 0; f < frames; f++) {
            int off = f * HOP;
            for (int i = 0; i < WIN; i++) buf[i] = x[off + i];
            double[] mag = Fft.magnitudes(buf);
            double fl = 0, num = 0, den = 0;
            for (int k = 0; k < mag.length; k++) {
                double lm = Math.log1p(10 * mag[k]);
                double d = lm - prev[k];
                if (d > 0) fl += d;
                prev[k] = lm;
                num += k * mag[k];
                den += mag[k];
            }
            flux[f] = fl;
            centroid[f] = den > 1e-9 ? (num / den) * sampleRate / WIN : 0;
        }

        double mean = 0;
        for (double v : flux) mean += v;
        mean /= frames;

        double framesPerSec = (double) sampleRate / HOP;
        int w = (int) Math.round(0.09 * framesPerSec);          // local-average half window
        int pk = 3;                                              // must be max within +-pk frames
        int minGap = (int) Math.round(0.11 * framesPerSec);      // no two onsets closer than 110 ms
        double delta = 0.15 * mean;

        List<Onset> onsets = new ArrayList<>();
        int last = -minGap;
        for (int i = pk; i < frames - pk; i++) {
            int lo = Math.max(0, i - w), hi = Math.min(frames - 1, i + w);
            double local = 0;
            for (int j = lo; j <= hi; j++) local += flux[j];
            local /= (hi - lo + 1);
            if (flux[i] < local * 1.4 + delta) continue;
            boolean isMax = true;
            for (int j = i - pk; j <= i + pk; j++) {
                if (flux[j] > flux[i]) { isMax = false; break; }
            }
            if (!isMax || i - last < minGap) continue;
            double t = (i * (double) HOP + WIN / 2.0) / sampleRate;
            onsets.add(new Onset(t, flux[i], centroid[i]));
            last = i;
        }
        return new Analysis(onsets, estimateBpm(flux, framesPerSec));
    }

    /**
     * Tempo from the flux envelope. A single autocorrelation peak is fooled by syncopation
     * (the tresillo's 3-3-2 spacing makes "3 eighth notes" the loudest repeat), so each
     * candidate tempo is scored on the autocorrelation at 1, 2 and 4 beats together.
     * A true pulse repeats at all three; a syncopation artifact does not.
     */
    static double estimateBpm(double[] flux, double framesPerSec) {
        int n = flux.length;
        double mean = 0;
        for (double v : flux) mean += v;
        mean /= n;
        double[] c = new double[n];
        for (int i = 0; i < n; i++) c[i] = flux[i] - mean;

        int maxLag = Math.min(n - 2, (int) Math.ceil(4 * framesPerSec * 60 / 80.0) + 2);
        double[] ac = new double[maxLag + 2];
        for (int lag = 1; lag <= maxLag; lag++) {
            double s = 0;
            for (int i = 0; i + lag < n; i++) s += c[i] * c[i + lag];
            ac[lag] = s / (n - lag);
        }

        double bestScore = -Double.MAX_VALUE, bestBpm = 0;
        for (double bpm = 80; bpm <= 160; bpm += 0.25) {
            double lag = framesPerSec * 60 / bpm;
            double score = 0;
            int used = 0;
            for (int mult : new int[] {1, 2, 4}) {
                double l = lag * mult;
                if (l >= maxLag) continue;
                int lo = (int) l;
                double frac = l - lo;
                score += ac[lo] * (1 - frac) + ac[lo + 1] * frac;
                used++;
            }
            if (used < 3) continue;
            if (score > bestScore) { bestScore = score; bestBpm = bpm; }
        }
        return bestBpm;
    }
}
