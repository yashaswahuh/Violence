//! Real-time audio DSP kernels for Violence's `DspChain`:
//! - `EqualizerState`: 10-band trapezoidal SVF parametric EQ + balance + peak limiter
//! - `AutoEqState`: up to 16-band Cytomic trapezoidal SVF headphone calibration EQ
//! - `CrossfeedState`: Bauer bs2b bilinear pre-warped IIR + fractional delay crossfeed
//! - `SpatialState`: mid/side width + 15 ms delayed low-pass crossfeed
//! - `TransitionFilterState`: 24 dB/oct Butterworth LP/HP SVF + tape echo feedback delay
//! - `LoudnessState`: per-frame glided normalization + blend trim + peak limiter

use std::f64::consts::PI;

use crate::pcm::clamp16_from_float;

// ---------------------------------------------------------------------------
// PeakLimiter (used by Equalizer 16-bit path)
// ---------------------------------------------------------------------------

struct PeakLimiter {
    release_coef: f32,
    reduction: f32,
}

impl PeakLimiter {
    const CEILING: f32 = 0.985;
    const RELEASE_SECONDS: f64 = 0.1;

    fn new() -> Self {
        Self {
            release_coef: 1.0,
            reduction: 1.0,
        }
    }

    fn configure(&mut self, sample_rate: i32) {
        self.release_coef = if sample_rate <= 0 {
            1.0
        } else {
            (1.0 - (-1.0 / (Self::RELEASE_SECONDS * sample_rate as f64)).exp()) as f32
        };
        self.reduction = 1.0;
    }

    fn reset(&mut self) {
        self.reduction = 1.0;
    }

    #[inline(always)]
    fn gain_for(&mut self, peak: f32) -> f32 {
        let wanted = if peak > Self::CEILING {
            Self::CEILING / peak
        } else {
            1.0
        };
        self.reduction = if wanted < self.reduction {
            wanted
        } else {
            self.reduction + (wanted - self.reduction) * self.release_coef
        };
        self.reduction
    }
}

// ---------------------------------------------------------------------------
// EqualizerState (10-slot SVF)
// ---------------------------------------------------------------------------

pub const EQ_SLOTS: usize = 10;

// 0 = BELL, 1 = LOW_SHELF, 2 = HIGH_SHELF — mirrors EqLayout.slots
const EQ_SLOT_KINDS: [u8; EQ_SLOTS] = [1, 0, 0, 0, 0, 0, 2, 1, 0, 2];
const EQ_SLOT_FREQS: [f32; EQ_SLOTS] = [
    60.0, 150.0, 400.0, 1_000.0, 2_500.0, 6_000.0, 14_000.0, 250.0, 1_000.0, 4_000.0,
];

pub struct EqualizerState {
    channel_count: usize,
    sample_rate: i32,
    target_gain_db: [f32; EQ_SLOTS],
    target_q: [f32; EQ_SLOTS],
    target_preamp_db: f32,
    target_balance: f32,

    current_gain_db: [f32; EQ_SLOTS],
    current_q: [f32; EQ_SLOTS],
    current_preamp_db: f32,
    current_balance: f32,

    coeff_a1: [f32; EQ_SLOTS],
    coeff_a2: [f32; EQ_SLOTS],
    coeff_a3: [f32; EQ_SLOTS],
    mix_input: [f32; EQ_SLOTS],
    mix_band: [f32; EQ_SLOTS],
    mix_low: [f32; EQ_SLOTS],

    active_slots: [usize; EQ_SLOTS],
    running: [bool; EQ_SLOTS],
    state: Vec<f32>,
    channel_gain: Vec<f32>,
    frame: Vec<f32>,
    limiter: PeakLimiter,
}

impl EqualizerState {
    const GLIDE_FRAMES: usize = 64;
    const GLIDE_RATE: f32 = 0.08;
    const SETTLED_DB: f32 = 0.01;
    const SETTLED_BALANCE: f32 = 0.0005;
    const MIN_Q: f32 = 0.05;
    const MIN_HZ: f32 = 10.0;
    const MAX_FREQUENCY_FRACTION: f32 = 0.45;
    const DENORMAL_FLOOR: f32 = 1e-12;

    pub fn new() -> Self {
        Self {
            channel_count: 0,
            sample_rate: 0,
            target_gain_db: [0.0; EQ_SLOTS],
            target_q: [0.707; EQ_SLOTS],
            target_preamp_db: 0.0,
            target_balance: 0.0,
            current_gain_db: [0.0; EQ_SLOTS],
            current_q: [0.707; EQ_SLOTS],
            current_preamp_db: 0.0,
            current_balance: 0.0,
            coeff_a1: [0.0; EQ_SLOTS],
            coeff_a2: [0.0; EQ_SLOTS],
            coeff_a3: [0.0; EQ_SLOTS],
            mix_input: [0.0; EQ_SLOTS],
            mix_band: [0.0; EQ_SLOTS],
            mix_low: [0.0; EQ_SLOTS],
            active_slots: [0; EQ_SLOTS],
            running: [false; EQ_SLOTS],
            state: Vec::new(),
            channel_gain: Vec::new(),
            frame: Vec::new(),
            limiter: PeakLimiter::new(),
        }
    }

    pub fn set_target(&mut self, gains: &[f32; EQ_SLOTS], qs: &[f32; EQ_SLOTS], preamp_db: f32, balance: f32) {
        self.target_gain_db = *gains;
        self.target_q = *qs;
        self.target_preamp_db = preamp_db;
        self.target_balance = balance.clamp(-1.0, 1.0);
    }

    pub fn configure(&mut self, sample_rate: i32, channel_count: usize) {
        self.sample_rate = sample_rate;
        self.channel_count = channel_count;
        let req = channel_count * EQ_SLOTS * 2;
        if self.state.len() != req {
            self.state = vec![0.0; req];
        }
        if self.channel_gain.len() != channel_count {
            self.channel_gain = vec![1.0; channel_count];
        }
        if self.frame.len() != channel_count {
            self.frame = vec![0.0; channel_count];
        }
        self.running = [false; EQ_SLOTS];
        self.limiter.configure(sample_rate);
        self.snap_to_target();
    }

    pub fn flush(&mut self) {
        self.state.fill(0.0);
        self.running = [false; EQ_SLOTS];
        self.limiter.reset();
        self.snap_to_target();
    }

    pub fn reset(&mut self) {
        self.state.clear();
        self.channel_gain.clear();
        self.frame.clear();
        self.running = [false; EQ_SLOTS];
        self.limiter.reset();
        self.channel_count = 0;
        self.sample_rate = 0;
    }

    fn snap_to_target(&mut self) {
        self.current_gain_db = self.target_gain_db;
        self.current_q = self.target_q;
        self.current_preamp_db = self.target_preamp_db;
        self.current_balance = self.target_balance;
    }

    #[inline]
    fn is_flat(&self) -> bool {
        if self.target_balance.abs() >= Self::SETTLED_BALANCE
            || self.target_preamp_db.abs() >= Self::SETTLED_DB
        {
            return false;
        }
        for &g in &self.target_gain_db {
            if g.abs() >= Self::SETTLED_DB {
                return false;
            }
        }
        true
    }

    #[inline]
    fn is_settled(&self) -> bool {
        if (self.current_balance - self.target_balance).abs() >= Self::SETTLED_BALANCE {
            return false;
        }
        if (self.current_preamp_db - self.target_preamp_db).abs() >= Self::SETTLED_DB {
            return false;
        }
        for i in 0..EQ_SLOTS {
            if (self.current_gain_db[i] - self.target_gain_db[i]).abs() >= Self::SETTLED_DB {
                return false;
            }
        }
        true
    }

    fn glide_towards(&mut self) {
        for i in 0..EQ_SLOTS {
            self.current_gain_db[i] +=
                (self.target_gain_db[i] - self.current_gain_db[i]) * Self::GLIDE_RATE;
            let from = self.current_q[i].max(Self::MIN_Q).ln();
            let to = self.target_q[i].max(Self::MIN_Q).ln();
            self.current_q[i] = (from + (to - from) * Self::GLIDE_RATE).exp();
        }
        self.current_preamp_db += (self.target_preamp_db - self.current_preamp_db) * Self::GLIDE_RATE;
        self.current_balance += (self.target_balance - self.current_balance) * Self::GLIDE_RATE;
    }

