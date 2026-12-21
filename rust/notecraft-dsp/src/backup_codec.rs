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
pub const MAX_NCB_PAYLOAD_BYTES: usize = 128 * 1024 * 1024;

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
    let mut out = Vec::with_capacity(NCB_HEADER_LEN.saturating_add(payload.len()));
    out.extend_from_slice(NCB_MAGIC);
    out.extend_from_slice(&NCB_VERSION.to_le_bytes());
    out.extend_from_slice(&flags.to_le_bytes());
    out.extend_from_slice(&crc.to_le_bytes());
    out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    out.extend_from_slice(payload);
    out
}

/// Verifies `NCB1` magic, version, length, size cap, and CRC-32 checksum.
/// Returns `Ok((payload_offset, includes_audio))` if valid, or a static error code otherwise:
///   -1 = too short, -2 = bad magic, -3 = unsupported version,
///   -4 = length mismatch / truncated, -5 = CRC mismatch, -6 = oversized payload.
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
    if expected_len > MAX_NCB_PAYLOAD_BYTES {
        return Err(-6);
    }
    let expected_total = match NCB_HEADER_LEN.checked_add(expected_len) {
        Some(total) => total,
        None => return Err(-6),
    };
    if bytes.len() != expected_total {
        return Err(-4);
    }
    let actual_crc = crc32_ieee(&bytes[NCB_HEADER_LEN..]);
    if actual_crc != expected_crc {
        return Err(-5);
    }
    Ok((NCB_HEADER_LEN, (flags & 1) != 0))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn crc32_matches_standard_vector() {
        assert_eq!(crc32_ieee(b"123456789"), 0xCBF4_3926);
        assert_eq!(crc32_ieee(b""), 0x0000_0000);
    }

    #[test]
    fn wrap_and_verify_round_trip() {
        let payload = b"notecraft-zip-payload-sample";
        let ncb = wrap_ncb_envelope(payload, true);
        assert_eq!(verify_ncb_envelope(&ncb), Ok((NCB_HEADER_LEN, true)));
        assert_eq!(&ncb[NCB_HEADER_LEN..], payload);

        let ncb_no_audio = wrap_ncb_envelope(payload, false);
        assert_eq!(verify_ncb_envelope(&ncb_no_audio), Ok((NCB_HEADER_LEN, false)));
    }

    #[test]
    fn verify_rejects_corrupted_truncated_and_invalid_headers() {
        assert_eq!(verify_ncb_envelope(b"NCB1"), Err(-1));

        let mut bad_magic = wrap_ncb_envelope(b"abc", false);
        bad_magic[0] = b'X';
        assert_eq!(verify_ncb_envelope(&bad_magic), Err(-2));

        let mut bad_ver = wrap_ncb_envelope(b"abc", false);
        bad_ver[4] = 2;
        assert_eq!(verify_ncb_envelope(&bad_ver), Err(-3));

        let mut truncated = wrap_ncb_envelope(b"abcdef", false);
        truncated.pop();
        assert_eq!(verify_ncb_envelope(&truncated), Err(-4));

        let mut tampered = wrap_ncb_envelope(b"abcdef", false);
        let last = tampered.len() - 1;
        tampered[last] ^= 0xFF;
        assert_eq!(verify_ncb_envelope(&tampered), Err(-5));

        let mut oversized = wrap_ncb_envelope(b"abc", false);
        oversized[12..16].copy_from_slice(&((MAX_NCB_PAYLOAD_BYTES as u32) + 1).to_le_bytes());
        assert_eq!(verify_ncb_envelope(&oversized), Err(-6));
    }
}
