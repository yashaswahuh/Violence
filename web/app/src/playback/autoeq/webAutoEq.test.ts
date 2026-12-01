import { describe, expect, it } from 'vitest';
import { parseParametricEq } from './webAutoEq';

describe('parseParametricEq', () => {
  it('parses Equalizer APO preamp and active filter bands', () => {
    const txt = `
Preamp: -5.4 dB
Filter 1: ON LSC Fc 105.0 Hz Gain 2.4 dB Q 0.70
Filter 2: OFF PK Fc 500.0 Hz Gain 3.0 dB Q 1.00
Filter 3: ON PK Fc 3200.0 Hz Gain -2.5 dB Q 2.10
Filter 4: ON HSC Fc 10000.0 Hz Gain 1.5 dB Q 0.70
`;
    const parsed = parseParametricEq(txt, 'Demo Cans', 'AutoEQ');
    expect(parsed.model).toBe('Demo Cans');
    expect(parsed.preampDb).toBe(-5.4);
    expect(parsed.bands).toHaveLength(3);
    expect(parsed.bands[0]).toEqual({ type: 'lowshelf', frequencyHz: 105, gainDb: 2.4, q: 0.7 });
    expect(parsed.bands[1]).toEqual({ type: 'peaking', frequencyHz: 3200, gainDb: -2.5, q: 2.1 });
    expect(parsed.bands[2]).toEqual({ type: 'highshelf', frequencyHz: 10000, gainDb: 1.5, q: 0.7 });
  });
});