    fn prepare_sections(&mut self) -> usize {
        let mut active = 0usize;
        for slot in 0..EQ_SLOTS {
            if self.current_gain_db[slot].abs() >= Self::SETTLED_DB {
                self.update_coefficients(slot);
                self.active_slots[active] = slot;
                active += 1;
                self.running[slot] = true;
            } else if self.running[slot] {
                self.clear_state(slot);
                self.running[slot] = false;
            }
        }
        active
    }

    fn update_coefficients(&mut self, slot: usize) {
        if self.sample_rate <= 0 {
            return;
        }
        let a = 10.0f32.powf(self.current_gain_db[slot] / 40.0);
        let q = self.current_q[slot].max(Self::MIN_Q);
        let sr = self.sample_rate as f32;
        let hz = EQ_SLOT_FREQS[slot].clamp(Self::MIN_HZ, sr * Self::MAX_FREQUENCY_FRACTION);
        let base = (PI * hz as f64 / sr as f64).tan() as f32;
        let (g, k) = match EQ_SLOT_KINDS[slot] {
            0 => {
                // BELL
                let k = 1.0 / (q * a);
                self.mix_input[slot] = 1.0;
                self.mix_band[slot] = k * (a * a - 1.0);
                self.mix_low[slot] = 0.0;
                (base, k)
            }
            1 => {
                // LOW_SHELF
                let k = 1.0 / q;
                self.mix_input[slot] = 1.0;
                self.mix_band[slot] = k * (a - 1.0);
                self.mix_low[slot] = a * a - 1.0;
                (base / a.sqrt(), k)
            }
            _ => {
                // HIGH_SHELF
                let k = 1.0 / q;
                self.mix_input[slot] = a * a;
                self.mix_band[slot] = k * (1.0 - a) * a;
                self.mix_low[slot] = 1.0 - a * a;
                (base * a.sqrt(), k)
            }
        };
        let d = 1.0 / (1.0 + g * (g + k));
        self.coeff_a1[slot] = d;
        self.coeff_a2[slot] = g * d;
        self.coeff_a3[slot] = g * (g * d);
    }

    fn prepare_channel_gains(&mut self) {
        let preamp = 10.0f32.powf(self.current_preamp_db / 20.0);
        if self.channel_count == 2 {
            self.channel_gain[0] = preamp * (1.0 - self.current_balance).min(1.0);
            self.channel_gain[1] = preamp * (1.0 + self.current_balance).min(1.0);
        } else {
            self.channel_gain.fill(preamp);
        }
    }

    #[inline(always)]
    fn section(&mut self, slot: usize, channel: usize, input: f32) -> f32 {
        let i = (channel * EQ_SLOTS + slot) * 2;
        let ic1 = self.state[i];
        let ic2 = self.state[i + 1];
        let v3 = input - ic2;
        let a1 = self.coeff_a1[slot];
        let a2 = self.coeff_a2[slot];
        let a3 = self.coeff_a3[slot];
        let v1 = a1 * ic1 + a2 * v3;
        let v2 = ic2 + a2 * ic1 + a3 * v3;
        self.state[i] = 2.0 * v1 - ic1;
        self.state[i + 1] = 2.0 * v2 - ic2;
        self.mix_input[slot] * input + self.mix_band[slot] * v1 + self.mix_low[slot] * v2
    }

    fn clear_state(&mut self, slot: usize) {
        for ch in 0..self.channel_count {
            let i = (ch * EQ_SLOTS + slot) * 2;
            self.state[i] = 0.0;
            self.state[i + 1] = 0.0;
        }
    }

    fn flush_denormals(&mut self, active: usize) {
        for idx in 0..active {
            let slot = self.active_slots[idx];
            for ch in 0..self.channel_count {
                let i = (ch * EQ_SLOTS + slot) * 2;
                if self.state[i].abs() < Self::DENORMAL_FLOOR {
                    self.state[i] = 0.0;
                }
                if self.state[i + 1].abs() < Self::DENORMAL_FLOOR {
                    self.state[i + 1] = 0.0;
                }
            }
        }
    }

    /// Processes interleaved Float32 samples in place. Returns `is_shaping`.
    pub fn process_f32(&mut self, samples: &mut [f32], frame_count: usize) -> bool {
        self.process_f32_inner(samples, frame_count, false)
    }

    /// Processes interleaved Float32 samples in place with the per-frame peak limiter
    /// engaged (used by DesktopEqualizer, which has no downstream LoudnessProcessor).
    pub fn process_f32_limited(&mut self, samples: &mut [f32], frame_count: usize) -> bool {
        self.process_f32_inner(samples, frame_count, true)
    }

    fn process_f32_inner(&mut self, samples: &mut [f32], frame_count: usize, limit: bool) -> bool {
        let ch = self.channel_count;
        if frame_count == 0 || ch == 0 || self.sample_rate <= 0 {
            return false;
        }
        if self.is_flat() && self.is_settled() {
            if limit {
                self.limiter.reset();
            }
            return false;
        }
        let max_frames = frame_count.min(samples.len() / ch);
        let mut remaining = max_frames;
        let mut frame_offset = 0usize;
        while remaining > 0 {
            let sub_block = remaining.min(Self::GLIDE_FRAMES);
            self.glide_towards();
            let active = self.prepare_sections();
            self.prepare_channel_gains();

            for f in 0..sub_block {
                let base_idx = (frame_offset + f) * ch;
                let mut peak = 0.0f32;
                for c in 0..ch {
                    let mut sample = samples[base_idx + c];
                    for a_idx in 0..active {
                        let slot = self.active_slots[a_idx];
                        sample = self.section(slot, c, sample);
                    }
                    sample *= self.channel_gain[c];
                    samples[base_idx + c] = sample;
                    if limit {
                        let mag = sample.abs();
                        if mag > peak {
                            peak = mag;
                        }
                    }
                }
                if limit {
                    let gain = self.limiter.gain_for(peak);
                    if gain < 1.0 {
                        for c in 0..ch {
                            samples[base_idx + c] *= gain;
                        }
                    }
                }
            }
            self.flush_denormals(active);
            frame_offset += sub_block;
            remaining -= sub_block;
        }
        true
    }

    /// Processes 16-bit LE PCM from `src` to `dst`. Copies verbatim if flat+settled.
    pub fn process_i16(&mut self, src: &[u8], dst: &mut [u8], frame_count: usize) {
        let ch = self.channel_count;
        let bpf = 2 * ch;
        if frame_count == 0 || bpf == 0 || self.sample_rate <= 0 {
            return;
        }
        let frames = frame_count.min(src.len() / bpf).min(dst.len() / bpf);
        let total_bytes = frames * bpf;
        if self.is_flat() && self.is_settled() {
            self.limiter.reset();
            dst[..total_bytes].copy_from_slice(&src[..total_bytes]);
            return;
        }

        const INV_SCALE: f32 = 1.0 / 32768.0;
        let mut remaining = frames;
        let mut byte_off = 0usize;
        while remaining > 0 {
            let sub_block = remaining.min(Self::GLIDE_FRAMES);
            self.glide_towards();
            let active = self.prepare_sections();
            self.prepare_channel_gains();

            for _ in 0..sub_block {
                let mut peak = 0.0f32;
                for c in 0..ch {
                    let s_off = byte_off + c * 2;
                    let raw = i16::from_le_bytes([src[s_off], src[s_off + 1]]);
                    let mut sample = (raw as f32) * INV_SCALE;
                    for a_idx in 0..active {
                        let slot = self.active_slots[a_idx];
                        sample = self.section(slot, c, sample);
                    }
                    sample *= self.channel_gain[c];
                    self.frame[c] = sample;
                    let mag = sample.abs();
                    if mag > peak {
                        peak = mag;
                    }
                }
                let gain = self.limiter.gain_for(peak);
                for c in 0..ch {
                    let s_off = byte_off + c * 2;
                    let out_bytes = clamp16_from_float(self.frame[c] * gain).to_le_bytes();
                    dst[s_off] = out_bytes[0];
                    dst[s_off + 1] = out_bytes[1];
                }
                byte_off += bpf;
            }
            self.flush_denormals(active);
            remaining -= sub_block;
        }
    }
}

// ---------------------------------------------------------------------------
// AutoEqState (up to 16-slot Cytomic SVF)
// ---------------------------------------------------------------------------

pub const AUTOEQ_MAX_FILTERS: usize = 16;

