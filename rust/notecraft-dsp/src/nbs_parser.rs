//! Native Rust binary parser for Minecraft Note Block Studio (.nbs) files (v0–v6).
//!
//! Offloads heavy binary decoding and heuristic fallback recovery out of Kotlin/GC
//! and emits a compact, zero-overhead binary packet back to the JVM layer:
//!   header:
//!     magic:      [u8; 4] = b"NBS2" (backwards-compatible superset of NBSR)
//!     nbs_ver:    u8
//!     vanilla_ic: u8
//!     time_sig:   u8
//!     flags:      u8  (bit 0: loop_enabled, bit 1: used_fallback_repair)
//!     max_loop:   u8
//!     reserved:   [u8; 3]
//!     tempo_x100: u32 (LE)
//!     length_tik: u32 (LE)
//!     layer_cnt:  u32 (LE)
//!     loop_start: u32 (LE)
//!     note_cnt:   u32 (LE)
//!     str_len x5: u32 (LE) + UTF-8 bytes for (title, author, orig_author, desc, repair_log)
//!     notes[note_cnt]:
//!       tick: u32 (LE), layer: u16 (LE), inst: u8, key: u8, vel: u8, pan: u8, pitch: i16 (LE)  (12 bytes each)
//!     layers[layer_out_cnt]:
//!       u32 count (LE), then for each: locked: u8, vol: u8, stereo: u8, name_len: u16 (LE), name bytes
//!     custom_instruments[custom_cnt]:
//!       u32 count (LE), then for each: key: u8, press_key: u8, name_len: u16 (LE) + name, file_len: u16 (LE) + file

pub const MAX_NBS_BYTES: usize = 16 * 1024 * 1024;

struct Cursor<'a> {
    data: &'a [u8],
    pos: usize,
}

impl<'a> Cursor<'a> {
    fn new(data: &'a [u8]) -> Self {
        Self { data, pos: 0 }
    }

    #[inline(always)]
    fn remaining(&self) -> usize {
        self.data.len().saturating_sub(self.pos)
    }

    #[inline(always)]
    fn u8(&mut self) -> u8 {
        if self.remaining() < 1 {
            return 0;
        }
        let v = self.data[self.pos];
        self.pos += 1;
        v
    }

    #[inline(always)]
    fn u16(&mut self) -> u16 {
        if self.remaining() < 2 {
            return 0;
        }
        let v = u16::from_le_bytes([self.data[self.pos], self.data[self.pos + 1]]);
        self.pos += 2;
        v
    }

    #[inline(always)]
    fn i16(&mut self) -> i16 {
        if self.remaining() < 2 {
            return 0;
        }
        let v = i16::from_le_bytes([self.data[self.pos], self.data[self.pos + 1]]);
        self.pos += 2;
        v
    }

    #[inline(always)]
    fn peek_i32(&self) -> i32 {
        if self.remaining() < 4 {
            return -1;
        }
        i32::from_le_bytes([
            self.data[self.pos],
            self.data[self.pos + 1],
            self.data[self.pos + 2],
            self.data[self.pos + 3],
        ])
    }

    fn skip_safe(&mut self, n: usize) {
        self.pos = (self.pos + n).min(self.data.len());
    }

    fn read_str_exact(&mut self, len: usize) -> String {
        if self.remaining() < 4 + len {
            return String::new();
        }
        self.pos += 4;
        if len == 0 {
            return String::new();
        }
        let slice = &self.data[self.pos..self.pos + len];
        self.pos += len;
        String::from_utf8_lossy(slice)
            .replace('\0', "")
            .trim()
            .to_string()
    }

    fn safe_nbs_str(&mut self, log: &mut Vec<String>, field: &str, used_fallback: &mut bool) -> String {
        if self.remaining() < 4 {
            *used_fallback = true;
            log.push(format!("EOF before reading {field}."));
            return String::new();
        }
        let len = self.peek_i32();
        if len < 0 || len > 4096 || self.remaining() < 4 + (len as usize) {
            *used_fallback = true;
            log.push(format!("Invalid string length ({len}) in {field}; skipped safely."));
            return String::new();
        }
        self.read_str_exact(len as usize)
    }
}

