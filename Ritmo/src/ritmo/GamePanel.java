package ritmo;

import javax.sound.sampled.Clip;
import javax.sound.sampled.AudioSystem;
import javax.swing.JFileChooser;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

/** The whole game: menu, falling steps, judging, and the Mi Pareja dance partner. */
public final class GamePanel extends JPanel {
    private enum Mode { MENU, PLAYING, DONE }

    private static final int LANES = Chart.LANES;
    private static final double SPEED = 430;          // pixels per second
    private static final double PERFECT = 0.05, GOOD = 0.12;
    private static final double LEAD_IN = 2.5;
    private static final String[] ARROWS = {"\u2190", "\u2193", "\u2191", "\u2192"};
    private static final Color[] LANE_COLORS = {
            new Color(0xFF, 0xB7, 0x03),   // marigold
            new Color(0xFB, 0x56, 0x07),   // chile orange
            new Color(0xFF, 0x00, 0x6E),   // hot pink
            new Color(0x3A, 0xD1, 0xC4)    // turquoise
    };
    private static final Path MODEL_FILE = Path.of(System.getProperty("user.home"), ".ritmo", "partner.txt");

    private Mode mode = Mode.MENU;
    private Audio.Pcm pcm;
    private List<Chart.Note> notes = List.of();
    private Clip clip;
    private double bpm;
    private double latency = 0;                       // seconds, tweak with [ and ]
    private long startNanos;
    private String status = "";

    private int score, combo, maxCombo, perfect, good, miss, surprises;
    private String flash = "";
    private Color flashColor = Color.WHITE;
    private long flashUntil;
    private int lastPredicted = -1;
    private int lastMove = -1;

    private final PartnerAI partner = new PartnerAI(LANES);