pub struct AutoEqState {
    channels: usize,
    sample_rate: i32,
    enabled: bool,
    target_count: usize,
    target_kinds: [i32; AUTOEQ_MAX_FILTERS],
    target_freqs: [f32; AUTOEQ_MAX_FILTERS],
    target_gains: [f32; AUTOEQ_MAX_FILTERS],
    target_qs: [f32; AUTOEQ_MAX_FILTERS],
    target_preamp: f32,

    current_count: usize,
    current_kinds: [i32; AUTOEQ_MAX_FILTERS],
    current_freqs: [f32; AUTOEQ_MAX_FILTERS],
    current_gains: [f32; AUTOEQ_MAX_FILTERS],
    current_qs: [f32; AUTOEQ_MAX_FILTERS],
    current_preamp: f32,

    coeff_a1: [f32; AUTOEQ_MAX_FILTERS],
    coeff_a2: [f32; AUTOEQ_MAX_FILTERS],
    coeff_a3: [f32; AUTOEQ_MAX_FILTERS],
    mix_input: [f32; AUTOEQ_MAX_FILTERS],
    mix_band: [f32; AUTOEQ_MAX_FILTERS],
    mix_low: [f32; AUTOEQ_MAX_FILTERS],

    active_slots: [usize; AUTOEQ_MAX_FILTERS],
    running: [bool; AUTOEQ_MAX_FILTERS],
    state: Vec<f32>,
}

impl AutoEqState {
    const MIN_HZ: f32 = 10.0;
    const MIN_Q: f32 = 0.1;
    const MAX_FREQUENCY_FRACTION: f32 = 0.45;
    const GLIDE_FRAMES: usize = 64;
    const GLIDE_RATE: f32 = 0.08;
    const SETTLED_DB: f32 = 0.01;
    const DENORMAL_FLOOR: f32 = 1e-15;

    pub fn new() -> Self {
        Self {
            channels: 0,
            sample_rate: 0,
            enabled: false,
            target_count: 0,
            target_kinds: [0; AUTOEQ_MAX_FILTERS],
            target_freqs: [1000.0; AUTOEQ_MAX_FILTERS],
            target_gains: [0.0; AUTOEQ_MAX_FILTERS],
            target_qs: [0.707; AUTOEQ_MAX_FILTERS],
            target_preamp: 0.0,
            current_count: 0,
            current_kinds: [0; AUTOEQ_MAX_FILTERS],
            current_freqs: [1000.0; AUTOEQ_MAX_FILTERS],
            current_gains: [0.0; AUTOEQ_MAX_FILTERS],
            current_qs: [0.707; AUTOEQ_MAX_FILTERS],
            current_preamp: 0.0,
            coeff_a1: [0.0; AUTOEQ_MAX_FILTERS],
            coeff_a2: [0.0; AUTOEQ_MAX_FILTERS],
            coeff_a3: [0.0; AUTOEQ_MAX_FILTERS],
            mix_input: [0.0; AUTOEQ_MAX_FILTERS],
            mix_band: [0.0; AUTOEQ_MAX_FILTERS],
            mix_low: [0.0; AUTOEQ_MAX_FILTERS],
            active_slots: [0; AUTOEQ_MAX_FILTERS],
            running: [false; AUTOEQ_MAX_FILTERS],
            state: Vec::new(),
        }
    }

    pub fn configure(&mut self, channels: usize, sample_rate: i32) {
        let ch = channels.max(1);
        let sr = sample_rate.max(8000);
        if ch == self.channels && sr == self.sample_rate {
            return;
        }
        self.channels = ch;
        self.sample_rate = sr;
        self.state = vec![0.0; ch * AUTOEQ_MAX_FILTERS * 2];
        self.running = [false; AUTOEQ_MAX_FILTERS];
        self.snap_to_target();
    }

    pub fn set_target(
        &mut self,
        enabled: bool,
        count: usize,
        kinds: &[i32; AUTOEQ_MAX_FILTERS],
        freqs: &[f32; AUTOEQ_MAX_FILTERS],
        gains: &[f32; AUTOEQ_MAX_FILTERS],
        qs: &[f32; AUTOEQ_MAX_FILTERS],
        preamp_db: f32,
    ) {
        self.enabled = enabled;
        if !enabled || count == 0 {
            self.target_count = 0;
            self.target_kinds = [0; AUTOEQ_MAX_FILTERS];
            self.target_freqs = [1000.0; AUTOEQ_MAX_FILTERS];
            self.target_gains = [0.0; AUTOEQ_MAX_FILTERS];
            self.target_qs = [0.707; AUTOEQ_MAX_FILTERS];
            self.target_preamp = 0.0;
        } else {
            self.target_count = count.min(AUTOEQ_MAX_FILTERS);
            self.target_kinds = *kinds;
            self.target_freqs = *freqs;
            self.target_gains = *gains;
            self.target_qs = *qs;
            self.target_preamp = preamp_db;
        }
    }

    pub fn reset(&mut self) {
        self.state.fill(0.0);
        self.running = [false; AUTOEQ_MAX_FILTERS];
        self.snap_to_target();
    }

    fn snap_to_target(&mut self) {
        self.current_count = self.target_count;
        self.current_kinds = self.target_kinds;
        self.current_freqs = self.target_freqs;
        self.current_gains = self.target_gains;
        self.current_qs = self.target_qs;
        self.current_preamp = self.target_preamp;
    }

    fn is_settled(&self) -> bool {
        if (self.current_preamp - self.target_preamp).abs() >= Self::SETTLED_DB {
            return false;
        }
        for i in 0..AUTOEQ_MAX_FILTERS {
            if (self.current_gains[i] - self.target_gains[i]).abs() >= Self::SETTLED_DB {
                return false;
            }
        }
        true
    }

    pub fn is_shaping(&self) -> bool {
        self.enabled && (self.target_count > 0 || !self.is_settled())
    }

    fn glide_towards(&mut self) {
        self.current_count = self.target_count;
        for i in 0..AUTOEQ_MAX_FILTERS {
            self.current_kinds[i] = self.target_kinds[i];
            self.current_freqs[i] = self.target_freqs[i];
            self.current_gains[i] +=
                (self.target_gains[i] - self.current_gains[i]) * Self::GLIDE_RATE;
            let from = self.current_qs[i].max(Self::MIN_Q).ln();
            let to = self.target_qs[i].max(Self::MIN_Q).ln();
            self.current_qs[i] = (from + (to - from) * Self::GLIDE_RATE).exp();
        }
        self.current_preamp += (self.target_preamp - self.current_preamp) * Self::GLIDE_RATE;
    }

    fn prepare_sections(&mut self) -> usize {
        let mut active = 0usize;
        for slot in 0..self.current_count {
            if self.current_gains[slot].abs() >= Self::SETTLED_DB {
                self.update_coefficients(slot);
                self.active_slots[active] = slot;
                active += 1;
                self.running[slot] = true;
            } else if self.running[slot] {
                for ch in 0..self.channels {
                    let i = (ch * AUTOEQ_MAX_FILTERS + slot) * 2;
                    self.state[i] = 0.0;
                    self.state[i + 1] = 0.0;
                }
                self.running[slot] = false;
            }
        }
        active
    }

    fn update_coefficients(&mut self, slot: usize) {
        let a = 10.0f32.powf(self.current_gains[slot] / 40.0);
        let q = self.current_qs[slot].max(Self::MIN_Q);
        let sr = self.sample_rate as f32;
        let fc = self.current_freqs[slot].clamp(Self::MIN_HZ, sr * Self::MAX_FREQUENCY_FRACTION);
        let base = (PI * fc as f64 / sr as f64).tan() as f32;
        let (g, k) = match self.current_kinds[slot] {
            0 => {
                let k = 1.0 / (q * a);
                self.mix_input[slot] = 1.0;
                self.mix_band[slot] = k * (a * a - 1.0);
                self.mix_low[slot] = 0.0;
                (base, k)
            }
            1 => {
                let k = 1.0 / q;
                self.mix_input[slot] = 1.0;
                self.mix_band[slot] = k * (a - 1.0);
                self.mix_low[slot] = a * a - 1.0;
                (base / a.sqrt(), k)
            }
            2 => {
                let k = 1.0 / q;
                self.mix_input[slot] = a * a;
                self.mix_band[slot] = k * (1.0 - a) * a;
                self.mix_low[slot] = 1.0 - a * a;
                (base * a.sqrt(), k)
            }
            _ => {
                let k = 1.0 / (q * a);
                self.mix_input[slot] = 1.0;
                self.mix_band[slot] = 0.0;
                self.mix_low[slot] = 0.0;
                (base, k)
            }
        };
        let d = 1.0 / (1.0 + g * (g + k));
        self.coeff_a1[slot] = d;
        self.coeff_a2[slot] = g * d;
        self.coeff_a3[slot] = g * (g * d);
    }

