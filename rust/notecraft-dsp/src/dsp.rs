//! Real-time polyphonic Note Block Studio & Synthesized DSP engine in pure safe Rust.
//!
//! Features:
//! - 2048-entry sine wavetable (zero per-sample sin() calls)
//! - Multiplicative exponential envelopes + smooth tail fade (zero clicks/pops)
//! - Xorshift32 lock-free noise generator
//! - Dual timbre modes: Minecraft Note Block (all 20 vanilla instruments incl. v6 trumpets) & Stereo Synth
//! - 5-band Double-precision (f64) peaking biquad equalizer (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz)
//! - Strictly monotonic C1 soft-knee limiter (zero clipping, zero wave-folding distortion)

use std::f64::consts::PI;

const TABLE_SIZE: usize = 2048;
const TABLE_MASK: usize = TABLE_SIZE - 1;
const BAND_FREQS: [f64; 5] = [60.0, 230.0, 910.0, 3600.0, 14000.0];
const BAND_QS: [f64; 5] = [0.9, 1.2, 1.2, 1.2, 0.9];

pub struct SinTable {
    data: [f32; TABLE_SIZE],
}

impl SinTable {
    pub fn new() -> Self {
        let mut data = [0.0f32; TABLE_SIZE];
        for (i, slot) in data.iter_mut().enumerate() {
            *slot = ((i as f64 / TABLE_SIZE as f64) * 2.0 * PI).sin() as f32;
        }
        Self { data }
    }

    #[inline(always)]
    pub fn lookup(&self, phase01: f32) -> f32 {
        let idx = ((phase01 * TABLE_SIZE as f32) as i32 as usize) & TABLE_MASK;
        self.data[idx]
    }
}

/// Strictly monotonic C1 soft-knee limiter tuned with TWS/Bluetooth headroom.
/// Linear up to 0.56, smoothly saturates asymptotically toward ±0.84 (-1.5 dBFS)
/// so lossy Bluetooth SBC/AAC codecs never experience inter-sample clipping distortion.
#[inline(always)]
pub fn soft_limit(x: f32) -> f32 {
    if !x.is_finite() {
        return 0.0;
    }
    let ax = x.abs();
    if ax <= 0.56 {
        return x;
    }
    let d = ax - 0.56;
    let mag = 0.56 + 0.28 * (d / (d + 0.28));
    if x >= 0.0 { mag } else { -mag }
}

/// First-order stereo DC blocker (~15 Hz high-pass) preventing bass offset distortion on TWS drivers.
struct DcBlocker {
    r: f32,
    prev_in_l: f32,
    prev_out_l: f32,
    prev_in_r: f32,
    prev_out_r: f32,
}

impl DcBlocker {
    fn new(sample_rate: f32) -> Self {
        let r = (1.0 - (2.0 * std::f32::consts::PI * 15.0 / sample_rate)).clamp(0.95, 0.999);
        Self { r, prev_in_l: 0.0, prev_out_l: 0.0, prev_in_r: 0.0, prev_out_r: 0.0 }
    }

    #[inline(always)]
    fn process_l(&mut self, x: f32) -> f32 {
        let y = x - self.prev_in_l + self.r * self.prev_out_l;
        self.prev_in_l = x;
        self.prev_out_l = if y.is_finite() { y } else { 0.0 };
        self.prev_out_l
    }

    #[inline(always)]
    fn process_r(&mut self, x: f32) -> f32 {
        let y = x - self.prev_in_r + self.r * self.prev_out_r;
        self.prev_in_r = x;
        self.prev_out_r = if y.is_finite() { y } else { 0.0 };
        self.prev_out_r
    }

    fn reset(&mut self) {
        self.prev_in_l = 0.0;
        self.prev_out_l = 0.0;
        self.prev_in_r = 0.0;
        self.prev_out_r = 0.0;
    }
}

#[derive(Clone)]
struct Biquad {
    b0: f64,
    b1: f64,
    b2: f64,
    a1: f64,
    a2: f64,
    z1_l: f64,
    z2_l: f64,
    z1_r: f64,
    z2_r: f64,
}

impl Biquad {
    fn new() -> Self {
        Self {
            b0: 1.0,
            b1: 0.0,
            b2: 0.0,
            a1: 0.0,
            a2: 0.0,
            z1_l: 0.0,
            z2_l: 0.0,
            z1_r: 0.0,
            z2_r: 0.0,
        }
    }

