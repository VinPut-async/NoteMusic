//! Native Rust integrity & framing codec for NoteCraft custom backup files (`.ncb`).
//!
//! Format:
//!   [0..4]  Magic bytes: `NCB1`
//!   [4..6]  Format version: u16 LE (`1`)
//!   [6..8]  Flags: u16 LE (bit 0: includes audio blobs)
//!   [8..12] Payload CRC-32 (IEEE 802.3): u32 LE
//!   [12..16] Payload length: u32 LE
//!   [16..]  ZIP archive payload (`manifest.json`, `settings.json`, `library.json`, optional `files/*`)

pub const NCB_MAGIC: &[u8; 4] = b"NCB1";
pub const NCB_HEADER_LEN: usize = 16;
pub const NCB_VERSION: u16 = 1;

/// IEEE 802.3 CRC-32 computed in pure Rust with zero external crates.
pub fn crc32_ieee(data: &[u8]) -> u32 {
    let mut crc: u32 = 0xFFFF_FFFF;
    for &byte in data {
        crc ^= byte as u32;
        for _ in 0..8 {
            let mask = (crc & 1).wrapping_neg();
            crc = (crc >> 1) ^ (0xEDB8_8320 & mask);
        }
    }
    !crc
}

/// Wraps a ZIP archive payload inside a validated `NCB1` envelope.
pub fn wrap_ncb_envelope(payload: &[u8], includes_audio: bool) -> Vec<u8> {
    let crc = crc32_ieee(payload);
    let flags: u16 = u16::from(includes_audio);
    let mut out = Vec::with_capacity(NCB_HEADER_LEN + payload.len());
    out.extend_from_slice(NCB_MAGIC);
    out.extend_from_slice(&NCB_VERSION.to_le_bytes());
    out.extend_from_slice(&flags.to_le_bytes());
    out.extend_from_slice(&crc.to_le_bytes());
    out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    out.extend_from_slice(payload);
    out
}

/// Verifies `NCB1` magic, version, length, and CRC-32 checksum.
/// Returns `Ok(payload_offset)` if valid, or a static error code otherwise:
///   -1 = too short, -2 = bad magic, -3 = unsupported version, -4 = length mismatch, -5 = CRC mismatch.
pub fn verify_ncb_envelope(bytes: &[u8]) -> Result<(usize, bool), i32> {
    if bytes.len() < NCB_HEADER_LEN {
        return Err(-1);
    }
    if &bytes[0..4] != NCB_MAGIC {
        return Err(-2);
    }
    let version = u16::from_le_bytes([bytes[4], bytes[5]]);
    if version != NCB_VERSION {
        return Err(-3);
    }
    let flags = u16::from_le_bytes([bytes[6], bytes[7]]);
    let expected_crc = u32::from_le_bytes([bytes[8], bytes[9], bytes[10], bytes[11]]);
    let expected_len = u32::from_le_bytes([bytes[12], bytes[13], bytes[14], bytes[15]]) as usize;
    if bytes.len() != NCB_HEADER_LEN.saturating_add(expected_len) {
        return Err(-4);
    }
    let actual_crc = crc32_ieee(&bytes[NCB_HEADER_LEN..]);
    if actual_crc != expected_crc {
        return Err(-5);
    }
    Ok((NCB_HEADER_LEN, (flags & 1) != 0))
}