    pub fn process_f32(&mut self, samples: &mut [f32], sample_count: usize) {
        let ch = self.channels;
        if sample_count == 0 || ch == 0 || self.sample_rate == 0 {
            return;
        }
        if self.target_count == 0 && self.is_settled() {
            return;
        }
        let count = sample_count.min(samples.len());
        let mut index = 0usize;
        while index < count {
            let remaining = count - index;
            let sub_block = remaining.min(Self::GLIDE_FRAMES * ch);
            self.glide_towards();
            let active = self.prepare_sections();
            let channel_gain = 10.0f32.powf(self.current_preamp / 20.0);

            let mut at = index;
            let end = index + sub_block;
            while at < end {
                for c in 0..ch {
                    if at >= end {
                        break;
                    }
                    let mut sample = samples[at];
                    for a_idx in 0..active {
                        let slot = self.active_slots[a_idx];
                        let i = (c * AUTOEQ_MAX_FILTERS + slot) * 2;
                        let ic1 = self.state[i];
                        let ic2 = self.state[i + 1];
                        let v3 = sample - ic2;
                        let v1 = self.coeff_a1[slot] * ic1 + self.coeff_a2[slot] * v3;
                        let v2 = ic2 + self.coeff_a2[slot] * ic1 + self.coeff_a3[slot] * v3;
                        self.state[i] = 2.0 * v1 - ic1;
                        self.state[i + 1] = 2.0 * v2 - ic2;
                        sample = self.mix_input[slot] * sample
                            + self.mix_band[slot] * v1
                            + self.mix_low[slot] * v2;
                    }
                    samples[at] = sample * channel_gain;
                    at += 1;
                }
            }
            for a_idx in 0..active {
                let slot = self.active_slots[a_idx];
                for c in 0..ch {
                    let i = (c * AUTOEQ_MAX_FILTERS + slot) * 2;
                    if self.state[i].abs() < Self::DENORMAL_FLOOR {
                        self.state[i] = 0.0;
                    }
                    if self.state[i + 1].abs() < Self::DENORMAL_FLOOR {
                        self.state[i + 1] = 0.0;
                    }
                }
            }
            index = end;
        }
    }
}

// ---------------------------------------------------------------------------
// CrossfeedState (Bauer bs2b)
// ---------------------------------------------------------------------------

const CF_DELAY_SIZE: usize = 256;
const CF_DELAY_MASK: usize = CF_DELAY_SIZE - 1;

pub struct CrossfeedState {
    enabled: bool,
    cutoff_hz: f32,
    level_db: f32,
    delay_us: f32,
    sample_rate: i32,
    channels: usize,

    a1: f32,
    b0d: f32,
    b1d: f32,
    b0c: f32,
    b1c: f32,
    delay_int: usize,
    delay_frac: f32,

    prev_x_direct_l: f32,
    prev_x_direct_r: f32,
    prev_y_direct_l: f32,
    prev_y_direct_r: f32,
    prev_x_cross_l: f32,
    prev_x_cross_r: f32,
    prev_y_cross_l: f32,
    prev_y_cross_r: f32,

    delay_buf_l: [f32; CF_DELAY_SIZE],
    delay_buf_r: [f32; CF_DELAY_SIZE],
    write_idx: usize,
}

impl CrossfeedState {
    const DENORMAL_FLOOR: f32 = 1e-15;

    pub fn new() -> Self {
        Self {
            enabled: false,
            cutoff_hz: 700.0,
            level_db: -6.0,
            delay_us: 265.0,
            sample_rate: 44100,
            channels: 2,
            a1: 0.0,
            b0d: 1.0,
            b1d: 0.0,
            b0c: 0.0,
            b1c: 0.0,
            delay_int: 0,
            delay_frac: 0.0,
            prev_x_direct_l: 0.0,
            prev_x_direct_r: 0.0,
            prev_y_direct_l: 0.0,
            prev_y_direct_r: 0.0,
            prev_x_cross_l: 0.0,
            prev_x_cross_r: 0.0,
            prev_y_cross_l: 0.0,
            prev_y_cross_r: 0.0,
            delay_buf_l: [0.0; CF_DELAY_SIZE],
            delay_buf_r: [0.0; CF_DELAY_SIZE],
            write_idx: 0,
        }
    }

    pub fn configure(&mut self, channels: usize, sample_rate: i32) {
        self.channels = channels;
        self.sample_rate = sample_rate.max(8000);
        self.update_coefficients();
        self.reset();
    }

    pub fn set_params(&mut self, enabled: bool, cutoff_hz: f32, level_db: f32, delay_us: f32) {
        let changed = self.enabled != enabled
            || self.cutoff_hz != cutoff_hz
            || self.level_db != level_db
            || self.delay_us != delay_us;
        self.enabled = enabled;
        self.cutoff_hz = cutoff_hz;
        self.level_db = level_db;
        self.delay_us = delay_us;
        if changed {
            self.update_coefficients();
        }
    }

    pub fn reset(&mut self) {
        self.prev_x_direct_l = 0.0;
        self.prev_x_direct_r = 0.0;
        self.prev_y_direct_l = 0.0;
        self.prev_y_direct_r = 0.0;
        self.prev_x_cross_l = 0.0;
        self.prev_x_cross_r = 0.0;
        self.prev_y_cross_l = 0.0;
        self.prev_y_cross_r = 0.0;
        self.delay_buf_l = [0.0; CF_DELAY_SIZE];
        self.delay_buf_r = [0.0; CF_DELAY_SIZE];
        self.write_idx = 0;
    }

    fn update_coefficients(&mut self) {
        if !self.enabled || self.cutoff_hz <= 0.0 || self.sample_rate <= 0 {
            self.a1 = 0.0;
            self.b0d = 1.0;
            self.b1d = 0.0;
            self.b0c = 0.0;
            self.b1c = 0.0;
            self.delay_int = 0;
            self.delay_frac = 0.0;
            return;
        }
        let sr = self.sample_rate as f32;
        let fc = self.cutoff_hz.clamp(100.0, sr * 0.45);
        let g = 10.0f32.powf(self.level_db / 20.0);
        let w0 = 2.0 * (PI as f32) * fc;
        let wp = w0 / g;
        let k = 2.0 * sr * ((PI as f32) * fc / sr).tan();
        let norm = 1.0 / (k + wp);
        self.a1 = (wp - k) * norm;
        self.b0d = (k + w0) * norm;
        self.b1d = (w0 - k) * norm;
        self.b0c = (wp - w0) * norm;
        self.b1c = self.b0c;

        let delay_samples = (self.delay_us * 1e-6 * sr).clamp(0.0, (CF_DELAY_SIZE - 2) as f32);
        let int_part = delay_samples.floor() as usize;
        self.delay_int = int_part;
        self.delay_frac = delay_samples - int_part as f32;
    }