    fn set_peaking(&mut self, freq: f64, q: f64, gain_db: f64, sample_rate: f64) {
        if gain_db.abs() < 0.05 {
            self.b0 = 1.0;
            self.b1 = 0.0;
            self.b2 = 0.0;
            self.a1 = 0.0;
            self.a2 = 0.0;
            return;
        }
        let a = 10.0_f64.powf(gain_db / 40.0);
        let w0 = 2.0 * PI * freq.clamp(20.0, sample_rate * 0.45) / sample_rate;
        let alpha = w0.sin() / (2.0 * q);
        let cos_w0 = w0.cos();

        let nb0 = 1.0 + alpha * a;
        let nb1 = -2.0 * cos_w0;
        let nb2 = 1.0 - alpha * a;
        let na0 = 1.0 + alpha / a;
        let na1 = -2.0 * cos_w0;
        let na2 = 1.0 - alpha / a;

        self.b0 = nb0 / na0;
        self.b1 = nb1 / na0;
        self.b2 = nb2 / na0;
        self.a1 = na1 / na0;
        self.a2 = na2 / na0;
    }

    #[inline(always)]
    fn process_l(&mut self, x: f64) -> f64 {
        let input = if x.is_finite() { x } else { 0.0 };
        let y = self.b0 * input + self.z1_l;
        if !y.is_finite() {
            self.z1_l = 0.0;
            self.z2_l = 0.0;
            return 0.0;
        }
        self.z1_l = self.b1 * input - self.a1 * y + self.z2_l;
        self.z2_l = self.b2 * input - self.a2 * y;
        y
    }

    #[inline(always)]
    fn process_r(&mut self, x: f64) -> f64 {
        let input = if x.is_finite() { x } else { 0.0 };
        let y = self.b0 * input + self.z1_r;
        if !y.is_finite() {
            self.z1_r = 0.0;
            self.z2_r = 0.0;
            return 0.0;
        }
        self.z1_r = self.b1 * input - self.a1 * y + self.z2_r;
        self.z2_r = self.b2 * input - self.a2 * y;
        y
    }

    fn reset(&mut self) {
        self.z1_l = 0.0;
        self.z2_l = 0.0;
        self.z1_r = 0.0;
        self.z2_r = 0.0;
    }
}

pub struct FiveBandEq {
    sample_rate: f64,
    bands: [Biquad; 5],
}

impl FiveBandEq {
    pub fn new(sample_rate: f64) -> Self {
        Self {
            sample_rate,
            bands: [
                Biquad::new(),
                Biquad::new(),
                Biquad::new(),
                Biquad::new(),
                Biquad::new(),
            ],
        }
    }

    pub fn update_gains(&mut self, gains_db: [f32; 5]) {
        for i in 0..5 {
            let raw = if gains_db[i].is_finite() { gains_db[i] } else { 0.0 };
            let db = raw.clamp(-12.0, 12.0) as f64;
            self.bands[i].set_peaking(BAND_FREQS[i], BAND_QS[i], db, self.sample_rate);
        }
    }

    #[inline(always)]
    pub fn process_left(&mut self, sample: f32) -> f32 {
        let mut s = sample as f64;
        for b in &mut self.bands {
            s = b.process_l(s);
        }
        s as f32
    }

    #[inline(always)]
    pub fn process_right(&mut self, sample: f32) -> f32 {
        let mut s = sample as f64;
        for b in &mut self.bands {
            s = b.process_r(s);
        }
        s as f32
    }

    pub fn reset(&mut self) {
        for b in &mut self.bands {
            b.reset();
        }
    }
}

#[derive(Clone)]
struct VoiceSlot {
    active: bool,
    instrument_id: i32,
    synth_mode: bool,
    sample_pos: i32,
    max_samples: i32,
    attack_samples: i32,
    attack_step: f32,
    fade_out_start: i32,
    env: f32,
    decay_mul: f32,
    pitch_env: f32,
    pitch_decay_mul: f32,
    phase1: f32,
    phase2: f32,
    phase_inc1: f32,
    phase_inc2: f32,
    vib_phase: f32,
    base_gain: f32,
    gain_l: f32,
    gain_r: f32,
    noise_state: u32,
    brightness: f32,
    sub_enabled: bool,
    harm_decay_env: f32,
    harm_decay_mul: f32,
}

