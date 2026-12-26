# Ritmo 💃🥁

**A Latin dance game that choreographs itself.** Drop in a song and Ritmo listens to it, finds the beats with a Fourier transform written from scratch, turns them into dance steps, and gives you a dance partner (*Mi Pareja*) that learns how you move.

Pure Java. No libraries, no downloads, no audio files needed.

## Run it

Needs JDK 17+ (built and tested on 21).

```bash
./run.sh            # Mac/Linux
run.bat             # Windows
```

Or in VS Code: open this folder, open `src/ritmo/Main.java`, press Run.

Self-tests (headless, no window): `./run.sh test`

## Controls

| Key | Action |
|---|---|
| `1` `2` `3` | Play a built-in track |
| `O` | Open your own `.wav` song |
| Arrow keys | Dance (← ↓ ↑ →) |
| `[` `]` | Nudge audio latency by 10 ms |
| `Esc` | Back to menu |

MP3 isn't supported by Java's built-in audio. Convert to WAV first.

## The math 🧮

### 1. Fourier analysis → beat detection (`Fft.java`, `BeatDetector.java`)
- Iterative radix-2 Cooley-Tukey FFT, verified against a naive DFT (error ≈ 1e-13).
- Slide a 1024-sample Hann window across the audio, FFT each one, and measure **spectral flux**: how much the log-magnitude spectrum *rose* since the last window. A drum hit makes many frequencies jump at once, so flux spikes.
- Peaks above an adaptive local threshold are onsets. The **spectral centroid** at each onset (a low thump vs. a high click) picks the lane.
- **Tempo** comes from autocorrelation of the flux curve. A single peak got fooled: the tresillo's 3-3-2 spacing made "3 eighth notes" the loudest repeat, so a 100 BPM track read as 133. Fix: score each candidate tempo on its autocorrelation at 1, 2 and 4 beats together. A real pulse repeats at all three; a syncopation artifact doesn't. Now accurate to under 1 BPM on all three demo tracks.

### 2. Euclid's algorithm → Latin rhythm (`EuclideanRhythm.java`)
Bjorklund's algorithm spreads *k* hits as evenly as possible over *n* steps, and it's Euclid's GCD algorithm in disguise. Out comes real music:

| Pattern | Output | What it is |
|---|---|---|
| E(3,8) | `x..x..x.` | the **tresillo** |
| E(5,8) | `x.xx.xx.` | the **cinquillo** |
| E(7,12) | `x.xx.x.xx.x.` | the **bembé bell** |

The three built-in tracks are synthesized from these patterns (`WavSynth.java`), so the demo is also a demo of the number theory.

### 3. Markov chain → Mi Pareja (`PartnerAI.java`)
Your moves are a sequence over 4 symbols. The partner keeps order-2 and order-1 transition counts, predicts your next move from your last two, and backs off to order-1, then overall frequency, when it hasn't seen enough. Every press teaches it; the model persists in `~/.ritmo/partner.txt`. Its stick-figure arms point at the move it expects. Hit a *Perfecto* on a move it did **not** predict and you earn a **¡Sorpresa!** bonus.

## Roadmap
- [ ] Freestyle mode: no chart, you lead, the partner follows (the true lead/follow)
- [ ] Higher-order or variable-order Markov model, compare prediction accuracy
- [ ] Hold notes for long tones, detected from sustained spectral energy
- [ ] Plot the learned transition matrix as a heatmap on the results screen
- [ ] Port the idea to Roblox (Luau) as a sequel

## Files
```
src/ritmo/Fft.java             FFT
src/ritmo/BeatDetector.java    onsets + tempo
src/ritmo/EuclideanRhythm.java Bjorklund
src/ritmo/PartnerAI.java       Markov dance partner
src/ritmo/Chart.java           onsets -> lanes
src/ritmo/WavSynth.java        demo tracks built from Euclidean rhythms
src/ritmo/Audio.java           WAV loading / padding
src/ritmo/GamePanel.java       game, rendering, judging
src/ritmo/Main.java            window
src/ritmo/SelfTest.java        math tests
```