struct ParsedNote {
    tick: u32,
    layer: u16,
    inst: u8,
    key: u8,
    vel: u8,
    pan: u8,
    pitch: i16,
}

struct ParsedLayer {
    locked: u8,
    vol: u8,
    stereo: u8,
    name: String,
}

struct ParsedCustomInstrument {
    name: String,
    sound_file: String,
    key: u8,
    press_key: bool,
}

struct ParsedNbs {
    nbs_version: u8,
    vanilla_instruments: u8,
    time_sig: u8,
    loop_enabled: bool,
    max_loop_count: u8,
    loop_start_tick: u32,
    tempo_x100: u32,
    length_ticks: u32,
    layer_count: u32,
    title: String,
    author: String,
    original_author: String,
    description: String,
    used_fallback: bool,
    repair_log: Vec<String>,
    notes: Vec<ParsedNote>,
    layers: Vec<ParsedLayer>,
    custom_instruments: Vec<ParsedCustomInstrument>,
}

fn parse_core(bytes: &[u8]) -> Option<ParsedNbs> {
    if bytes.len() < 6 || bytes.len() > MAX_NBS_BYTES {
        return None;
    }
    let mut cur = Cursor::new(bytes);
    let mut log = Vec::new();
    let mut used_fallback = false;

    let first_short = cur.u16();
    let is_open_nbs = first_short == 0;
    let (nbs_version, vanilla_instruments, mut song_length): (u8, u8, u32) = if is_open_nbs {
        let ver = cur.u8();
        let raw_ic = cur.u8();
        let ic = if (1..=64).contains(&raw_ic) { raw_ic } else { 16 };
        if ver > 6 {
            used_fallback = true;
            log.push(format!("Future OpenNBS v{ver} decoded in Rust with v5/v6 fallback."));
        }
        let len = if ver >= 3 { cur.u16() as u32 } else { 0 };
        (ver, ic, len)
    } else {
        (0, 16, first_short as u32)
    };

    let song_height = cur.u16() as u32;
    let title = cur.safe_nbs_str(&mut log, "songName", &mut used_fallback);
    let author = cur.safe_nbs_str(&mut log, "songAuthor", &mut used_fallback);
    let original_author = cur.safe_nbs_str(&mut log, "originalAuthor", &mut used_fallback);
    let description = cur.safe_nbs_str(&mut log, "description", &mut used_fallback);

    let raw_tempo = if cur.remaining() >= 2 { cur.u16() as u32 } else { 1000 };
    let tempo_x100 = if (25..=10000).contains(&raw_tempo) {
        raw_tempo
    } else if (1..=24).contains(&raw_tempo) {
        used_fallback = true;
        log.push(format!("Unusual tempo value ({raw_tempo}); normalized to 10.0 TPS."));
        1000
    } else {
        used_fallback = true;
        log.push(format!("Out-of-range tempo ({raw_tempo}); fell back to 10.0 TPS."));
        1000
    };

    cur.skip_safe(2); // auto-save + duration
    let raw_ts = if cur.remaining() >= 1 { cur.u8() } else { 4 };
    let time_sig = if (2..=8).contains(&raw_ts) { raw_ts } else { 4 };
    cur.skip_safe(20); // stats
    let _ = cur.safe_nbs_str(&mut log, "midiFileName", &mut used_fallback);

    let mut loop_enabled = false;
    let mut max_loop_count = 0u8;
    let mut loop_start_tick = 0u32;
    if is_open_nbs && nbs_version >= 4 && cur.remaining() >= 4 {
        loop_enabled = cur.u8() != 0;
        max_loop_count = cur.u8();
        loop_start_tick = cur.u16() as u32;
    }

    let mut notes = Vec::with_capacity(1024);
    let mut current_tick: i64 = -1;
    let mut max_tick: u32 = 0;
    let mut max_layer: u32 = 0;
    const MAX_SAFE_NOTES: usize = 120_000;

    while cur.remaining() >= 2 && notes.len() < MAX_SAFE_NOTES {
        let tick_jump = cur.u16();
        if tick_jump == 0 {
            break;
        }
        current_tick = (current_tick + tick_jump as i64).max(0);
        let tick_u32 = current_tick.min(u32::MAX as i64) as u32;

        let mut current_layer: i32 = -1;
        while cur.remaining() >= 2 && notes.len() < MAX_SAFE_NOTES {
            let layer_jump = cur.u16();
            if layer_jump == 0 {
                break;
            }
            current_layer = (current_layer + layer_jump as i32).max(0);
            if cur.remaining() < 2 {
                used_fallback = true;
                log.push(format!("Truncated note at tick {tick_u32}; salvaged prior notes."));
                break;
            }
            let inst_raw = cur.u8();
            let key = cur.u8().min(87);
            let mut vel = 100u8;
            let mut pan = 100u8;
            let mut pitch = 0i16;

            if is_open_nbs && nbs_version >= 4 {
                if cur.remaining() >= 4 {
                    vel = cur.u8().min(100);
                    pan = cur.u8().min(200);
                    pitch = cur.i16().clamp(-2400, 2400);
                } else {
                    used_fallback = true;
                    break;
                }
            }

            let inst = if inst_raw < vanilla_instruments {
                inst_raw.min(19)
            } else {
                inst_raw % 16
            };
            let layer_u16 = current_layer.min(u16::MAX as i32) as u16;

            notes.push(ParsedNote {
                tick: tick_u32,
                layer: layer_u16,
                inst,
                key,
                vel,
                pan,
                pitch,
            });
            if tick_u32 > max_tick {
                max_tick = tick_u32;
            }
            if (current_layer as u32) > max_layer {
                max_layer = current_layer as u32;
            }
        }
    }

    if song_length == 0 || max_tick > song_length {
        if max_tick > 0 {
            song_length = max_tick;
            if nbs_version >= 3 {
                used_fallback = true;
                log.push(format!("Recalculated song length from parsed notes ({song_length} ticks)."));
            }
        }
    }

    let mut layers = Vec::new();
    let target_layers = song_height.max(max_layer + 1).min(256) as usize;
    for i in 0..target_layers {
        if cur.remaining() < 4 {
            break;
        }
        let name_len = cur.peek_i32();
        if name_len < 0 || name_len > 256 || cur.remaining() < 4 + (name_len as usize) {
            used_fallback = true;
            log.push(format!("Layer metadata ended early at layer {i}; using remaining notes cleanly."));
            break;
        }
        let raw_name = cur.read_str_exact(name_len as usize);
        let name = if raw_name.is_empty() {
            format!("Layer {}", i + 1)
        } else {
            raw_name
        };
        let locked = if is_open_nbs && nbs_version >= 4 && cur.remaining() >= 1 {
            u8::from(cur.u8() != 0)
        } else {
            0
        };
        let vol = if cur.remaining() >= 1 { cur.u8().min(100) } else { 100 };
        let stereo = if is_open_nbs && nbs_version >= 2 && cur.remaining() >= 1 {
            cur.u8().min(200)
        } else {
            100
        };
        layers.push(ParsedLayer { locked, vol, stereo, name });
    }

    let mut custom_instruments = Vec::new();
    if cur.remaining() >= 1 {
        let custom_count = cur.u8() as usize;
        if (1..=240).contains(&custom_count) {
            for _ in 0..custom_count {
                if cur.remaining() < 8 {
                    break;
                }
                let inst_name_len = cur.peek_i32();
                if inst_name_len < 0 || inst_name_len > 256 || cur.remaining() < 4 + (inst_name_len as usize) {
                    break;
                }
                let inst_name = cur.read_str_exact(inst_name_len as usize);
                if cur.remaining() < 4 {
                    break;
                }
                let file_len = cur.peek_i32();
                if file_len < 0 || file_len > 512 || cur.remaining() < 4 + (file_len as usize) {
                    break;
                }
                let sound_file = cur.read_str_exact(file_len as usize);
                let key = if cur.remaining() >= 1 { cur.u8().min(87) } else { 45 };
                let press_key = cur.remaining() >= 1 && cur.u8() != 0;
                custom_instruments.push(ParsedCustomInstrument {
                    name: inst_name,
                    sound_file,
                    key,
                    press_key,
                });
            }
            if !custom_instruments.is_empty() {
                log.push(format!(
                    "Detected {} custom instrument definitions (mapped to built-in fallback synth).",
                    custom_instruments.len()
                ));
            }
        }
    }

    Some(ParsedNbs {
        nbs_version,
        vanilla_instruments,
        time_sig,
        loop_enabled,
        max_loop_count,
        loop_start_tick,
        tempo_x100,
        length_ticks: song_length.max(max_tick),
        layer_count: song_height.max(max_layer + 1),
        title,
        author,
        original_author,
        description,
        used_fallback,
        repair_log: log,
        notes,
        layers,
        custom_instruments,
    })
}