impl VoiceSlot {
    fn new() -> Self {
        Self {
            active: false,
            instrument_id: 0,
            synth_mode: false,
            sample_pos: 0,
            max_samples: 1,
            attack_samples: 1,
            attack_step: 1.0,
            fade_out_start: 1,
            env: 0.0,
            decay_mul: 0.999,
            pitch_env: 0.0,
            pitch_decay_mul: 0.999,
            phase1: 0.0,
            phase2: 0.0,
            phase_inc1: 0.0,
            phase_inc2: 0.0,
            vib_phase: 0.0,
            base_gain: 0.25,
            gain_l: 0.2,
            gain_r: 0.2,
            noise_state: 0x6D2B_79F5,
            brightness: 1.0,
            sub_enabled: false,
            harm_decay_env: 1.0,
            harm_decay_mul: 0.9995,
        }
    }

    #[inline(always)]
    fn next_noise(&mut self) -> f32 {
        let mut x = self.noise_state;
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        self.noise_state = x;
        (x & 0xFFFF) as f32 * (2.0 / 65535.0) - 1.0
    }

    fn trigger(
        &mut self,
        sample_rate: f32,
        inv_sr: f32,
        instrument_id: i32,
        key: i32,
        frequency: f32,
        pan_l: f32,
        pan_r: f32,
        synth_mode: bool,
        seed: u32,
    ) {
        if key < 0 {
            self.active = false;
            return;
        }
        self.active = true;
        self.instrument_id = instrument_id;
        self.synth_mode = synth_mode;
        self.sample_pos = 0;
        self.phase1 = 0.0;
        self.phase2 = 0.0;
        self.vib_phase = 0.0;
        self.noise_state = if seed == 0 { 0x6D2B_79F5 } else { seed };
        self.harm_decay_env = 1.0;
        self.sub_enabled = false;
        self.pitch_env = 0.0;

        let sr64 = sample_rate as f64;
        let (dur_sec, attack_sec, decay_rate, base_gain) = if !synth_mode {
            match instrument_id {
                1 => {
                    self.phase_inc1 = (frequency * 0.25) * inv_sr;
                    (0.62, 0.005, 5.4, 0.44)
                }
                2 => {
                    self.phase_inc1 = (48.0 * (frequency / 370.0).clamp(0.6, 1.5)) * inv_sr;
                    self.pitch_env = 140.0 * inv_sr;
                    self.pitch_decay_mul = (-28.0 / sr64).exp() as f32;
                    (0.28, 0.002, 13.0, 0.52)
                }
                3 => {
                    self.phase_inc1 = (190.0 * (frequency / 370.0).clamp(0.7, 1.6)) * inv_sr;
                    self.harm_decay_mul = (-14.0 / sr64).exp() as f32;
                    (0.24, 0.001, 22.0, 0.38)
                }
                4 => {
                    self.phase_inc1 = 2800.0 * inv_sr;
                    (0.09, 0.001, 80.0, 0.24)
                }
                5 => {
                    self.phase_inc1 = (frequency * 0.5) * inv_sr;
                    (0.62, 0.004, 5.8, 0.32)
                }
                6 => {
                    self.phase_inc1 = (frequency * 2.0) * inv_sr;
                    (0.80, 0.022, 3.8, 0.24)
                }
                7 => {
                    let f = frequency * 2.0;
                    self.phase_inc1 = f * inv_sr;
                    self.phase_inc2 = (f * 2.756) * inv_sr;
                    self.harm_decay_mul = (-6.0 / sr64).exp() as f32;
                    (0.82, 0.002, 4.5, 0.22)
                }
                8 => {
                    let f = frequency * 4.0;
                    self.phase_inc1 = f * inv_sr;
                    self.phase_inc2 = (f * 2.01) * inv_sr;
                    self.harm_decay_mul = (-8.0 / sr64).exp() as f32;
                    (0.78, 0.002, 4.8, 0.16)
                }
                9 => {
                    self.phase_inc1 = (frequency * 2.0) * inv_sr;
                    self.harm_decay_mul = (-18.0 / sr64).exp() as f32;
                    (0.42, 0.001, 13.5, 0.28)
                }
                10 => {
                    self.phase_inc1 = frequency * inv_sr;
                    self.phase_inc2 = (frequency * 3.98) * inv_sr;
                    self.harm_decay_mul = (-12.0 / sr64).exp() as f32;
                    (0.65, 0.002, 6.2, 0.26)
                }
                11 => {
                    self.phase_inc1 = (frequency * 1.44) * inv_sr;
                    self.phase_inc2 = (frequency * 2.10) * inv_sr;
                    (0.36, 0.002, 12.0, 0.18)
                }
                12 => {
                    self.phase_inc1 = (frequency * 0.25) * inv_sr;
                    (0.72, 0.015, 4.0, 0.32)
                }
                13 => {
                    self.phase_inc1 = frequency * inv_sr;
                    (0.54, 0.002, 6.8, 0.17)
                }
                14 => {
                    self.phase_inc1 = frequency * inv_sr;
                    (0.50, 0.002, 8.2, 0.28)
                }
                15 => {
                    self.phase_inc1 = frequency * inv_sr;
                    self.harm_decay_mul = (-4.5 / sr64).exp() as f32;
                    (0.70, 0.002, 4.8, 0.32)
                }
                16..=19 => {
                    self.phase_inc1 = frequency * inv_sr;
                    self.brightness = match instrument_id {
                        16 => 0.85,
                        17 => 0.72,
                        18 => 0.56,
                        _ => 0.42,
                    };
                    (0.80, 0.020, 3.5, 0.24)
                }
                _ => {
                    // Harp / Piano default
                    self.phase_inc1 = frequency * inv_sr;
                    (0.62, 0.004, 6.2, 0.34)
                }
            }
        } else {
            match instrument_id {
                2 => {
                    self.phase_inc1 = 42.0 * inv_sr;
                    self.pitch_env = 180.0 * inv_sr;
                    self.pitch_decay_mul = (-30.0 / sr64).exp() as f32;
                    (0.30, 0.001, 10.5, 0.54)
                }
                3 => {
                    self.phase_inc1 = 220.0 * inv_sr;
                    self.harm_decay_mul = (-10.0 / sr64).exp() as f32;
                    (0.26, 0.001, 17.0, 0.36)
                }
                4 => {
                    self.phase_inc1 = 4200.0 * inv_sr;
                    (0.09, 0.001, 65.0, 0.22)
                }
                _ => {
                    let oct = match instrument_id {
                        1 | 12 => 0.5,
                        8 => 2.0,
                        _ => 1.0,
                    };
                    let f = (frequency * oct).clamp(32.0, 4800.0);
                    let detune = if instrument_id == 13 { 1.008 } else { 1.0045 };
                    self.phase_inc1 = f * inv_sr;
                    self.phase_inc2 = (f * detune) * inv_sr;
                    self.sub_enabled = f >= 160.0;
                    self.harm_decay_mul = (-3.0 / sr64).exp() as f32;
                    let atk = match instrument_id {
                        6 => 0.028,
                        7 | 8 => 0.004,
                        _ => 0.010,
                    };
                    let dec = match instrument_id {
                        1 | 5 => 3.2,
                        9 | 14 => 5.8,
                        _ => 2.8,
                    };
                    (0.92, atk, dec, 0.24)
                }
            }
        };

        self.max_samples = ((dur_sec * sample_rate) as i32).max(64);
        self.attack_samples = ((attack_sec * sample_rate) as i32).max(1);
        self.attack_step = 1.0 / self.attack_samples as f32;
        self.env = 0.0;
        self.decay_mul = (-(decay_rate as f64) / sr64).exp() as f32;
        self.fade_out_start = ((self.max_samples as f32 * 0.85) as i32).max(1);
        self.base_gain = base_gain;
        self.gain_l = pan_l * base_gain;
        self.gain_r = pan_r * base_gain;
    }

