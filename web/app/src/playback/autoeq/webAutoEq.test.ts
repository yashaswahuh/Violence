import { describe, expect, it } from 'vitest';
import { parseParametricEq } from './webAutoEq';
import { rawEntryToProfile, searchAutoEqList } from './webAutoEqDb';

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

  it('converts and searches built-in AutoEQ database entries', () => {
    const entries = [
      rawEntryToProfile({
        m: 'Tangzu Waner SG',
        s: 'crinacle',
        c: 'in-ear',
        p: -3.2,
        f: [{ t: 'PK', f: 120, g: -2.0, q: 1.4 }],
      }),
      rawEntryToProfile({
        m: 'Sony WH-1000XM4',
        s: 'oratory1990',
        c: 'over-ear',
        p: -5.0,
        f: [{ t: 'LSC', f: 105, g: -4.5, q: 0.7 }],
      }),
    ];
    const matches = searchAutoEqList(entries, 'tangzu');
    expect(matches).toHaveLength(1);
    expect(matches[0]?.model).toBe('Tangzu Waner SG');
    expect(matches[0]?.bands[0]?.frequencyHz).toBe(120);
  });
});
