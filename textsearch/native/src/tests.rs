//! Tests for [`search`], on the same cases as the Java tests (`src/test/resources/cases.json`).
//!
//! The byte source here lives in memory, so the tests need no Java.

use super::*;
use serde::Deserialize;
use std::path::PathBuf;

/// One row of `cases.json`.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Case {
    name: String,
    file: String,
    pattern: String,
    max_matches: u32,
    matches: Vec<Expected>,
}

/// One expected match.
#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
struct Expected {
    line_number: u64,
    byte_offset: u64,
    line: String,
}

/// A byte source over bytes in memory.
struct Memory(Vec<u8>);

impl ByteSource for Memory {
    fn size(&self) -> u64 {
        self.0.len() as u64
    }

    fn read_at(&self, position: u64, length: u32) -> Vec<u8> {
        let start = (position as usize).min(self.0.len());
        let end = (start + length as usize).min(self.0.len());
        self.0[start..end].to_vec()
    }
}

fn resources() -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../src/test/resources")
}

fn file(name: &str) -> Box<dyn ByteSource> {
    Box::new(Memory(std::fs::read(resources().join("files").join(name)).unwrap()))
}

fn run(source: Box<dyn ByteSource>, pattern: &str, max_matches: u32) -> Result<Vec<LineMatch>, SearchError> {
    let mut found = Vec::new();
    search(source, pattern, max_matches, |m| found.push(m))?;
    Ok(found)
}

#[test]
fn searches_cases() {
    let cases: Vec<Case> =
        serde_json::from_slice(&std::fs::read(resources().join("cases.json")).unwrap()).unwrap();
    for case in cases {
        let expected: Vec<LineMatch> = case
            .matches
            .into_iter()
            .map(|e| LineMatch { line_number: e.line_number, byte_offset: e.byte_offset, line: e.line })
            .collect();
        assert_eq!(run(file(&case.file), &case.pattern, case.max_matches), Ok(expected), "{}", case.name);
    }
}

#[test]
fn rejects_invalid_pattern() {
    assert!(matches!(run(file("notes.txt"), "(unclosed", 10), Err(SearchError::InvalidPattern { .. })));
}

/// The Java API rejects 0; the Rust function reports nothing instead of failing.
#[test]
fn reports_nothing_for_zero_max_matches() {
    assert_eq!(run(file("notes.txt"), "fox", 0), Ok(Vec::new()));
}