    pub fn process_f32(&mut self, samples: &mut [f32], sample_count: usize) {
        if !self.enabled || self.cutoff_hz <= 0.0 || self.channels != 2 || sample_count < 2 {
            return;
        }
        let count = sample_count.min(samples.len());
        let a1 = self.a1;
        let b0d = self.b0d;
        let b1d = self.b1d;
        let b0c = self.b0c;
        let b1c = self.b1c;
        let d_int = self.delay_int;
        let d_frac = self.delay_frac;
        let mut w_idx = self.write_idx;

        let mut pxd_l = self.prev_x_direct_l;
        let mut pxd_r = self.prev_x_direct_r;
        let mut pyd_l = self.prev_y_direct_l;
        let mut pyd_r = self.prev_y_direct_r;
        let mut pxc_l = self.prev_x_cross_l;
        let mut pxc_r = self.prev_x_cross_r;
        let mut pyc_l = self.prev_y_cross_l;
        let mut pyc_r = self.prev_y_cross_r;

        let mut at = 0usize;
        while at + 1 < count {
            let x_l = samples[at];
            let x_r = samples[at + 1];

            let yd_l = b0d * x_l + b1d * pxd_l - a1 * pyd_l;
            pxd_l = x_l;
            pyd_l = yd_l;

            let yd_r = b0d * x_r + b1d * pxd_r - a1 * pyd_r;
            pxd_r = x_r;
            pyd_r = yd_r;

            let yc_l = b0c * x_l + b1c * pxc_l - a1 * pyc_l;
            pxc_l = x_l;
            pyc_l = yc_l;

            let yc_r = b0c * x_r + b1c * pxc_r - a1 * pyc_r;
            pxc_r = x_r;
            pyc_r = yc_r;

            self.delay_buf_l[w_idx] = yc_l;
            self.delay_buf_r[w_idx] = yc_r;

            let r0 = w_idx.wrapping_sub(d_int) & CF_DELAY_MASK;
            let r1 = r0.wrapping_sub(1) & CF_DELAY_MASK;

            let dl = self.delay_buf_l[r0];
            let dr = self.delay_buf_r[r0];
            let delayed_l = dl + d_frac * (self.delay_buf_l[r1] - dl);
            let delayed_r = dr + d_frac * (self.delay_buf_r[r1] - dr);

            samples[at] = yd_l + delayed_r;
            samples[at + 1] = yd_r + delayed_l;

            w_idx = (w_idx + 1) & CF_DELAY_MASK;
            at += 2;
        }

        self.write_idx = w_idx;
        self.prev_x_direct_l = pxd_l;
        self.prev_x_direct_r = pxd_r;
        self.prev_y_direct_l = if pyd_l.abs() < Self::DENORMAL_FLOOR { 0.0 } else { pyd_l };
        self.prev_y_direct_r = if pyd_r.abs() < Self::DENORMAL_FLOOR { 0.0 } else { pyd_r };
        self.prev_x_cross_l = pxc_l;
        self.prev_x_cross_r = pxc_r;
        self.prev_y_cross_l = if pyc_l.abs() < Self::DENORMAL_FLOOR { 0.0 } else { pyc_l };
        self.prev_y_cross_r = if pyc_r.abs() < Self::DENORMAL_FLOOR { 0.0 } else { pyc_r };
    }
}

// ---------------------------------------------------------------------------
// SpatialState
// ---------------------------------------------------------------------------

pub struct SpatialState {
    sample_rate: i32,
    channel_count: usize,
    delay_left: Vec<f32>,
    delay_right: Vec<f32>,
    delay_index: usize,
    lowpass_left: f32,
    lowpass_right: f32,
}

impl SpatialState {
    const WIDTH_GAIN: f32 = 2.5;
    const OUTPUT_GAIN: f32 = 0.82;
    const CROSSFEED_GAIN: f32 = 0.2;
    const LOWPASS_COEFF: f32 = 0.3;
    const DELAY_MS: f32 = 15.0;

    pub fn new() -> Self {
        Self {
            sample_rate: 0,
            channel_count: 0,
            delay_left: Vec::new(),
            delay_right: Vec::new(),
            delay_index: 0,
            lowpass_left: 0.0,
            lowpass_right: 0.0,
        }
    }

    pub fn configure(&mut self, sample_rate: i32, channel_count: usize) {
        self.sample_rate = sample_rate;
        self.channel_count = channel_count;
        if channel_count != 2 || sample_rate <= 0 {
            self.delay_left.clear();
            self.delay_right.clear();
            self.delay_index = 0;
            self.lowpass_left = 0.0;
            self.lowpass_right = 0.0;
            return;
        }
        let delay_samples = ((sample_rate as f32 * Self::DELAY_MS / 1000.0).round() as usize).max(1);
        if self.delay_left.len() != delay_samples {
            self.delay_left = vec![0.0; delay_samples];
            self.delay_right = vec![0.0; delay_samples];
        }
        self.flush();
    }

    pub fn flush(&mut self) {
        self.delay_left.fill(0.0);
        self.delay_right.fill(0.0);
        self.delay_index = 0;
        self.lowpass_left = 0.0;
        self.lowpass_right = 0.0;
    }

    pub fn reset(&mut self) {
        self.delay_left.clear();
        self.delay_right.clear();
        self.delay_index = 0;
        self.lowpass_left = 0.0;
        self.lowpass_right = 0.0;
        self.channel_count = 0;
        self.sample_rate = 0;
    }

    pub fn process_f32(&mut self, samples: &mut [f32], frame_count: usize) {
        let delay_size = self.delay_left.len();
        if self.channel_count != 2 || delay_size == 0 || frame_count == 0 {
            return;
        }
        let total_samples = (frame_count * 2).min(samples.len() & !1);
        let mut d_idx = self.delay_index;
        let mut lp_l = self.lowpass_left;
        let mut lp_r = self.lowpass_right;

        let mut idx = 0usize;
        while idx < total_samples {
            let left = samples[idx];
            let right = samples[idx + 1];

            let mid = (left + right) * 0.5;
            let side = (left - right) * 0.5 * Self::WIDTH_GAIN;
            let mut widened_l = mid + side;
            let mut widened_r = mid - side;

            let delayed_r = self.delay_right[d_idx];
            let delayed_l = self.delay_left[d_idx];
            lp_l += Self::LOWPASS_COEFF * (delayed_r - lp_l);
            lp_r += Self::LOWPASS_COEFF * (delayed_l - lp_r);
            widened_l += lp_l * Self::CROSSFEED_GAIN;
            widened_r += lp_r * Self::CROSSFEED_GAIN;

            self.delay_left[d_idx] = left;
            self.delay_right[d_idx] = right;
            d_idx += 1;
            if d_idx == delay_size {
                d_idx = 0;
            }

            samples[idx] = widened_l * Self::OUTPUT_GAIN;
            samples[idx + 1] = widened_r * Self::OUTPUT_GAIN;
            idx += 2;
        }
        self.delay_index = d_idx;
        self.lowpass_left = lp_l;
        self.lowpass_right = lp_r;
    }

    pub fn process_i16(&mut self, src: &[u8], dst: &mut [u8], frame_count: usize) {
        let delay_size = self.delay_left.len();
        let frames = frame_count.min(src.len() / 4).min(dst.len() / 4);
        if frames == 0 {
            return;
        }
        if delay_size == 0 {
            dst[..frames * 4].copy_from_slice(&src[..frames * 4]);
            return;
        }
        const INV_SCALE: f32 = 1.0 / 32768.0;
        let mut d_idx = self.delay_index;
        let mut lp_l = self.lowpass_left;
        let mut lp_r = self.lowpass_right;
        for f in 0..frames {
            let off = f * 4;
            let left = (i16::from_le_bytes([src[off], src[off + 1]]) as f32) * INV_SCALE;
            let right = (i16::from_le_bytes([src[off + 2], src[off + 3]]) as f32) * INV_SCALE;

            let mid = (left + right) * 0.5;
            let side = (left - right) * 0.5 * Self::WIDTH_GAIN;
            let mut widened_l = mid + side;
            let mut widened_r = mid - side;

            let delayed_r = self.delay_right[d_idx];
            let delayed_l = self.delay_left[d_idx];
            lp_l += Self::LOWPASS_COEFF * (delayed_r - lp_l);
            lp_r += Self::LOWPASS_COEFF * (delayed_l - lp_r);
            widened_l += lp_l * Self::CROSSFEED_GAIN;
            widened_r += lp_r * Self::CROSSFEED_GAIN;

            self.delay_left[d_idx] = left;
            self.delay_right[d_idx] = right;
            d_idx += 1;
            if d_idx == delay_size {
                d_idx = 0;
            }

            let out_l = clamp16_from_float(widened_l * Self::OUTPUT_GAIN).to_le_bytes();
            let out_r = clamp16_from_float(widened_r * Self::OUTPUT_GAIN).to_le_bytes();
            dst[off] = out_l[0];
            dst[off + 1] = out_l[1];
            dst[off + 2] = out_r[0];
            dst[off + 3] = out_r[1];
        }
        self.delay_index = d_idx;
        self.lowpass_left = lp_l;
        self.lowpass_right = lp_r;
    }
}

// ---------------------------------------------------------------------------
// TransitionFilterState (24 dB/oct Butterworth LP/HP SVF + Tape Echo)
// ---------------------------------------------------------------------------

const TF_STAGES: usize = 2;
const BUTTERWORTH_Q: [f32; TF_STAGES] = [0.54120, 1.30656];

pub struct TransitionFilterState {
    channel_count: usize,
    sample_rate: i32,
    current_low_hz: f32,
    current_high_hz: f32,