fn score(parsed: &ParsedNbs) -> usize {
    if parsed.notes.is_empty() {
        return 0;
    }
    let valid = parsed
        .notes
        .iter()
        .filter(|n| (15..=75).contains(&n.key) && n.inst <= 19)
        .count();
    valid
}

fn write_str(out: &mut Vec<u8>, s: &str) {
    let b = s.as_bytes();
    let len = b.len().min(65535) as u32;
    out.extend_from_slice(&len.to_le_bytes());
    out.extend_from_slice(&b[..len as usize]);
}

/// Parses `.nbs` bytes in Rust (with multi-version fallback) and returns packed `NBS2` binary.
pub fn parse_nbs_to_packet(bytes: &[u8]) -> Option<Vec<u8>> {
    if bytes.len() < 6 || bytes.len() > MAX_NBS_BYTES {
        return None;
    }
    let mut best = parse_core(bytes);
    if best.as_ref().map(|p| p.notes.is_empty()).unwrap_or(true) {
        let mut patched = bytes.to_vec();
        let mut best_score = 0usize;
        for ver in [5u8, 4, 3, 2, 1, 0, 6] {
            let candidate_slice: Vec<u8> = if ver == 0 {
                // Classic v0 header layout uses original bytes without OpenNBS 0x0000 marker
                bytes.to_vec()
            } else {
                patched[0] = 0;
                patched[1] = 0;
                patched[2] = ver;
                patched.clone()
            };
            if let Some(mut candidate) = parse_core(&candidate_slice) {
                let s = score(&candidate);
                if s > best_score {
                    best_score = s;
                    candidate.used_fallback = true;
                    candidate.repair_log.push(if ver == 0 {
                        "Rust Classic NBS v0 recovery decoder.".to_string()
                    } else {
                        format!("Rust forced OpenNBS v{ver} recovery decoder.")
                    });
                    best = Some(candidate);
                }
            }
        }
    }

    let parsed = best?;
    if parsed.notes.is_empty() && parsed.length_ticks == 0 {
        return None;
    }

    let mut out = Vec::with_capacity(
        64 + parsed.notes.len() * 12
            + parsed.layers.len() * 16
            + parsed.custom_instruments.len() * 24,
    );
    out.extend_from_slice(b"NBS2");
    out.push(parsed.nbs_version);
    out.push(parsed.vanilla_instruments);
    out.push(parsed.time_sig);
    let flags = u8::from(parsed.loop_enabled) | (u8::from(parsed.used_fallback) << 1);
    out.push(flags);
    out.push(parsed.max_loop_count);
    out.extend_from_slice(&[0u8; 3]);
    out.extend_from_slice(&parsed.tempo_x100.to_le_bytes());
    out.extend_from_slice(&parsed.length_ticks.to_le_bytes());
    out.extend_from_slice(&parsed.layer_count.to_le_bytes());
    out.extend_from_slice(&parsed.loop_start_tick.to_le_bytes());
    out.extend_from_slice(&(parsed.notes.len() as u32).to_le_bytes());

    write_str(&mut out, &parsed.title);
    write_str(&mut out, &parsed.author);
    write_str(&mut out, &parsed.original_author);
    write_str(&mut out, &parsed.description);
    write_str(&mut out, &parsed.repair_log.join("\n"));

    for n in &parsed.notes {
        out.extend_from_slice(&n.tick.to_le_bytes());
        out.extend_from_slice(&n.layer.to_le_bytes());
        out.push(n.inst);
        out.push(n.key);
        out.push(n.vel);
        out.push(n.pan);
        out.extend_from_slice(&n.pitch.to_le_bytes());
    }

    out.extend_from_slice(&(parsed.layers.len() as u32).to_le_bytes());
    for l in &parsed.layers {
        out.push(l.locked);
        out.push(l.vol);
        out.push(l.stereo);
        let nb = l.name.as_bytes();
        let nlen = nb.len().min(512) as u16;
        out.extend_from_slice(&nlen.to_le_bytes());
        out.extend_from_slice(&nb[..nlen as usize]);
    }

    out.extend_from_slice(&(parsed.custom_instruments.len() as u32).to_le_bytes());
    for ci in &parsed.custom_instruments {
        out.push(ci.key);
        out.push(u8::from(ci.press_key));
        let nb = ci.name.as_bytes();
        let nlen = nb.len().min(256) as u16;
        out.extend_from_slice(&nlen.to_le_bytes());
        out.extend_from_slice(&nb[..nlen as usize]);
        let fb = ci.sound_file.as_bytes();
        let flen = fb.len().min(512) as u16;
        out.extend_from_slice(&flen.to_le_bytes());
        out.extend_from_slice(&fb[..flen as usize]);
    }
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn push_nbs_str(out: &mut Vec<u8>, s: &str) {
        out.extend_from_slice(&(s.len() as u32).to_le_bytes());
        out.extend_from_slice(s.as_bytes());
    }

    #[test]
    fn parses_open_nbs_v5_with_empty_strings_and_custom_instrument() {
        let mut raw = Vec::new();
        raw.extend_from_slice(&0u16.to_le_bytes()); // OpenNBS marker
        raw.push(5); // version
        raw.push(16); // vanilla instruments
        raw.extend_from_slice(&12u16.to_le_bytes()); // song length
        raw.extend_from_slice(&1u16.to_le_bytes()); // height
        push_nbs_str(&mut raw, "Test Song");
        push_nbs_str(&mut raw, ""); // empty author must advance 4 bytes!
        push_nbs_str(&mut raw, "");
        push_nbs_str(&mut raw, "Desc");
        raw.extend_from_slice(&1000u16.to_le_bytes()); // 10.0 TPS
        raw.extend_from_slice(&[0, 0, 4]); // autosave + ts
        raw.extend_from_slice(&[0u8; 20]); // stats
        push_nbs_str(&mut raw, ""); // empty midi name
        raw.extend_from_slice(&[1, 2]); // loop on, 2 loops
        raw.extend_from_slice(&4u16.to_le_bytes()); // loop start

        // Note at tick 0, layer 0
        raw.extend_from_slice(&1u16.to_le_bytes()); // tick jump
        raw.extend_from_slice(&1u16.to_le_bytes()); // layer jump
        raw.extend_from_slice(&[0, 45, 90, 110]); // inst, key, vel, pan
        raw.extend_from_slice(&25i16.to_le_bytes()); // pitch
        raw.extend_from_slice(&0u16.to_le_bytes()); // end layers
        raw.extend_from_slice(&0u16.to_le_bytes()); // end ticks

        // Layer 0
        push_nbs_str(&mut raw, "Lead");
        raw.extend_from_slice(&[0, 95, 100]); // unlocked, vol 95, stereo 100

        // 1 custom instrument
        raw.push(1);
        push_nbs_str(&mut raw, "CustomHorn");
        push_nbs_str(&mut raw, "horn.ogg");
        raw.push(48);
        raw.push(1);

        let pkt = parse_nbs_to_packet(&raw).expect("valid v5 NBS packet");
        assert_eq!(&pkt[0..4], b"NBS2");
        assert_eq!(pkt[4], 5); // nbs_ver
        assert_eq!(pkt[5], 16); // vanilla_ic
        assert_eq!(pkt[6], 4); // time_sig
        assert_eq!(pkt[7] & 1, 1); // loop_enabled
        assert_eq!(pkt[8], 2); // max_loop
        let note_cnt = u32::from_le_bytes([pkt[28], pkt[29], pkt[30], pkt[31]]);
        assert_eq!(note_cnt, 1);
        assert!(pkt.windows(b"CustomHorn".len()).any(|w| w == b"CustomHorn"));
        assert!(pkt.windows(b"horn.ogg".len()).any(|w| w == b"horn.ogg"));
    }

    #[test]
    fn rejects_too_small_input() {
        assert!(parse_nbs_to_packet(b"abc").is_none());
    }
}