    #[inline(always)]
    fn render_sample(&mut self, table: &SinTable, inv_sr: f32) -> f32 {
        if !self.active {
            return 0.0;
        }
        if self.sample_pos >= self.max_samples {
            self.active = false;
            return 0.0;
        }

        if self.sample_pos < self.attack_samples {
            self.env = (self.env + self.attack_step).min(1.0);
        } else {
            self.env *= self.decay_mul;
        }

        let mut out_env = self.env;
        if self.sample_pos >= self.fade_out_start {
            let denom = (self.max_samples - self.fade_out_start).max(1) as f32;
            out_env *= (self.max_samples - self.sample_pos) as f32 / denom;
        }

        self.sample_pos += 1;
        self.harm_decay_env *= self.harm_decay_mul;

        let raw = if !self.synth_mode {
            self.render_mc(table, inv_sr)
        } else {
            self.render_synth(table, inv_sr)
        };

        if self.sample_pos > self.attack_samples && self.env < 0.002 {
            self.active = false;
        }
        raw * out_env
    }

    #[inline(always)]
    fn render_mc(&mut self, table: &SinTable, inv_sr: f32) -> f32 {
        let p1 = self.phase1;
        match self.instrument_id {
            1 => {
                self.phase1 = p1 + self.phase_inc1;
                table.lookup(p1) * 0.78 + table.lookup(p1 * 2.0) * 0.22 + table.lookup(p1 * 3.0) * 0.08
            }
            2 => {
                self.phase1 = p1 + self.phase_inc1 + self.pitch_env;
                self.pitch_env *= self.pitch_decay_mul;
                let pe = self.pitch_env;
                table.lookup(p1) + self.next_noise() * 0.16 * pe * 200.0
            }
            3 => {
                self.phase1 = p1 + self.phase_inc1;
                self.next_noise() * 0.72 + table.lookup(p1) * 0.34 * self.harm_decay_env
            }
            4 => {
                self.phase1 = p1 + self.phase_inc1;
                self.next_noise() * 0.75 + table.lookup(p1) * 0.25
            }
            5 => {
                self.phase1 = p1 + self.phase_inc1;
                table.lookup(p1) * 0.58 + table.lookup(p1 * 2.0) * 0.26 + table.lookup(p1 * 3.0) * 0.12
            }
            6 => {
                self.vib_phase += 5.2 * inv_sr;
                self.phase1 = p1 + self.phase_inc1 * (1.0 + table.lookup(self.vib_phase) * 0.004);
                table.lookup(p1) * 0.86 + table.lookup(p1 * 2.0) * 0.11 + self.next_noise() * 0.03
            }
            7 => {
                let p2 = self.phase2;
                self.phase1 = p1 + self.phase_inc1;
                self.phase2 = p2 + self.phase_inc2;
                table.lookup(p1) * 0.68 + table.lookup(p2) * 0.26 * self.harm_decay_env
            }
            8 => {
                let p2 = self.phase2;
                self.phase1 = p1 + self.phase_inc1;
                self.phase2 = p2 + self.phase_inc2;
                table.lookup(p1) * 0.72 + table.lookup(p2) * 0.28 * self.harm_decay_env
            }
            9 => {
                self.phase1 = p1 + self.phase_inc1;
                table.lookup(p1) * 0.76 + table.lookup(p1 * 3.0) * 0.24 * self.harm_decay_env
            }
            10 => {
                let p2 = self.phase2;
                self.phase1 = p1 + self.phase_inc1;
                self.phase2 = p2 + self.phase_inc2;
                table.lookup(p1) * 0.70 + table.lookup(p1 * 2.0) * 0.22 + table.lookup(p2) * 0.10 * self.harm_decay_env
            }
            11 => {
                let p2 = self.phase2;
                self.phase1 = p1 + self.phase_inc1;
                self.phase2 = p2 + self.phase_inc2;
                let sq1 = if table.lookup(p1) >= 0.0 { 0.45 } else { -0.45 };
                let sq2 = if table.lookup(p2) >= 0.0 { 0.30 } else { -0.30 };
                sq1 + sq2
            }
            12 => {
                self.vib_phase += 7.0 * inv_sr;
                self.phase1 = p1 + self.phase_inc1;
                let m = 0.5 + 0.5 * table.lookup(self.vib_phase);
                table.lookup(p1) * 0.65 + table.lookup(p1 * 2.0) * 0.28 * m + table.lookup(p1 * 3.0) * 0.12
            }
            13 => {
                self.phase1 = p1 + self.phase_inc1;
                let sq = if table.lookup(p1) >= 0.0 { 0.55 } else { -0.55 };
                let frac = p1 - p1.trunc();
                let tri = if frac < 0.5 { frac * 4.0 - 1.0 } else { 3.0 - frac * 4.0 };
                sq * 0.65 + tri * 0.35
            }
            14 => {
                self.phase1 = p1 + self.phase_inc1;
                table.lookup(p1) * 0.52
                    + table.lookup(p1 * 2.0) * 0.28
                    + table.lookup(p1 * 3.0) * 0.18
                    + table.lookup(p1 * 4.0) * 0.08
            }
            15 => {
                self.phase1 = p1 + self.phase_inc1;
                let hd = self.harm_decay_env;
                table.lookup(p1) * 0.68
                    + table.lookup(p1 * 2.0) * 0.26 * hd
                    + table.lookup(p1 * 4.0) * 0.10 * hd * hd
            }
            16..=19 => {
                self.phase1 = p1 + self.phase_inc1;
                let b = self.brightness;
                let b2 = b * b;
                table.lookup(p1) * 0.52
                    + table.lookup(p1 * 2.0) * (0.28 * b)
                    + table.lookup(p1 * 3.0) * (0.18 * b2)
                    + table.lookup(p1 * 4.0) * (0.12 * b2 * b)
            }
            _ => {
                self.phase1 = p1 + self.phase_inc1;
                table.lookup(p1) * 0.72 + table.lookup(p1 * 2.0) * 0.22 + table.lookup(p1 * 3.0) * 0.07
            }
        }
    }