    low_state: Vec<f32>,
    high_state: Vec<f32>,
    low_a1: [f32; TF_STAGES],
    low_a2: [f32; TF_STAGES],
    low_a3: [f32; TF_STAGES],
    high_a1: [f32; TF_STAGES],
    high_a2: [f32; TF_STAGES],
    high_a3: [f32; TF_STAGES],
    high_k: [f32; TF_STAGES],
    filter_dirty: bool,

    echo_ring: Vec<f32>,
    echo_seen_gen: i32,
    echo_delay_frames: usize,
    echo_pos: usize,
    echo_send: f32,
    echo_dry: f32,
    echo_low: Vec<f32>,
    echo_high: Vec<f32>,
    echo_low_coef: f32,
    echo_high_coef: f32,
}

impl TransitionFilterState {
    const OPEN_HZ: f32 = 20_000.0;
    const OFF_HZ: f32 = 20.0;
    const MIN_HZ: f32 = 10.0;
    const GLIDE_FRAMES: usize = 64;
    const GLIDE_RATE: f32 = 0.05;
    const SETTLED_HZ: f32 = 1.0;
    const MAX_CUTOFF_FRACTION: f32 = 0.45;
    const ECHO_FEEDBACK: f32 = 0.4;
    const ECHO_WET: f32 = 0.5;
    const ECHO_LOW_PASS_HZ: f32 = 3_500.0;
    const ECHO_HIGH_PASS_HZ: f32 = 250.0;
    const MAX_ECHO_SECONDS: f32 = 1.0;

    pub fn new() -> Self {
        Self {
            channel_count: 0,
            sample_rate: 0,
            current_low_hz: Self::OPEN_HZ,
            current_high_hz: Self::OFF_HZ,
            low_state: Vec::new(),
            high_state: Vec::new(),
            low_a1: [0.0; TF_STAGES],
            low_a2: [0.0; TF_STAGES],
            low_a3: [0.0; TF_STAGES],
            high_a1: [0.0; TF_STAGES],
            high_a2: [0.0; TF_STAGES],
            high_a3: [0.0; TF_STAGES],
            high_k: [0.0; TF_STAGES],
            filter_dirty: false,
            echo_ring: Vec::new(),
            echo_seen_gen: -1,
            echo_delay_frames: 0,
            echo_pos: 0,
            echo_send: 0.0,
            echo_dry: 1.0,
            echo_low: Vec::new(),
            echo_high: Vec::new(),
            echo_low_coef: 0.0,
            echo_high_coef: 0.0,
        }
    }

    fn one_pole(hz: f32, sample_rate: i32) -> f32 {
        if sample_rate <= 0 {
            0.0
        } else {
            (1.0 - (-2.0 * PI * hz as f64 / sample_rate as f64).exp()) as f32
        }
    }

    pub fn configure(
        &mut self,
        sample_rate: i32,
        channel_count: usize,
        target_low_hz: f32,
        target_high_hz: f32,
        echo_gen: i32,
    ) {
        self.sample_rate = sample_rate;
        self.channel_count = channel_count;
        let req = channel_count * TF_STAGES * 2;
        if self.low_state.len() != req {
            self.low_state = vec![0.0; req];
            self.high_state = vec![0.0; req];
        }
        self.current_low_hz = target_low_hz;
        self.current_high_hz = target_high_hz;
        if self.echo_low.len() != channel_count {
            self.echo_low = vec![0.0; channel_count];
            self.echo_high = vec![0.0; channel_count];
        }
        self.echo_low_coef = Self::one_pole(Self::ECHO_LOW_PASS_HZ, sample_rate);
        self.echo_high_coef = Self::one_pole(Self::ECHO_HIGH_PASS_HZ, sample_rate);
        self.echo_seen_gen = echo_gen.wrapping_sub(1);
    }

    pub fn flush(&mut self, target_low_hz: f32, target_high_hz: f32, echo_gen: i32) {
        self.low_state.fill(0.0);
        self.high_state.fill(0.0);
        self.filter_dirty = false;
        self.current_low_hz = target_low_hz;
        self.current_high_hz = target_high_hz;
        self.echo_seen_gen = echo_gen.wrapping_sub(1);
    }

    pub fn reset(&mut self, echo_gen: i32) {
        self.low_state.clear();
        self.high_state.clear();
        self.filter_dirty = false;
        self.current_low_hz = Self::OPEN_HZ;
        self.current_high_hz = Self::OFF_HZ;
        self.echo_seen_gen = echo_gen.wrapping_sub(1);
        self.channel_count = 0;
        self.sample_rate = 0;
    }

    #[inline]
    pub fn is_filtering(&self, target_low_hz: f32, target_high_hz: f32) -> bool {
        target_low_hz < Self::OPEN_HZ
            || target_high_hz > Self::OFF_HZ
            || self.current_low_hz < Self::OPEN_HZ - Self::SETTLED_HZ
            || self.current_high_hz > Self::OFF_HZ + Self::SETTLED_HZ
    }

    #[inline]
    fn glide(current: f32, target: f32) -> f32 {
        let from = current.max(Self::MIN_HZ).ln();
        let to = target.max(Self::MIN_HZ).ln();
        (from + (to - from) * Self::GLIDE_RATE).exp()
    }

    fn update_low_coeffs(&mut self) {
        if self.sample_rate <= 0 {
            return;
        }
        let sr = self.sample_rate as f32;
        let hz = self.current_low_hz.clamp(Self::MIN_HZ, sr * Self::MAX_CUTOFF_FRACTION);
        let g = (PI * hz as f64 / sr as f64).tan() as f32;
        for stage in 0..TF_STAGES {
            let k = 1.0 / BUTTERWORTH_Q[stage];
            let a1 = 1.0 / (1.0 + g * (g + k));
            self.low_a1[stage] = a1;
            self.low_a2[stage] = g * a1;
            self.low_a3[stage] = g * (g * a1);
        }
    }

    fn update_high_coeffs(&mut self) {
        if self.sample_rate <= 0 {
            return;
        }
        let sr = self.sample_rate as f32;
        let hz = self.current_high_hz.clamp(Self::MIN_HZ, sr * Self::MAX_CUTOFF_FRACTION);
        let g = (PI * hz as f64 / sr as f64).tan() as f32;
        for stage in 0..TF_STAGES {
            let k = 1.0 / BUTTERWORTH_Q[stage];
            let a1 = 1.0 / (1.0 + g * (g + k));
            self.high_a1[stage] = a1;
            self.high_a2[stage] = g * a1;
            self.high_a3[stage] = g * (g * a1);
            self.high_k[stage] = k;
        }
    }

    #[inline(always)]
    fn low_pass(&mut self, channel: usize, mut value: f32) -> f32 {
        for stage in 0..TF_STAGES {
            let i = (channel * TF_STAGES + stage) * 2;
            let ic1 = self.low_state[i];
            let ic2 = self.low_state[i + 1];
            let v3 = value - ic2;
            let v1 = self.low_a1[stage] * ic1 + self.low_a2[stage] * v3;
            let v2 = ic2 + self.low_a2[stage] * ic1 + self.low_a3[stage] * v3;
            self.low_state[i] = 2.0 * v1 - ic1;
            self.low_state[i + 1] = 2.0 * v2 - ic2;
            value = v2;
        }
        value
    }

    #[inline(always)]
    fn high_pass(&mut self, channel: usize, mut value: f32) -> f32 {
        for stage in 0..TF_STAGES {
            let i = (channel * TF_STAGES + stage) * 2;
            let ic1 = self.high_state[i];
            let ic2 = self.high_state[i + 1];
            let v3 = value - ic2;
            let v1 = self.high_a1[stage] * ic1 + self.high_a2[stage] * v3;
            let v2 = ic2 + self.high_a2[stage] * ic1 + self.high_a3[stage] * v3;
            self.high_state[i] = 2.0 * v1 - ic1;
            self.high_state[i + 1] = 2.0 * v2 - ic2;
            value -= self.high_k[stage] * v1 + v2;
        }
        value
    }

    fn clear_state_if_needed(&mut self) {
        if !self.filter_dirty {
            return;
        }
        self.low_state.fill(0.0);
        self.high_state.fill(0.0);
        self.filter_dirty = false;
    }

