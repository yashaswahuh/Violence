import { create } from 'zustand';

export interface AutoEqBand {
  type: BiquadFilterType;
  frequencyHz: number;
  gainDb: number;
  q: number;
}

export interface AutoEqProfile {
  model: string;
  source: string;
  preampDb: number;
  bands: AutoEqBand[];
  rawText: string;
}

const STORAGE_KEY = 'violence:autoeq';

function mapFilterType(raw: string): BiquadFilterType {
  switch (raw.toUpperCase()) {
    case 'LSC':
    case 'LS':
      return 'lowshelf';
    case 'HSC':
    case 'HS':
      return 'highshelf';
    default:
      return 'peaking';
  }
}

export function parseParametricEq(rawText: string, model = 'Custom Profile', source = 'User Import'): AutoEqProfile {
  const preampMatch = rawText.match(/Preamp:\s*([-\d.]+)\s*dB/i);
  const preampDb = preampMatch ? Math.max(-30, Math.min(12, Number(preampMatch[1]) || 0)) : 0;
  const regex = /Filter\s+\d+:\s+(ON|OFF)\s+([A-Za-z]+)\s+Fc\s+([\d.]+)\s*Hz\s+Gain\s+([-\d.]+)\s*dB\s+Q\s+([\d.]+)/gi;
  const bands: AutoEqBand[] = [];
  for (const m of rawText.matchAll(regex)) {
    if (m[1]?.toUpperCase() !== 'ON') continue;
    const fc = Number(m[3]);
    const gain = Number(m[4]);
    const q = Number(m[5]) || 0.707;
    if (!Number.isFinite(fc) || !Number.isFinite(gain)) continue;
    bands.push({
      type: mapFilterType(m[2] ?? 'PK'),
      frequencyHz: Math.max(10, Math.min(22_000, fc)),
      gainDb: Math.max(-24, Math.min(24, gain)),
      q: Math.max(0.1, Math.min(15, q)),
    });
  }
  return { model, source, preampDb, bands, rawText };
}

interface StoredAutoEq {
  enabled: boolean;
  profile: AutoEqProfile | null;
}

function loadStored(): StoredAutoEq {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return { enabled: false, profile: null };
    const parsed = JSON.parse(raw) as Partial<StoredAutoEq>;
    return { enabled: Boolean(parsed.enabled), profile: parsed.profile ?? null };
  } catch {
    return { enabled: false, profile: null };
  }
}

function persist(state: StoredAutoEq): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // ignore
  }
}

interface WebAutoEqState extends StoredAutoEq {
  setProfile: (profile: AutoEqProfile | null, enabled?: boolean) => void;
  setEnabled: (enabled: boolean) => void;
}

export const useWebAutoEq = create<WebAutoEqState>((set, get) => ({
  ...loadStored(),
  setProfile(profile, enabled = Boolean(profile)) {
    const next = { profile, enabled };
    persist(next);
    set(next);
  },
  setEnabled(enabled) {
    const next = { profile: get().profile, enabled };
    persist(next);
    set(next);
  },
}));

/**
 * Applies active AutoEQ ParametricEQ filters into a Web Audio chain.
 */
export class WebAutoEqChain {
  private readonly ctx: AudioContext;
  readonly input: GainNode;
  readonly output: GainNode;
  private nodes: AudioNode[] = [];

  constructor(ctx: AudioContext) {
    this.ctx = ctx;
    this.input = new GainNode(ctx, { gain: 1 });
    this.output = new GainNode(ctx, { gain: 1 });
    this.input.connect(this.output);
  }

  apply(enabled: boolean, profile: AutoEqProfile | null): void {
    this.input.disconnect();
    this.nodes.forEach((n) => n.disconnect());
    this.nodes = [];

    if (!enabled || !profile || !profile.bands.length) {
      this.input.gain.setValueAtTime(1, this.ctx.currentTime);
      this.input.connect(this.output);
      return;
    }

    const preampLinear = Math.pow(10, profile.preampDb / 20);
    this.input.gain.setValueAtTime(preampLinear, this.ctx.currentTime);
    let head: AudioNode = this.input;
    for (const b of profile.bands) {
      const filter = new BiquadFilterNode(this.ctx, {
        type: b.type,
        frequency: b.frequencyHz,
        gain: b.gainDb,
        Q: b.q,
      });
      head.connect(filter);
      this.nodes.push(filter);
      head = filter;
    }
    head.connect(this.output);
  }
}