    #[inline(always)]
    fn render_synth(&mut self, table: &SinTable, inv_sr: f32) -> f32 {
        let p1 = self.phase1;
        match self.instrument_id {
            2 => {
                self.phase1 = p1 + self.phase_inc1 + self.pitch_env;
                self.pitch_env *= self.pitch_decay_mul;
                table.lookup(p1)
            }
            3 => {
                self.phase1 = p1 + self.phase_inc1;
                self.next_noise() * 0.74 + table.lookup(p1) * 0.35 * self.harm_decay_env
            }
            4 => {
                self.phase1 = p1 + self.phase_inc1;
                self.next_noise() * 0.68 + table.lookup(p1) * 0.28
            }
            _ => {
                let p2 = self.phase2;
                self.vib_phase += 4.8 * inv_sr;
                let vib = 1.0 + table.lookup(self.vib_phase) * 0.0022;
                self.phase1 = p1 + self.phase_inc1 * vib;
                self.phase2 = p2 + self.phase_inc2 * vib;
                let osc1 = table.lookup(p1) * 0.46
                    + table.lookup(p1 * 2.0) * 0.20
                    + table.lookup(p1 * 3.0) * 0.09 * self.harm_decay_env;
                let osc2 = table.lookup(p2) * 0.34 + table.lookup(p2 * 2.0) * 0.14;
                let sub = if self.sub_enabled {
                    table.lookup(p1 * 0.5) * 0.16
                } else {
                    0.0
                };
                osc1 + osc2 + sub
            }
        }
    }
}