    public GamePanel() {
        setPreferredSize(new Dimension(720, 800));
        setBackground(new Color(0x14, 0x0B, 0x1E));
        setFocusable(true);
        try { partner.load(MODEL_FILE); } catch (Exception ignored) { }
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) { onKey(e.getKeyCode()); }
        });
        new Timer(8, e -> tick()).start();
    }

    // ---- input ---------------------------------------------------------------------------

    private void onKey(int key) {
        if (mode == Mode.MENU) {
            switch (key) {
                case KeyEvent.VK_1 -> start(WavSynth.render(WavSynth.SALSA));
                case KeyEvent.VK_2 -> start(WavSynth.render(WavSynth.CUMBIA));
                case KeyEvent.VK_3 -> start(WavSynth.render(WavSynth.BEMBE));
                case KeyEvent.VK_O -> openFile();
                case KeyEvent.VK_R -> { partner.resetStats(); status = "Partner stats reset."; }
                default -> { }
            }
            return;
        }
        if (key == KeyEvent.VK_ESCAPE || (mode == Mode.DONE && key == KeyEvent.VK_ENTER)) {
            stopClip();
            saveModel();
            mode = Mode.MENU;
            return;
        }
        if (key == KeyEvent.VK_OPEN_BRACKET) latency -= 0.01;
        if (key == KeyEvent.VK_CLOSE_BRACKET) latency += 0.01;
        if (mode != Mode.PLAYING) return;
        int lane = switch (key) {
            case KeyEvent.VK_LEFT -> 0;
            case KeyEvent.VK_DOWN -> 1;
            case KeyEvent.VK_UP -> 2;
            case KeyEvent.VK_RIGHT -> 3;
            default -> -1;
        };
        if (lane >= 0) press(lane);
    }

    private void openFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Pick a WAV song (salsa, bachata, cumbia...)");
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) { requestFocusInWindow(); return; }
        File f = fc.getSelectedFile();
        requestFocusInWindow();
        try {
            start(Audio.load(f));
        } catch (Exception ex) {
            status = "Could not read that file (WAV/AIFF only): " + ex.getMessage();
        }
    }

    // ---- game flow -------------------------------------------------------------------------

    private void start(Audio.Pcm raw) {
        stopClip();
        pcm = Audio.withLeadIn(raw, LEAD_IN);
        BeatDetector.Analysis a = BeatDetector.analyze(pcm.mono(), pcm.sampleRate());
        notes = Chart.build(a.onsets());
        bpm = a.bpm();
        if (notes.isEmpty()) { status = "No beats found in that audio."; mode = Mode.MENU; return; }
        score = combo = maxCombo = perfect = good = miss = surprises = 0;
        flash = "";
        lastPredicted = lastMove = -1;
        partner.resetContext();
        partner.resetStats();
        try {
            clip = AudioSystem.getClip();
            clip.open(pcm.format(), pcm.bytes(), 0, pcm.bytes().length);
            clip.start();
        } catch (Exception ex) {
            status = "Audio unavailable here (" + ex.getMessage() + "). Charting still works.";
            clip = null;
        }
        startNanos = System.nanoTime();
        lastPredicted = partner.predict();
        mode = Mode.PLAYING;
        status = "";
    }

    private void stopClip() {
        if (clip != null) { clip.stop(); clip.close(); clip = null; }
    }

    private void saveModel() {
        try { partner.save(MODEL_FILE); } catch (Exception ignored) { }
    }

    private double songTime() {
        double wall = (System.nanoTime() - startNanos) / 1e9;
        if (clip != null && clip.isRunning()) return clip.getMicrosecondPosition() / 1e6 - latency;
        return wall - latency;
    }

    private void tick() {
        if (mode == Mode.PLAYING) {
            double t = songTime();
            for (Chart.Note n : notes) {
                if (n.state == 0 && n.time < t - GOOD) {
                    n.state = 2;
                    miss++;
                    combo = 0;
                    say("MISS", new Color(0xAA, 0x55, 0x66));
                }
            }
            if (t > pcm.duration() + 0.8) {
                stopClip();
                saveModel();
                mode = Mode.DONE;
            }
        }
        repaint();
    }

    private void press(int lane) {
        double t = songTime();
        Chart.Note target = null;
        for (Chart.Note n : notes) {
            if (n.state != 0 || n.lane != lane) continue;
            if (n.time > t + GOOD) break;               // notes are time-sorted
            if (Math.abs(n.time - t) <= GOOD) { target = n; break; }
        }
        // The partner learns every deliberate move, and we remember if it saw it coming.
        boolean predicted = partner.observe(lane);
        lastMove = lane;
        lastPredicted = partner.predict();
        if (target == null) return;

        double err = Math.abs(target.time - t);
        target.state = 1;
        combo++;
        maxCombo = Math.max(maxCombo, combo);
        int base;
        if (err <= PERFECT) { perfect++; base = 100; say("PERFECTO", new Color(0xFF, 0xD1, 0x4D)); }
        else { good++; base = 50; say("BIEN", new Color(0x7F, 0xE5, 0xB8)); }
        int mult = 1 + Math.min(combo, 40) / 10;
        score += base * mult;
        if (!predicted && err <= PERFECT && partner.predictions() > 8) {
            surprises++;
            score += 50;
            say("\u00a1SORPRESA!", new Color(0xFF, 0x6B, 0xD6));
        }
    }

    private void say(String s, Color c) {
        flash = s;
        flashColor = c;
        flashUntil = System.currentTimeMillis() + 450;
    }

    // ---- drawing ---------------------------------------------------------------------------

    @Override protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        g.setPaint(new GradientPaint(0, 0, new Color(0x2A, 0x0F, 0x3D), 0, h, new Color(0x0B, 0x05, 0x14)));
        g.fillRect(0, 0, w, h);
        switch (mode) {
            case MENU -> drawMenu(g, w, h);
            case PLAYING -> drawPlay(g, w, h);
            case DONE -> drawDone(g, w, h);
        }
    }

    private void center(Graphics2D g, String s, int y, int size, Color c, int style) {
        g.setFont(new Font(Font.SANS_SERIF, style, size));
        g.setColor(c);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (getWidth() - fm.stringWidth(s)) / 2, y);
    }

    private void drawMenu(Graphics2D g, int w, int h) {
        center(g, "RITMO", 150, 84, new Color(0xFF, 0xB7, 0x03), Font.BOLD);
        center(g, "the dance game that choreographs itself", 190, 20, new Color(0xE8, 0xD5, 0xF5), Font.PLAIN);
        String[] lines = {
                "[1]  " + WavSynth.SALSA.title() + "  -  " + WavSynth.SALSA.blurb(),
                "[2]  " + WavSynth.CUMBIA.title() + "  -  " + WavSynth.CUMBIA.blurb(),
                "[3]  " + WavSynth.BEMBE.title() + "  -  " + WavSynth.BEMBE.blurb(),
                "[O]  Open your own WAV song"
        };
        int y = 290;
        for (String l : lines) { center(g, l, y, 18, Color.WHITE, Font.PLAIN); y += 42; }
        center(g, "Arrow keys to dance.  [ and ] nudge audio latency.  ESC to leave a song.", y + 30, 15,
                new Color(0xB8, 0xA5, 0xC9), Font.PLAIN);
        String m = String.format("Mi Pareja has learned %d of your moves  |  prediction sync %.0f%%  |  [R] reset stats",
                partner.totalMovesLearned(), partner.sync() * 100);
        center(g, m, y + 70, 15, new Color(0xFF, 0x6B, 0xD6), Font.PLAIN);
        if (!status.isEmpty()) center(g, status, h - 40, 15, new Color(0xFF, 0x9A, 0x9A), Font.PLAIN);
    }

    private void drawPlay(Graphics2D g, int w, int h) {
        double t = songTime();
        int laneW = 100;
        int left = (w - laneW * LANES) / 2;
        int hitY = h - 260;

        // beat pulse on the hit line
        double beatPhase = bpm > 0 ? ((t * bpm / 60.0) % 1.0 + 1.0) % 1.0 : 1;
        int pulse = (int) (60 * Math.max(0, 1 - beatPhase * 3));

        for (int i = 0; i < LANES; i++) {
            Color c = LANE_COLORS[i];
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 28));
            g.fillRect(left + i * laneW, 0, laneW, h);
            g.setColor(new Color(255, 255, 255, 40));
            g.drawLine(left + i * laneW, 0, left + i * laneW, h);
        }
        g.drawLine(left + LANES * laneW, 0, left + LANES * laneW, h);

        g.setStroke(new BasicStroke(3));
        g.setColor(new Color(255, 255, 255, 120 + pulse));
        g.drawLine(left, hitY, left + LANES * laneW, hitY);
        for (int i = 0; i < LANES; i++) {
            g.setColor(LANE_COLORS[i]);
            g.drawRoundRect(left + i * laneW + 12, hitY - 28, laneW - 24, 56, 18, 18);
            drawArrow(g, ARROWS[i], left + i * laneW + laneW / 2, hitY, 30);
        }

        for (Chart.Note n : notes) {
            if (n.state == 1) continue;
            double y = hitY - (n.time - t) * SPEED;
            if (y < -40 || y > hitY + 70) continue;     // missed notes fade out past the line
            Color c = n.state == 2 ? new Color(90, 80, 100) : LANE_COLORS[n.lane];
            int x = left + n.lane * laneW + 12;
            g.setColor(c);
            g.fillRoundRect(x, (int) y - 26, laneW - 24, 52, 18, 18);
            g.setColor(n.state == 2 ? new Color(150, 140, 160) : new Color(20, 8, 30));
            drawArrow(g, ARROWS[n.lane], left + n.lane * laneW + laneW / 2, (int) y, 28);
        }

        // HUD
        g.setColor(Color.WHITE);
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
        g.drawString(String.valueOf(score), 24, 44);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.setColor(new Color(0xD8, 0xC7, 0xE8));
        g.drawString(String.format("%s  |  %.0f BPM  |  %d steps", pcm.name(), bpm, notes.size()), 24, 66);
        g.drawString(String.format("latency %+d ms", Math.round(latency * 1000)), 24, 86);
        if (combo >= 2) {
            center(g, combo + " combo", 120, 26, new Color(0xFF, 0xB7, 0x03), Font.BOLD);
        }
        if (System.currentTimeMillis() < flashUntil) center(g, flash, hitY - 90, 34, flashColor, Font.BOLD);
        if (t < 0) center(g, "Get ready...", h / 2 - 80, 36, Color.WHITE, Font.BOLD);

        drawPartner(g, w, h, t);
    }

    private void drawArrow(Graphics2D g, String s, int cx, int cy, int size) {
        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, cx - fm.stringWidth(s) / 2, cy + fm.getAscent() / 2 - 4);
    }

    /** Mi Pareja: a stick-figure partner who sways with the beat and points where it expects you to go next. */
    private void drawPartner(Graphics2D g, int w, int h, double t) {
        int top = h - 205;
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect(0, top, w, h - top);
        int cx = w / 2;
        double sway = Math.sin(t * Math.PI * (bpm / 60.0) / 2) * 14;
        int baseY = top + 130;
        int hx = (int) (cx + sway);

        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Color body = new Color(0xFF, 0x6B, 0xD6);
        g.setColor(body);
        g.drawOval(hx - 14, baseY - 96, 28, 28);                       // head
        g.drawLine(hx, baseY - 68, (int) (cx + sway * 0.4), baseY - 22); // torso
        int hipX = (int) (cx + sway * 0.4);
        g.drawLine(hipX, baseY - 22, hipX - 18 + (int) (sway * 0.5), baseY + 20);
        g.drawLine(hipX, baseY - 22, hipX + 18 + (int) (sway * 0.5), baseY + 20);

        // arms point toward the move the partner expects (left, down, up, right)
        int pred = lastPredicted;
        int shoulderY = baseY - 58;
        int lx, ly, rx, ry;
        switch (pred) {
            case 0 -> { lx = -48; ly = -4; rx = 14; ry = 26; }
            case 1 -> { lx = -20; ly = 38; rx = 20; ry = 38; }
            case 2 -> { lx = -26; ly = -44; rx = 26; ry = -44; }
            case 3 -> { lx = -14; ly = 26; rx = 48; ry = -4; }
            default -> { lx = -30; ly = 18; rx = 30; ry = 18; }
        }
        g.drawLine(hx, shoulderY, hx + lx, shoulderY + ly);
        g.drawLine(hx, shoulderY, hx + rx, shoulderY + ry);

        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 16));
        g.setColor(Color.WHITE);
        g.drawString("MI PAREJA", 24, top + 30);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        g.setColor(new Color(0xD8, 0xC7, 0xE8));
        g.drawString(String.format("sync %.0f%%", partner.sync() * 100), 24, top + 52);
        g.drawString("surprises " + surprises, 24, top + 72);
        g.drawString("learned " + partner.totalMovesLearned() + " moves", 24, top + 92);

        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 14));
        String guess = pred >= 0 ? "expects " + ARROWS[pred] : "watching you...";
        g.setColor(pred >= 0 ? LANE_COLORS[pred] : Color.LIGHT_GRAY);
        FontMetrics fm = g.getFontMetrics();
        g.drawString(guess, w - 24 - fm.stringWidth(guess), top + 30);
    }

    private void drawDone(Graphics2D g, int w, int h) {
        int total = Math.max(1, notes.size());
        center(g, "\u00a1OLE!", 150, 70, new Color(0xFF, 0xB7, 0x03), Font.BOLD);
        center(g, pcm.name(), 195, 20, new Color(0xE8, 0xD5, 0xF5), Font.PLAIN);
        center(g, "Score  " + score, 280, 44, Color.WHITE, Font.BOLD);
        center(g, String.format("Perfecto %d   Bien %d   Miss %d", perfect, good, miss), 335, 20, Color.WHITE, Font.PLAIN);
        center(g, String.format("Accuracy %.0f%%   Max combo %d", 100.0 * (perfect + good) / total, maxCombo), 370, 20,
                Color.WHITE, Font.PLAIN);
        Color pink = new Color(0xFF, 0x6B, 0xD6);
        center(g, String.format("Mi Pareja predicted %.0f%% of your moves  |  you surprised it %d times",
                partner.sync() * 100, surprises), 440, 18, pink, Font.PLAIN);
        center(g, "Play the same song again and watch the sync climb: it is learning you.", 472, 15,
                new Color(0xB8, 0xA5, 0xC9), Font.PLAIN);
        center(g, "Press ENTER for the menu", 540, 18, Color.WHITE, Font.PLAIN);
    }
}
