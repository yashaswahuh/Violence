//! Fast RMS energy envelope and radix-2 FFT normalized cross-correlation
//! for `VersionAudioAligner`. Eliminates megabytes of transient JVM `DoubleArray`
//! allocations during live version switches.

use std::f64::consts::PI;

pub fn compute_energy_envelope(
    samples: &[f32],
    sample_rate: f64,
    hop_ms: f64,
    win_ms: f64,
) -> Vec<f32> {
    if samples.is_empty() || sample_rate <= 0.0 {
        return Vec::new();
    }
    let hop_samples = ((sample_rate * (hop_ms / 1000.0)) as isize).max(1) as usize;
    let win_samples = ((sample_rate * (win_ms / 1000.0)) as isize).max(hop_samples as isize) as usize;
    if samples.len() <= win_samples {
        return Vec::new();
    }
    let num_frames = (samples.len() - win_samples) / hop_samples;
    if num_frames == 0 {
        return Vec::new();
    }

    let mut env = Vec::with_capacity(num_frames);
    for i in 0..num_frames {
        let start = i * hop_samples;
        let end = (start + win_samples).min(samples.len());
        let mut sum_sq = 0.0f64;
        for &s in &samples[start..end] {
            let d = s as f64;
            sum_sq += d * d;
        }
        env.push((sum_sq / (end - start) as f64).sqrt() as f32);
    }
    env
}

/// Returns `[best_lag as f64, best_correlation, min_lag as f64, max_lag as f64]`.
pub fn cross_correlate(
    source_env: &[f32],
    target_env: &[f32],
    hop_ms: f64,
    max_lag_sec: f64,
) -> [f64; 4] {
    if source_env.is_empty() || target_env.is_empty() {
        return [0.0, 0.0, 0.0, 0.0];
    }

    let max_lag_frames = (max_lag_sec * 1000.0 / hop_ms) as i32;
    let min_overlap_frames = (3.0 * 1000.0 / hop_ms) as i32;

    let n = source_env.len() as i32;
    let m = target_env.len() as i32;

    let min_lag = (-max_lag_frames).max(-(n - min_overlap_frames));
    let max_lag = max_lag_frames.min(m - min_overlap_frames);

    let cross_terms = cross_terms_by_lag(source_env, target_env);

    let mut src_prefix = vec![0.0f64; source_env.len() + 1];
    let mut src_sq_prefix = vec![0.0f64; source_env.len() + 1];
    for (i, &v_f32) in source_env.iter().enumerate() {
        let v = v_f32 as f64;
        src_prefix[i + 1] = src_prefix[i] + v;
        src_sq_prefix[i + 1] = src_sq_prefix[i] + v * v;
    }

    let mut tgt_prefix = vec![0.0f64; target_env.len() + 1];
    let mut tgt_sq_prefix = vec![0.0f64; target_env.len() + 1];
    for (i, &v_f32) in target_env.iter().enumerate() {
        let v = v_f32 as f64;
        tgt_prefix[i + 1] = tgt_prefix[i] + v;
        tgt_sq_prefix[i + 1] = tgt_sq_prefix[i] + v * v;
    }

    let mut best_lag = 0i32;
    let mut best_correlation = -1.0f64;

    for lag in min_lag..=max_lag {
        let src_start = 0.max(-lag) as usize;
        let tgt_start = 0.max(lag) as usize;
        let overlap_len = (source_env.len() - src_start).min(target_env.len() - tgt_start);
        if (overlap_len as i32) < min_overlap_frames {
            continue;
        }
        let ov_f = overlap_len as f64;

        let sum_src = src_prefix[src_start + overlap_len] - src_prefix[src_start];
        let sum_tgt = tgt_prefix[tgt_start + overlap_len] - tgt_prefix[tgt_start];
        let sum_src_sq = src_sq_prefix[src_start + overlap_len] - src_sq_prefix[src_start];
        let sum_tgt_sq = tgt_sq_prefix[tgt_start + overlap_len] - tgt_sq_prefix[tgt_start];

        let cross_idx = (lag + n - 1) as usize;
        let num = cross_terms[cross_idx] - sum_src * sum_tgt / ov_f;
        let den_src = sum_src_sq - sum_src * sum_src / ov_f;
        let den_tgt = sum_tgt_sq - sum_tgt * sum_tgt / ov_f;

        let prod = den_src * den_tgt;
        let denom = if prod > 0.0 { prod.sqrt() } else { 0.0 };
        if denom > 1e-6 {
            let r = num / denom;
            if r > best_correlation {
                best_correlation = r;
                best_lag = lag;
            }
        }
    }

    [
        best_lag as f64,
        best_correlation,
        min_lag as f64,
        max_lag as f64,
    ]
}

