package ritmo;

/**
 * Iterative radix-2 Cooley-Tukey FFT, written from scratch.
 * The whole beat detector sits on top of this.
 */
public final class Fft {
    private Fft() {}

    /** In-place FFT. Length must be a power of two. */
    public static void transform(double[] re, double[] im) {
        int n = re.length;
        if (n != im.length || Integer.bitCount(n) != 1) {
            throw new IllegalArgumentException("length must be a power of two");
        }
        // bit-reversal permutation
        for (int i = 1, j = 0; i < n; i++) {
            int bit = n >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) {
                double t = re[i]; re[i] = re[j]; re[j] = t;
                t = im[i]; im[i] = im[j]; im[j] = t;
            }
        }
        // butterflies
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2 * Math.PI / len;
            double wr = Math.cos(ang), wi = Math.sin(ang);
            int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                double cr = 1, ci = 0;
                for (int k = 0; k < half; k++) {
                    int a = i + k, b = a + half;
                    double tr = re[b] * cr - im[b] * ci;
                    double ti = re[b] * ci + im[b] * cr;
                    re[b] = re[a] - tr;
                    im[b] = im[a] - ti;
                    re[a] += tr;
                    im[a] += ti;
                    double ncr = cr * wr - ci * wi;
                    ci = cr * wi + ci * wr;
                    cr = ncr;
                }
            }
        }
    }

    /** Hann-windows the frame, runs the FFT, returns n/2 magnitudes. */
    public static double[] magnitudes(double[] frame) {
        int n = frame.length;
        double[] re = new double[n];
        double[] im = new double[n];
        for (int i = 0; i < n; i++) {
            double w = 0.5 * (1 - Math.cos(2 * Math.PI * i / (n - 1)));
            re[i] = frame[i] * w;
        }
        transform(re, im);
        double[] mag = new double[n / 2];
        for (int k = 0; k < mag.length; k++) mag[k] = Math.hypot(re[k], im[k]);
        return mag;
    }
}