/// Zero-allocation native smoother for Bars, Wave, Blocks, and Pulse visualizers.
/// Runs inside Rust so UI polling never stalls or distorts the real-time audio thread.
pub struct VisualizerState {
    bar_energy: [f32; 24],
    smooth_bars: [f32; 24],
    smooth_blocks: [f32; 8],
    smooth_wave: [f32; 48],
    wave_cursor: usize,
    smooth_pulse: f32,
    peak_energy: f32,
    shimmer_phase: f32,
}

impl VisualizerState {
    pub fn new() -> Self {
        Self {
            bar_energy: [0.0; 24],
            smooth_bars: [0.06; 24],
            smooth_blocks: [0.06; 8],
            smooth_wave: [0.0; 48],
            wave_cursor: 0,
            smooth_pulse: 0.0,
            peak_energy: 0.0,
            shimmer_phase: 0.0,
        }
    }

    pub fn reset(&mut self) {
        self.bar_energy = [0.0; 24];
        self.smooth_bars = [0.06; 24];
        self.smooth_blocks = [0.06; 8];
        self.smooth_wave = [0.0; 48];
        self.wave_cursor = 0;
        self.smooth_pulse = 0.0;
        self.peak_energy = 0.0;
    }

    #[inline(always)]
    pub fn inject_note(&mut self, key: i32, velocity_norm: f32) {
        let clamped_key = key.clamp(15, 75);
        let band_idx = (((clamped_key - 15) * 23) / 60).clamp(0, 23) as usize;
        let e = self.bar_energy[band_idx] + 0.56 * velocity_norm;
        self.bar_energy[band_idx] = if e > 1.0 { 1.0 } else { e };
    }

    /// Smooths bars, blocks, and pulse with asymmetric attack/release curves.
    pub fn step_and_snapshot(
        &mut self,
        table: &SinTable,
        out_bars: &mut [f32],
        out_wave: &mut [f32],
        out_blocks: &mut [f32],
        out_meta: &mut [f32],
    ) {
        self.shimmer_phase += 0.022;
        if self.shimmer_phase >= 1.0 {
            self.shimmer_phase -= 1.0;
        }
        let peak = self.peak_energy;
        let mut bar_sum = 0.0f32;

        for b in 0..24 {
            let shimmer = peak * (0.36 + 0.64 * table.lookup(self.shimmer_phase + b as f32 * 0.031).abs());
            let target = self.bar_energy[b].max(shimmer).clamp(0.05, 1.0);
            let cur = self.smooth_bars[b];
            // Fast silky attack, gentle exponential falloff (zero brutal jumping!)
            let coeff = if target > cur { 0.42 } else { 0.14 };
            let next = (cur + (target - cur) * coeff).clamp(0.05, 1.0);
            self.smooth_bars[b] = next;
            self.bar_energy[b] *= 0.45;
            bar_sum += next;
            if b < out_bars.len() {
                out_bars[b] = next;
            }
        }

        // Smooth 8 block columns derived from 3 adjacent frequency bars each
        for c in 0..8 {
            let i = c * 3;
            let blk_target = (self.smooth_bars[i] + self.smooth_bars[i + 1] + self.smooth_bars[i + 2]) * (1.0 / 3.0);
            let cur = self.smooth_blocks[c];
            let coeff = if blk_target > cur { 0.45 } else { 0.16 };
            let next = (cur + (blk_target - cur) * coeff).clamp(0.05, 1.0);
            self.smooth_blocks[c] = next;
            if c < out_blocks.len() {
                out_blocks[c] = next;
            }
        }

        // Silky radial pulse envelope
        let pulse_target = (peak * 0.72 + (bar_sum / 24.0) * 0.52).clamp(0.0, 1.0);
        let p_coeff = if pulse_target > self.smooth_pulse { 0.48 } else { 0.13 };
        self.smooth_pulse = (self.smooth_pulse + (pulse_target - self.smooth_pulse) * p_coeff).clamp(0.0, 1.0);
        self.peak_energy *= 0.72;

        let wave_len = out_wave.len().min(48);
        out_wave[..wave_len].copy_from_slice(&self.smooth_wave[..wave_len]);
        if out_meta.len() >= 2 {
            out_meta[0] = self.smooth_pulse;
            out_meta[1] = peak.clamp(0.0, 1.0);
        }
    }
}