fn cross_terms_by_lag(source: &[f32], target: &[f32]) -> Vec<f64> {
    let n = source.len();
    let m = target.len();
    let mut fft_len = 1usize;
    while fft_len < n + m {
        fft_len <<= 1;
    }

    let mut src_re = vec![0.0f64; fft_len];
    let mut src_im = vec![0.0f64; fft_len];
    for (i, &v) in source.iter().enumerate() {
        src_re[i] = v as f64;
    }

    let mut tgt_re = vec![0.0f64; fft_len];
    let mut tgt_im = vec![0.0f64; fft_len];
    for (i, &v) in target.iter().enumerate() {
        tgt_re[i] = v as f64;
    }

    fft(&mut src_re, &mut src_im, false);
    fft(&mut tgt_re, &mut tgt_im, false);

    // conj(X) * Y
    for i in 0..fft_len {
        let a = src_re[i];
        let b = -src_im[i];
        let c = tgt_re[i];
        let d = tgt_im[i];
        src_re[i] = a * c - b * d;
        src_im[i] = a * d + b * c;
    }
    fft(&mut src_re, &mut src_im, true);

    let mut result = vec![0.0f64; n + m - 1];
    let n_i = n as isize;
    let m_i = m as isize;
    let fl_i = fft_len as isize;
    for lag in -(n_i - 1)..m_i {
        let bin = (((lag % fl_i) + fl_i) % fl_i) as usize;
        result[(lag + n_i - 1) as usize] = src_re[bin];
    }
    result
}

fn fft(re: &mut [f64], im: &mut [f64], inverse: bool) {
    let n = re.len();
    let mut j = 0usize;
    for i in 1..n {
        let mut bit = n >> 1;
        while (j & bit) != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j |= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }

    let mut len = 2usize;
    while len <= n {
        let half = len >> 1;
        let angle = 2.0 * PI / (len as f64) * if inverse { 1.0 } else { -1.0 };
        let step_re = angle.cos();
        let step_im = angle.sin();
        let mut start = 0usize;
        while start < n {
            let mut tw_re = 1.0f64;
            let mut tw_im = 0.0f64;
            for k in 0..half {
                let i0 = start + k;
                let i1 = i0 + half;
                let even_re = re[i0];
                let even_im = im[i0];
                let r1 = re[i1];
                let m1 = im[i1];
                let odd_re = r1 * tw_re - m1 * tw_im;
                let odd_im = r1 * tw_im + m1 * tw_re;
                re[i0] = even_re + odd_re;
                im[i0] = even_im + odd_im;
                re[i1] = even_re - odd_re;
                im[i1] = even_im - odd_im;
                let next_re = tw_re * step_re - tw_im * step_im;
                tw_im = tw_re * step_im + tw_im * step_re;
                tw_re = next_re;
            }
            start += len;
        }
        len <<= 1;
    }

    if inverse {
        let inv_n = 1.0 / (n as f64);
        for i in 0..n {
            re[i] *= inv_n;
            im[i] *= inv_n;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn finds_planted_lag_accurately() {
        let mut seed = 0x123456789abcdef0u64;
        let mut next_f = || -> f32 {
            seed ^= seed << 13;
            seed ^= seed >> 7;
            seed ^= seed << 17;
            ((seed >> 40) as f32) / ((1u32 << 24) as f32)
        };
        let source: Vec<f32> = (0..900).map(|_| next_f()).collect();
        let true_lag = 286isize;
        let target: Vec<f32> = (0..900)
            .map(|i| {
                let si = i as isize - true_lag;
                if si >= 0 && (si as usize) < source.len() {
                    source[si as usize]
                } else {
                    next_f() * 0.3
                }
            })
            .collect();

        let res = cross_correlate(&source, &target, 10.0, 40.0);
        assert_eq!(res[0] as i32, 286);
        assert!(res[1] > 0.9, "expected high confidence, got {}", res[1]);
    }
}
