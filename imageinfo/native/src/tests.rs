//! Tests for [`inspect`], on the same cases as the Java tests (`src/test/resources/cases.json`).
//!
//! The byte sources here live in memory, so the tests need no Java and no disk files beyond the
//! fixtures.

use super::*;
use serde::Deserialize;
use std::path::PathBuf;

/// One row of `cases.json`.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Case {
    file: String,
    width: u64,
    height: u64,
    bits_per_pixel: u32,
    palette_size: Option<u32>,
}

/// A byte source over pieces of data at given offsets. The gaps read as zeros.
struct Pieces {
    size: u64,
    pieces: Vec<(u64, Vec<u8>)>,
}

impl ByteSource for Pieces {
    fn size(&self) -> u64 {
        self.size
    }

    fn read_at(&self, position: u64, length: u32) -> Vec<u8> {
        let end = self.size.min(position + u64::from(length));
        let mut bytes = vec![0; end.saturating_sub(position) as usize];
        for (offset, data) in &self.pieces {
            let from = position.max(*offset);
            let to = end.min(offset + data.len() as u64);
            if from < to {
                bytes[(from - position) as usize..(to - position) as usize]
                    .copy_from_slice(&data[(from - offset) as usize..(to - offset) as usize]);
            }
        }
        bytes
    }
}

fn resources() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../src/test/resources")
}

fn image(name: &str) -> Vec<u8> {
    std::fs::read(resources().join("images").join(name)).unwrap()
}

fn source(data: Vec<u8>) -> Box<dyn ByteSource> {
    Box::new(Pieces { size: data.len() as u64, pieces: vec![(0, data)] })
}

#[test]
fn reads_cases() {
    let cases: Vec<Case> =
        serde_json::from_slice(&std::fs::read(resources().join("cases.json")).unwrap()).unwrap();
    for case in cases {
        let expected = ImageHeader {
            width: case.width,
            height: case.height,
            bits_per_pixel: case.bits_per_pixel,
            palette_size: case.palette_size,
        };
        assert_eq!(inspect(source(image(&case.file))), Ok(expected), "{}", case.file);
    }
}

/// A virtual BigTIFF of more than 5 GiB: the IFD sits past 4 GiB, and the rest is zeros.
/// Nothing is written to disk, and only the header and the IFD are read.
#[test]
fn reads_ifd_past_4_gib() {
    let small = image("rgb8-big.tif");
    let far = 5u64 << 30;
    let ifd = small[16..16 + 8 + 10 * 20 + 8].to_vec();
    let mut header = small.clone();
    header[8..16].copy_from_slice(&far.to_le_bytes());
    let big = Pieces { size: far + ifd.len() as u64, pieces: vec![(0, header), (far, ifd)] };

    let found = inspect(Box::new(big)).unwrap();
    assert_eq!((found.width, found.height, found.bits_per_pixel), (9, 4, 24));
}

#[test]
fn rejects_text() {
    assert!(inspect(source(image("not-an-image.txt"))).is_err());
}

#[test]
fn rejects_empty() {
    assert!(inspect(source(Vec::new())).is_err());
}