pub struct DspEngine {
    sample_rate: f32,
    inv_sr: f32,
    sin_table: SinTable,
    voices: Vec<VoiceSlot>,
    highest_active: usize,
    eq: FiveBandEq,
    dc_blocker: DcBlocker,
    vis: VisualizerState,
}

impl DspEngine {
    pub fn new(sample_rate: i32, max_voices: i32) -> Self {
        let sr = sample_rate.max(8000) as f32;
        let voice_count = max_voices.clamp(8, 128) as usize;
        Self {
            sample_rate: sr,
            inv_sr: 1.0 / sr,
            sin_table: SinTable::new(),
            voices: (0..voice_count).map(|_| VoiceSlot::new()).collect(),
            highest_active: 0,
            eq: FiveBandEq::new(sr as f64),
            dc_blocker: DcBlocker::new(sr),
            vis: VisualizerState::new(),
        }
    }

    pub fn reset(&mut self) {
        for v in &mut self.voices {
            v.active = false;
        }
        self.highest_active = 0;
        self.eq.reset();
        self.dc_blocker.reset();
        self.vis.reset();
    }

    pub fn update_eq(&mut self, gains_db: [f32; 5]) {
        self.eq.update_gains(gains_db);
    }

    #[allow(clippy::too_many_arguments)]
    pub fn trigger_note(
        &mut self,
        instrument_id: i32,
        key: i32,
        frequency: f32,
        pan_l: f32,
        pan_r: f32,
        synth_mode: bool,
        seed: u32,
    ) {
        let mut chosen = 0usize;
        let mut lowest_score = f32::MAX;
        let mut found_free = false;
        for (i, slot) in self.voices.iter().enumerate() {
            if !slot.active {
                chosen = i;
                found_free = true;
                break;
            }
            let score = slot.env * slot.base_gain;
            if score < lowest_score {
                lowest_score = score;
                chosen = i;
            }
        }
        let safe_freq = if frequency.is_finite() { frequency.clamp(20.0, 16000.0) } else { 370.0 };
        let safe_pan_l = if pan_l.is_finite() { pan_l.clamp(0.0, 2.0) } else { 0.0 };
        let safe_pan_r = if pan_r.is_finite() { pan_r.clamp(0.0, 2.0) } else { 0.0 };
        if found_free || chosen < self.voices.len() {
            if chosen > self.highest_active {
                self.highest_active = chosen;
            }
            self.voices[chosen].trigger(
                self.sample_rate,
                self.inv_sr,
                instrument_id,
                key,
                safe_freq,
                safe_pan_l,
                safe_pan_r,
                synth_mode,
                seed,
            );
            let vel_norm = (safe_pan_l + safe_pan_r).clamp(0.0, 1.5) * 0.66;
            self.vis.inject_note(key, vel_norm);
        }
    }