    fn start_echo(&mut self, echo_seconds: f32, echo_gen: i32) {
        self.echo_seen_gen = echo_gen;
        let ch = self.channel_count.max(1);
        let max_frames = (Self::MAX_ECHO_SECONDS * self.sample_rate as f32) as usize;
        let delay_frames = ((echo_seconds.clamp(0.0, Self::MAX_ECHO_SECONDS) * self.sample_rate as f32) as usize)
            .min(max_frames);
        let needed = delay_frames * ch;
        if needed > self.echo_ring.len() {
            self.echo_ring.resize(needed, 0.0);
        }
        self.echo_delay_frames = delay_frames;
        for v in &mut self.echo_ring[..needed] {
            *v = 0.0;
        }
        self.echo_low.fill(0.0);
        self.echo_high.fill(0.0);
        self.echo_pos = 0;
        self.echo_send = 0.0;
        self.echo_dry = 1.0;
    }

    #[allow(clippy::too_many_arguments)]
    pub fn process_f32(
        &mut self,
        samples: &mut [f32],
        frame_count: usize,
        target_low_hz: f32,
        target_high_hz: f32,
        echo_engaged: bool,
        echo_target_send: f32,
        echo_target_dry: f32,
        echo_seconds: f32,
        echo_gen: i32,
    ) -> bool {
        let ch = self.channel_count;
        if frame_count == 0 || ch == 0 || self.sample_rate <= 0 {
            return false;
        }
        let frames = frame_count.min(samples.len() / ch);

        let parked = target_low_hz >= Self::OPEN_HZ
            && target_high_hz <= Self::OFF_HZ
            && self.current_low_hz >= Self::OPEN_HZ - Self::SETTLED_HZ
            && self.current_high_hz <= Self::OFF_HZ + Self::SETTLED_HZ;

        if parked {
            self.clear_state_if_needed();
        } else {
            self.filter_dirty = true;
            let mut remaining = frames;
            let mut frame_offset = 0usize;
            while remaining > 0 {
                let sub_block = remaining.min(Self::GLIDE_FRAMES);
                self.current_low_hz = Self::glide(self.current_low_hz, target_low_hz);
                self.current_high_hz = Self::glide(self.current_high_hz, target_high_hz);
                let low_on = self.current_low_hz < Self::OPEN_HZ - Self::SETTLED_HZ;
                let high_on = self.current_high_hz > Self::OFF_HZ + Self::SETTLED_HZ;
                if low_on {
                    self.update_low_coeffs();
                }
                if high_on {
                    self.update_high_coeffs();
                }
                for f in 0..sub_block {
                    let base = (frame_offset + f) * ch;
                    for c in 0..ch {
                        let mut sample = samples[base + c];
                        if low_on {
                            sample = self.low_pass(c, sample);
                        }
                        if high_on {
                            sample = self.high_pass(c, sample);
                        }
                        samples[base + c] = sample;
                    }
                }
                frame_offset += sub_block;
                remaining -= sub_block;
            }
        }

        if echo_engaged {
            if self.echo_seen_gen != echo_gen {
                self.start_echo(echo_seconds, echo_gen);
            }
            let delay = self.echo_delay_frames;
            let send_step = (echo_target_send - self.echo_send) / frames as f32;
            let dry_step = (echo_target_dry - self.echo_dry) / frames as f32;
            let mut send = self.echo_send;
            let mut dry = self.echo_dry;
            if delay == 0 {
                for f in 0..frames {
                    dry += dry_step;
                    let base = f * ch;
                    for c in 0..ch {
                        samples[base + c] *= dry;
                    }
                }
            } else {
                let low_c = self.echo_low_coef;
                let high_c = self.echo_high_coef;
                let mut pos = self.echo_pos;
                for f in 0..frames {
                    send += send_step;
                    dry += dry_step;
                    let base = f * ch;
                    let ring_base = pos * ch;
                    for c in 0..ch {
                        let input = samples[base + c];
                        let delayed = self.echo_ring[ring_base + c];
                        let darker = self.echo_low[c] + low_c * (delayed - self.echo_low[c]);
                        self.echo_low[c] = darker;
                        let rumble = self.echo_high[c] + high_c * (darker - self.echo_high[c]);
                        self.echo_high[c] = rumble;
                        self.echo_ring[ring_base + c] =
                            input * send + (darker - rumble) * Self::ECHO_FEEDBACK;
                        samples[base + c] = input * dry + delayed * Self::ECHO_WET;
                    }
                    pos += 1;
                    if pos == delay {
                        pos = 0;
                    }
                }
                self.echo_pos = pos;
            }
            self.echo_send = echo_target_send;
            self.echo_dry = echo_target_dry;
        }

        self.is_filtering(target_low_hz, target_high_hz)
    }

    pub fn process_i16(
        &mut self,
        src: &[u8],
        dst: &mut [u8],
        frame_count: usize,
        target_low_hz: f32,
        target_high_hz: f32,
    ) -> bool {
        let ch = self.channel_count;
        let bpf = 2 * ch;
        if frame_count == 0 || bpf == 0 || self.sample_rate <= 0 {
            return false;
        }
        let frames = frame_count.min(src.len() / bpf).min(dst.len() / bpf);
        let parked = target_low_hz >= Self::OPEN_HZ
            && target_high_hz <= Self::OFF_HZ
            && self.current_low_hz >= Self::OPEN_HZ - Self::SETTLED_HZ
            && self.current_high_hz <= Self::OFF_HZ + Self::SETTLED_HZ;
        if parked {
            self.clear_state_if_needed();
            dst[..frames * bpf].copy_from_slice(&src[..frames * bpf]);
            return false;
        }
        self.filter_dirty = true;
        const INV_SCALE: f32 = 1.0 / 32768.0;
        let mut remaining = frames;
        let mut byte_off = 0usize;
        while remaining > 0 {
            let sub_block = remaining.min(Self::GLIDE_FRAMES);
            self.current_low_hz = Self::glide(self.current_low_hz, target_low_hz);
            self.current_high_hz = Self::glide(self.current_high_hz, target_high_hz);
            let low_on = self.current_low_hz < Self::OPEN_HZ - Self::SETTLED_HZ;
            let high_on = self.current_high_hz > Self::OFF_HZ + Self::SETTLED_HZ;
            if low_on {
                self.update_low_coeffs();
            }
            if high_on {
                self.update_high_coeffs();
            }
            for _ in 0..sub_block {
                for c in 0..ch {
                    let s_off = byte_off + c * 2;
                    let mut sample =
                        (i16::from_le_bytes([src[s_off], src[s_off + 1]]) as f32) * INV_SCALE;
                    if low_on {
                        sample = self.low_pass(c, sample);
                    }
                    if high_on {
                        sample = self.high_pass(c, sample);
                    }
                    let out = clamp16_from_float(sample).to_le_bytes();
                    dst[s_off] = out[0];
                    dst[s_off + 1] = out[1];
                }
                byte_off += bpf;
            }
            remaining -= sub_block;
        }
        self.is_filtering(target_low_hz, target_high_hz)
    }
}

// ---------------------------------------------------------------------------
// LoudnessState
// ---------------------------------------------------------------------------

pub struct LoudnessState {
    sample_rate: i32,
    channel_count: usize,
    current_gain: f32,
    current_trim: f32,
    reduction: f32,
    glide_coef: f32,
    release_coef: f32,
}

impl LoudnessState {
    const LIMIT: f32 = 0.985;
    const GLIDE_SECONDS: f64 = 0.04;
    const RELEASE_SECONDS: f64 = 0.08;
    const SETTLED: f32 = 1e-4;
    const PARK_REDUCTION: f32 = 0.97;

    pub fn new() -> Self {
        Self {
            sample_rate: 0,
            channel_count: 0,
            current_gain: 1.0,
            current_trim: 1.0,
            reduction: 1.0,
            glide_coef: 1.0,
            release_coef: 1.0,
        }
    }

    fn coef(seconds: f64, rate: i32) -> f32 {
        if rate <= 0 {
            1.0
        } else {
            (1.0 - (-1.0 / (seconds * rate as f64)).exp()) as f32
        }
    }

    pub fn configure(&mut self, sample_rate: i32, channel_count: usize) {
        self.sample_rate = sample_rate;
        self.channel_count = channel_count;
        self.glide_coef = Self::coef(Self::GLIDE_SECONDS, sample_rate);
        self.release_coef = Self::coef(Self::RELEASE_SECONDS, sample_rate);
    }

