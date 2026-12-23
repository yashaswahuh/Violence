import { create } from 'zustand';

export const DEFAULT_VOCAL_LEVEL = 0.25;

interface SingModeStore {
  /** Strictly opt-in: always starts false on load and never auto-enables when opening lyrics. */
  enabled: boolean;
  /** 0 = max vocal attenuation, 1 = full vocals. */
  vocalLevel: number;
  toggle: () => void;
  setEnabled: (on: boolean) => void;
  setVocalLevel: (level: number) => void;
}

export const useSingMode = create<SingModeStore>()((set) => ({
  enabled: false,
  vocalLevel: DEFAULT_VOCAL_LEVEL,
  toggle: () => set((s) => ({ enabled: !s.enabled })),
  setEnabled: (enabled) => set({ enabled }),
  setVocalLevel: (level) => set({ vocalLevel: Math.min(1, Math.max(0, level)) }),
}));

/**
 * Web Audio Mid/Side vocal-band attenuator for opt-in Sing Mode.
 *
 * Splits stereo into Mid = 0.5*(L+R) and Side = 0.5*(L-R), ducks center-panned vocal
 * frequencies (> 220 Hz) via a high-shelf filter on Mid while keeping sub-bass kick/bass
 * and stereo accompaniment intact, then recombines L = Mid + Side, R = Mid - Side.
 * True-bypassed when disabled.
 */
export class WebVocalDuckChain {
  private readonly ctx: AudioContext;
  readonly input: GainNode;
  readonly output: GainNode;

  private readonly bypassGain: GainNode;
  private readonly wetGain: GainNode;
  private readonly midFilter: BiquadFilterNode;
  private readonly sideLeftOut: GainNode;
  private readonly sideRightOut: GainNode;

  constructor(ctx: AudioContext) {
    this.ctx = ctx;
    this.input = new GainNode(ctx, { gain: 1 });
    this.output = new GainNode(ctx, { gain: 1 });

    // Dry bypass path (active when Sing Mode is off)
    this.bypassGain = new GainNode(ctx, { gain: 1 });
    this.input.connect(this.bypassGain).connect(this.output);

    // Wet Mid/Side path
    this.wetGain = new GainNode(ctx, { gain: 0 });
    const splitter = new ChannelSplitterNode(ctx, { numberOfOutputs: 2 });
    const merger = new ChannelMergerNode(ctx, { numberOfInputs: 2 });

    const midL = new GainNode(ctx, { gain: 0.5 });
    const midR = new GainNode(ctx, { gain: 0.5 });
    const midBus = new GainNode(ctx, { gain: 1 });
    this.midFilter = new BiquadFilterNode(ctx, {
      type: 'highshelf',
      frequency: 220,
      gain: 0,
    });

    const sideL = new GainNode(ctx, { gain: 0.5 });
    const sideR = new GainNode(ctx, { gain: -0.5 });
    const sideBus = new GainNode(ctx, { gain: 1 });
    this.sideLeftOut = new GainNode(ctx, { gain: 1 });
    this.sideRightOut = new GainNode(ctx, { gain: -1 });

    this.input.connect(splitter);
    splitter.connect(midL, 0);
    splitter.connect(midR, 1);
    midL.connect(midBus);
    midR.connect(midBus);
    midBus.connect(this.midFilter);
    this.midFilter.connect(merger, 0, 0);
    this.midFilter.connect(merger, 0, 1);

    splitter.connect(sideL, 0);
    splitter.connect(sideR, 1);
    sideL.connect(sideBus);
    sideR.connect(sideBus);
    sideBus.connect(this.sideLeftOut);
    sideBus.connect(this.sideRightOut);
    this.sideLeftOut.connect(merger, 0, 0);
    this.sideRightOut.connect(merger, 0, 1);

    merger.connect(this.wetGain).connect(this.output);
  }

  apply(enabled: boolean, vocalLevel: number): void {
    const now = this.ctx.currentTime;
    const clamped = Math.min(1, Math.max(0, vocalLevel));
    if (!enabled) {
      this.bypassGain.gain.setTargetAtTime(1, now, 0.02);
      this.wetGain.gain.setTargetAtTime(0, now, 0.02);
      this.midFilter.gain.setTargetAtTime(0, now, 0.02);
      this.sideLeftOut.gain.setTargetAtTime(1, now, 0.02);
      this.sideRightOut.gain.setTargetAtTime(-1, now, 0.02);
      return;
    }

    // Quadratic taper makes the slider feel linear in perceived vocal loudness.
    const duckAmount = 1 - clamped * clamped;
    const duckDb = -28 * duckAmount;
    const sideBoost = 1 + (1 - clamped) * 0.28;

    this.bypassGain.gain.setTargetAtTime(0, now, 0.02);
    this.wetGain.gain.setTargetAtTime(1, now, 0.02);
    this.midFilter.gain.setTargetAtTime(duckDb, now, 0.02);
    this.sideLeftOut.gain.setTargetAtTime(sideBoost, now, 0.02);
    this.sideRightOut.gain.setTargetAtTime(-sideBoost, now, 0.02);
  }
}
