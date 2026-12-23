export interface AudioPulseSample {
  energy: number;
  beat: number;
}

const FADE_START_MS = 120;
const STALE_TIMEOUT_MS = 450;
const ZERO: AudioPulseSample = { energy: 0, beat: 0 };

/**
 * Live audio RMS energy & beat onset detector fed by a Web Audio AnalyserNode
 * and sampled inside Pixelfall's animation loop without per-frame allocations.
 */
class AudioPulseTracker {
  private analyser: AnalyserNode | null = null;
  private buffer: Float32Array<ArrayBuffer> | null = null;
  private energy = 0;
  private beat = 0;
  private avgEnergy = 0;
  private lastSampleMs = 0;
  private lastSignalMs = 0;

  attachAnalyser(analyser: AnalyserNode | null): void {
    this.analyser = analyser;
    this.buffer = analyser ? new Float32Array(analyser.fftSize) : null;
  }

  sample(playing: boolean, nowMs: number = performance.now()): AudioPulseSample {
    if (!playing) {
      this.energy *= 0.85;
      this.beat *= 0.78;
      if (this.energy < 0.002 && this.beat < 0.002) {
        this.energy = 0;
        this.beat = 0;
        return ZERO;
      }
      return { energy: this.energy, beat: this.beat };
    }

    const analyser = this.analyser;
    const buf = this.buffer;
    if (analyser && buf) {
      analyser.getFloatTimeDomainData(buf);
      const len = buf.length;
      const stride = Math.max(1, Math.floor(len / 64));
      let sumSq = 0;
      let count = 0;
      for (let i = 0; i < len; i += stride) {
        const s = buf[i]!;
        sumSq += s * s;
        count++;
      }

      if (count > 0) {
        const rms = Math.sqrt(sumSq / count);
        const inst = Math.min(1, Math.max(0, rms * 3.2));
        const dtSec = this.lastSampleMs > 0 ? Math.min(0.2, Math.max(0.002, (nowMs - this.lastSampleMs) / 1000)) : 0.033;
        this.lastSampleMs = nowMs;

        const nextAvg = this.avgEnergy * 0.94 + inst * 0.06;
        this.avgEnergy = nextAvg;
        this.energy = this.energy * 0.72 + inst * 0.28;

        const decayedBeat = this.beat * Math.exp(-dtSec / 0.18);
        if (inst > nextAvg * 1.24 && inst > 0.12) {
          this.beat = Math.max(decayedBeat, Math.min(1, (inst - nextAvg) * 2.6));
        } else {
          this.beat = decayedBeat;
        }
        if (rms > 1e-4) {
          this.lastSignalMs = nowMs;
        }
      }
    }

    if (this.lastSignalMs === 0) return ZERO;
    const age = nowMs - this.lastSignalMs;
    if (age > STALE_TIMEOUT_MS) return ZERO;
    const fade = age <= FADE_START_MS ? 1 : 1 - (age - FADE_START_MS) / (STALE_TIMEOUT_MS - FADE_START_MS);
    return {
      energy: Math.min(1, Math.max(0, this.energy * fade)),
      beat: Math.min(1, Math.max(0, this.beat * fade)),
    };
  }

  reset(): void {
    this.energy = 0;
    this.beat = 0;
    this.avgEnergy = 0;
    this.lastSampleMs = 0;
    this.lastSignalMs = 0;
  }
}

export const audioPulse = new AudioPulseTracker();