    pub fn flush(&mut self) {
        self.reduction = 1.0;
    }

    pub fn reset(&mut self) {
        self.sample_rate = 0;
        self.channel_count = 0;
        self.reduction = 1.0;
    }

    pub fn process_f32(
        &mut self,
        samples: &mut [f32],
        frame_count: usize,
        target_gain: f32,
        target_trim: f32,
        hold_limiter: bool,
        snap: bool,
    ) {
        let ch = self.channel_count;
        if frame_count == 0 || ch == 0 || self.sample_rate <= 0 {
            return;
        }
        if snap {
            self.current_gain = target_gain;
            self.current_trim = target_trim;
        }
        if !hold_limiter
            && target_gain == 1.0
            && target_trim >= 1.0
            && (self.current_gain - 1.0).abs() < Self::SETTLED
            && self.current_trim >= 1.0 - Self::SETTLED
            && self.reduction >= Self::PARK_REDUCTION
        {
            self.current_gain = 1.0;
            self.current_trim = 1.0;
            self.reduction = 1.0;
            return;
        }

        let frames = frame_count.min(samples.len() / ch);
        let mut gain = self.current_gain;
        let mut trim = self.current_trim;
        let mut gr = self.reduction;
        let g_coef = self.glide_coef;
        let r_coef = self.release_coef;
        let mut idx = 0usize;

        for _ in 0..frames {
            gain += (target_gain - gain) * g_coef;
            trim += (target_trim - trim) * g_coef;
            let scale = gain * trim;
            let mut peak = 0.0f32;
            for c in 0..ch {
                let mag = samples[idx + c].abs();
                if mag > peak {
                    peak = mag;
                }
            }
            peak *= scale;
            let wanted = if peak > Self::LIMIT {
                Self::LIMIT / peak
            } else {
                1.0
            };
            gr = if wanted < gr {
                wanted
            } else {
                gr + (wanted - gr) * r_coef
            };
            let applied = scale * gr;
            for c in 0..ch {
                samples[idx + c] *= applied;
            }
            idx += ch;
        }

        self.current_gain = gain;
        self.current_trim = trim;
        self.reduction = gr;
    }
}

// ---------------------------------------------------------------------------
// WSOLA best-join search (used by DesktopAudioSpeed)
// ---------------------------------------------------------------------------

/// Finds the offset in `[-search, search]` around `from` whose waveform best matches `tail`
/// by normalized correlation (sampled every 4th frame, matching DesktopAudioSpeed.bestOffset).
pub fn wsola_best_offset(
    tail: &[f32],
    pending: &[f32],
    pending_frames: usize,
    channels: usize,
    hop: usize,
    search: i32,
    from: i32,
    last_offset: i32,
) -> i32 {
    const JOIN_MARGIN: f32 = 0.001;
    if channels == 0 || hop == 0 || search < 0 || tail.len() < hop * channels {
        return last_offset.clamp(-search.max(0), search.max(0));
    }
    let avail_frames = pending_frames.min(pending.len() / channels);

    let score = |start: i32| -> f32 {
        if start < 0 || (start as usize) + hop > avail_frames {
            return f32::NEG_INFINITY;
        }
        let s = start as usize;
        let mut dot = 0.0f32;
        let mut energy = 0.0f32;
        let mut frame = 0usize;
        if channels == 2 {
            while frame < hop {
                let ti = frame * 2;
                let pi = (s + frame) * 2;
                let t = tail[ti] + tail[ti + 1];
                let p = pending[pi] + pending[pi + 1];
                dot += t * p;
                energy += p * p;
                frame += 4;
            }
        } else {
            while frame < hop {
                let ti = frame * channels;
                let pi = (s + frame) * channels;
                let mut t = 0.0f32;
                let mut p = 0.0f32;
                for c in 0..channels {
                    t += tail[ti + c];
                    p += pending[pi + c];
                }
                dot += t * p;
                energy += p * p;
                frame += 4;
            }
        }
        dot / (energy + 1e-9f32).sqrt()
    };

    let mut best_offset = last_offset.clamp(-search, search);
    let mut best = score(from + best_offset);
    let mut offset = -search;
    while offset <= search {
        if offset != best_offset {
            let candidate = score(from + offset);
            if candidate > best + JOIN_MARGIN * best.abs() {
                best = candidate;
                best_offset = offset;
            }
        }
        offset += 1;
    }
    best_offset
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn eq_lifts_1khz_bell_by_requested_db() {
        let mut eq = EqualizerState::new();
        let mut gains = [0.0f32; EQ_SLOTS];
        let mut qs = [0.707f32; EQ_SLOTS];
        gains[3] = 6.0;
        qs[3] = 1.0;
        eq.set_target(&gains, &qs, 0.0, 0.0);
        eq.configure(48_000, 2);

        let frames = 48_000usize;
        let mut buf = vec![0.0f32; frames * 2];
        for f in 0..frames {
            let s = 0.1 * (2.0 * PI * 1000.0 * f as f64 / 48_000.0).sin() as f32;
            buf[f * 2] = s;
            buf[f * 2 + 1] = s;
        }
        assert!(eq.process_f32(&mut buf, frames));

        let mut re = 0.0f64;
        let mut im = 0.0f64;
        let start = frames / 2;
        let count = frames - start;
        for f in start..frames {
            let s = buf[f * 2] as f64;
            let phase = 2.0 * PI * 1000.0 * f as f64 / 48_000.0;
            re += s * phase.cos();
            im += s * phase.sin();
        }
        let amp = 2.0 * (re * re + im * im).sqrt() / count as f64;
        let db = 20.0 * (amp / 0.1).log10();
        assert!((db - 6.0).abs() < 0.25, "expected ~6 dB, got {db} dB");
    }

    #[test]
    fn loudness_stays_bit_exact_when_parked() {
        let mut l = LoudnessState::new();
        l.configure(48_000, 2);
        let orig = [0.123456f32, -0.654321, 0.999, -0.999];
        let mut buf = orig;
        l.process_f32(&mut buf, 2, 1.0, 1.0, false, true);
        assert_eq!(buf, orig);
    }

    #[test]
    fn crossfeed_preserves_mono_identity() {
        let mut cf = CrossfeedState::new();
        cf.configure(2, 48_000);
        cf.set_params(true, 700.0, -6.0, 265.0);
        let mut buf = vec![0.5f32; 4096 * 2];
        cf.process_f32(&mut buf, 4096 * 2);
        let last_l = buf[4095 * 2];
        let last_r = buf[4095 * 2 + 1];
        assert!((last_l - 0.5).abs() < 0.01, "mono DC left={last_l}");
        assert!((last_r - 0.5).abs() < 0.01, "mono DC right={last_r}");
    }

    #[test]
    fn eq_limited_clamps_peaks_below_ceiling() {
        let mut eq = EqualizerState::new();
        let mut gains = [0.0f32; EQ_SLOTS];
        let mut qs = [0.707f32; EQ_SLOTS];
        gains[3] = 12.0;
        qs[3] = 1.0;
        eq.set_target(&gains, &qs, 0.0, 0.0);
        eq.configure(48_000, 2);

        let frames = 2048usize;
        let mut buf = vec![0.0f32; frames * 2];
        for f in 0..frames {
            let s = 0.8 * (2.0 * PI * 1000.0 * f as f64 / 48_000.0).sin() as f32;
            buf[f * 2] = s;
            buf[f * 2 + 1] = s;
        }
        assert!(eq.process_f32_limited(&mut buf, frames));
        let max_peak = buf.iter().map(|v| v.abs()).fold(0.0f32, f32::max);
        assert!(max_peak <= PeakLimiter::CEILING + 1e-4, "peak exceeded ceiling: {max_peak}");
    }

    #[test]
    fn wsola_finds_exact_continuation_offset() {
        let channels = 2usize;
        let hop = 256usize;
        let search = 64i32;
        let total_frames = 1024usize;
        let mut pending = vec![0.0f32; total_frames * channels];
        for f in 0..total_frames {
            let s = (2.0 * PI * 440.0 * f as f64 / 48_000.0).sin() as f32;
            pending[f * 2] = s;
            pending[f * 2 + 1] = s * 0.5;
        }
        let target_start = 420usize;
        let tail = pending[target_start * channels..(target_start + hop) * channels].to_vec();
        let offset = wsola_best_offset(&tail, &pending, total_frames, channels, hop, search, 400, 0);
        assert_eq!(offset, 20);
    }
}
