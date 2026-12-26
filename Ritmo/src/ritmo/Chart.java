package ritmo;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns detected onsets into dance steps. Lanes are assigned by pitch:
 * the lowest quarter of onsets (kicks, bass) go to lane 0, the highest quarter
 * (claves, guiro, hi-hats) to lane 3. Quartiles are computed per song, so
 * the lanes adapt to whatever music you feed in.
 */
public final class Chart {
    public static final int LANES = 4;

    public static final class Note {
        public final double time;
        public final int lane;
        public int state;            // 0 pending, 1 hit, 2 missed
        public Note(double time, int lane) { this.time = time; this.lane = lane; }
    }

    private Chart() {}

    public static List<Note> build(List<BeatDetector.Onset> onsets) {
        List<Note> notes = new ArrayList<>();
        if (onsets.isEmpty()) return notes;

        double[] cs = onsets.stream().mapToDouble(BeatDetector.Onset::centroid).sorted().toArray();
        double[] cut = new double[LANES - 1];
        for (int i = 0; i < cut.length; i++) {
            cut[i] = cs[Math.min(cs.length - 1, (int) ((i + 1) * cs.length / (double) LANES))];
        }
        for (BeatDetector.Onset o : onsets) {
            int lane = 0;
            while (lane < cut.length && o.centroid() >= cut[lane]) lane++;
            notes.add(new Note(o.time(), lane));
        }
        return notes;
    }

    public static int[] laneCounts(List<Note> notes) {
        int[] c = new int[LANES];
        for (Note n : notes) c[n.lane]++;
        return c;
    }
}