    pub fn render_stereo_i16(
        &mut self,
        out_buf: &mut [i16],
        frames: usize,
        eq_enabled: bool,
        duck_gain: f32,
    ) -> i32 {
        let max_frames = (out_buf.len() / 2).min(frames);
        let safe_duck = if duck_gain.is_finite() { duck_gain.clamp(0.0, 1.0) } else { 1.0 };
        let gain_scale = 0.88 * safe_duck;
        let mut alive = 0i32;
        let mut chunk_peak = 0.0f32;
        let wave_step = (max_frames / 48).max(1);

        for frame in 0..max_frames {
            let mut sum_l = 0.0f32;
            let mut sum_r = 0.0f32;
            let mut frame_alive = 0i32;
            let mut new_max = 0usize;
            let scan_end = self.highest_active.min(self.voices.len().saturating_sub(1));

            for i in 0..=scan_end {
                let slot = &mut self.voices[i];
                if slot.active {
                    let s = slot.render_sample(&self.sin_table, self.inv_sr);
                    sum_l += s * slot.gain_l;
                    sum_r += s * slot.gain_r;
                    if slot.active {
                        frame_alive += 1;
                        new_max = i;
                    }
                }
            }
            self.highest_active = new_max;
            alive = frame_alive;

            let mut out_l = self.dc_blocker.process_l(sum_l * gain_scale);
            let mut out_r = self.dc_blocker.process_r(sum_r * gain_scale);

            if eq_enabled {
                out_l = self.eq.process_left(out_l);
                out_r = self.eq.process_right(out_r);
            }

            // Final TWS-safe monotonic limiter (-1.5 dBFS ceiling prevents BT SBC/AAC clipping)
            out_l = soft_limit(out_l);
            out_r = soft_limit(out_r);

            let mono = (out_l + out_r) * 0.5;
            let am = mono.abs();
            if am > chunk_peak {
                chunk_peak = am;
            }
            if frame % wave_step == 0 {
                let w_idx = if max_frames < 48 {
                    let idx = self.vis.wave_cursor;
                    self.vis.wave_cursor = (self.vis.wave_cursor + 1) % 48;
                    idx
                } else {
                    frame / wave_step
                };
                if w_idx < 48 {
                    let prev = self.vis.smooth_wave[w_idx];
                    self.vis.smooth_wave[w_idx] = prev * 0.55 + mono * 0.45;
                }
            }

            let idx = frame * 2;
            out_buf[idx] = (out_l * 32767.0).clamp(-32768.0, 32767.0) as i16;
            out_buf[idx + 1] = (out_r * 32767.0).clamp(-32768.0, 32767.0) as i16;
        }
        if chunk_peak > self.vis.peak_energy {
            self.vis.peak_energy = chunk_peak;
        }
        alive
    }

    pub fn read_visualizer_frame(
        &mut self,
        out_bars: &mut [f32],
        out_wave: &mut [f32],
        out_blocks: &mut [f32],
        out_meta: &mut [f32],
    ) {
        self.vis.step_and_snapshot(&self.sin_table, out_bars, out_wave, out_blocks, out_meta);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn soft_limit_is_tws_safe_and_handles_non_finite() {
        assert_eq!(soft_limit(f32::NAN), 0.0);
        assert_eq!(soft_limit(f32::INFINITY), 0.0);
        assert_eq!(soft_limit(0.4), 0.4);
        assert!(soft_limit(10.0) < 0.84);
        assert!(soft_limit(-10.0) > -0.84);
        assert!(soft_limit(0.7) > soft_limit(0.56));
    }

    #[test]
    fn engine_renders_finite_bounded_audio_with_eq_and_48khz() {
        let mut engine = DspEngine::new(48000, 64);
        engine.update_eq([f32::NAN, 6.0, 0.0, 3.0, 12.0]);
        for k in 30..46 {
            engine.trigger_note(0, k, 440.0, 0.8, 0.8, false, k as u32);
        }
        let mut pcm = vec![0i16; 1024 * 2];
        let alive = engine.render_stereo_i16(&mut pcm, 1024, true, 1.0);
        assert!(alive > 0);
        let max_sample = pcm.iter().map(|s| s.unsigned_abs()).max().unwrap_or(0);
        assert!(max_sample > 0);
        assert!(max_sample <= 27550, "sample exceeded -1.5 dBFS ceiling: {max_sample}");

        let mut bars = [0.0f32; 24];
        let mut wave = [0.0f32; 48];
        let mut blocks = [0.0f32; 8];
        let mut meta = [0.0f32; 2];
        engine.read_visualizer_frame(&mut bars, &mut wave, &mut blocks, &mut meta);
        assert!(meta[0].is_finite() && meta[1].is_finite());
    }

    #[test]
    fn dc_blocker_attenuates_constant_offset() {
        let mut dc = DcBlocker::new(48000.0);
        let mut out = 0.0f32;
        for _ in 0..4000 {
            out = dc.process_l(0.5);
        }
        assert!(out.abs() < 0.01, "expected DC offset to decay near 0, got {out}");
    }
}
