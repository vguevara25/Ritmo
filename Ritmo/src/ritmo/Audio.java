package ritmo;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import javax.sound.sampled.UnsupportedAudioFileException;

/** Loading, converting and padding audio. Everything ends up as 16-bit PCM plus a mono float copy. */
public final class Audio {
    private Audio() {}

    /** bytes + format are for playback, mono is for analysis. */
    public record Pcm(String name, float[] mono, byte[] bytes, AudioFormat format) {
        public int sampleRate() { return (int) format.getSampleRate(); }
        public double duration() { return mono.length / (double) sampleRate(); }
    }

    /** Build a Pcm from mono float samples in [-1, 1]. */
    public static Pcm fromMono(String name, float[] mono, int sampleRate) {
        byte[] b = new byte[mono.length * 2];
        for (int i = 0; i < mono.length; i++) {
            int v = Math.round(Math.max(-1f, Math.min(1f, mono[i])) * 32767);
            b[2 * i] = (byte) (v & 0xff);
            b[2 * i + 1] = (byte) ((v >> 8) & 0xff);
        }
        AudioFormat fmt = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, sampleRate, 16, 1, 2, sampleRate, false);
        return new Pcm(name, mono, b, fmt);
    }

    /** Prepend silence so the first notes do not arrive the instant you press start. */
    public static Pcm withLeadIn(Pcm p, double seconds) {
        int pad = (int) Math.round(seconds * p.sampleRate());
        float[] mono = new float[pad + p.mono().length];
        System.arraycopy(p.mono(), 0, mono, pad, p.mono().length);
        int frameSize = p.format().getFrameSize();
        byte[] bytes = new byte[pad * frameSize + p.bytes().length];
        System.arraycopy(p.bytes(), 0, bytes, pad * frameSize, p.bytes().length);
        return new Pcm(p.name(), mono, bytes, p.format());
    }

    /** Load any WAV/AIFF/AU that javax.sound can read. (MP3 is not supported out of the box.) */
    public static Pcm load(File file) throws IOException, UnsupportedAudioFileException {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(file)) {
            AudioFormat src = raw.getFormat();
            int ch = Math.max(1, src.getChannels());
            AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    src.getSampleRate(), 16, ch, ch * 2, src.getSampleRate(), false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(target, raw)) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[1 << 16];
                int r;
                while ((r = pcm.read(buf)) > 0) out.write(buf, 0, r);
                byte[] bytes = out.toByteArray();
                int frames = bytes.length / (ch * 2);
                float[] mono = new float[frames];
                for (int i = 0; i < frames; i++) {
                    double s = 0;
                    for (int c = 0; c < ch; c++) {
                        int idx = (i * ch + c) * 2;
                        s += (short) ((bytes[idx] & 0xff) | (bytes[idx + 1] << 8)) / 32768.0;
                    }
                    mono[i] = (float) (s / ch);
                }
                String name = file.getName().replaceFirst("\\.[^.]+$", "");
                return new Pcm(name, mono, bytes, target);
            }
        }
    }
}
