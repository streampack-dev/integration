//! Searches a file for a regular expression and reports each matching line.
//!
//! The search uses ripgrep's crates. The bytes come from a [`ByteSource`] that the caller
//! implements, so the file can live on any Java file system and can be of any size: the searcher
//! keeps only a buffer of lines in memory, not the file.
//!
//! This is a brute-force search for one pattern. A search for many patterns, with a scan plan or
//! content extraction, needs a different design.

use std::io::{self, Read, Seek, SeekFrom};

use boltffi::*;
use grep_regex::RegexMatcher;
use grep_searcher::{BinaryDetection, Searcher, SearcherBuilder, Sink, SinkMatch};

boltffi::scaffolding!();

/// Random-access bytes, implemented by the caller.
///
/// The Java side wraps a `SeekableByteChannel`. This trait is a copy of the one in the
/// `imageinfo` crate: each boltffi crate defines its own callback types.
#[export]
pub trait ByteSource {
    /// Returns the total size in bytes.
    fn size(&self) -> u64;

    /// Returns up to `length` bytes that start at `position`.
    ///
    /// An empty result means the end of the data, or a read error. The implementation keeps the
    /// error, because the caller reports it after the native call returns.
    fn read_at(&self, position: u64, length: u32) -> Vec<u8>;
}

/// One line that contains the pattern.
#[data]
#[derive(Clone, Debug, PartialEq)]
pub struct LineMatch {
    /// The line number, starting at 1.
    pub line_number: u64,
    /// The offset of the line's first byte in the file, starting at 0.
    pub byte_offset: u64,
    /// The line without its line ending. Invalid UTF-8 becomes U+FFFD.
    pub line: String,
}

/// Why a search failed.
#[error]
#[derive(Clone, Debug, PartialEq)]
pub enum SearchError {
    /// The pattern is not a valid Rust regular expression.
    InvalidPattern { message: String },
    /// The bytes could not be read. The caller usually holds the cause.
    Read { message: String },
}

/// Searches the bytes for `pattern` and calls `on_match` for each matching line, in file order.
///
/// Stops after `max_matches` lines; 0 reports nothing. The pattern uses Rust regex syntax; `(?i)` makes it
/// case-insensitive. Bytes that are not valid UTF-8, NUL bytes included, are searched as text.
#[export]
pub fn search(
    source: Box<dyn ByteSource>,
    pattern: &str,
    max_matches: u32,
    mut on_match: impl FnMut(LineMatch),
) -> Result<(), SearchError> {
    let matcher = RegexMatcher::new(pattern)
        .map_err(|e| SearchError::InvalidPattern { message: e.to_string() })?;
    if max_matches == 0 {
        return Ok(());
    }
    let mut searcher = SearcherBuilder::new()
        .line_number(true)
        .binary_detection(BinaryDetection::none())
        .build();
    let size = source.size();
    let reader = SourceReader { source, size, position: 0 };
    let mut sink = Reporter { remaining: max_matches, on_match: &mut on_match };
    searcher
        .search_reader(&matcher, reader, &mut sink)
        .map_err(|e| SearchError::Read { message: e.to_string() })
}

/// Passes each match to the callback and stops when `remaining` reaches 0.
struct Reporter<'a, F: FnMut(LineMatch)> {
    remaining: u32,
    on_match: &'a mut F,
}

impl<F: FnMut(LineMatch)> Sink for &mut Reporter<'_, F> {
    type Error = io::Error;

    fn matched(&mut self, _searcher: &Searcher, found: &SinkMatch<'_>) -> Result<bool, io::Error> {
        let bytes = found.bytes();
        let bytes = bytes.strip_suffix(b"\n").unwrap_or(bytes);
        let bytes = bytes.strip_suffix(b"\r").unwrap_or(bytes);
        (self.on_match)(LineMatch {
            line_number: found.line_number().unwrap_or(0),
            byte_offset: found.absolute_byte_offset(),
            line: String::from_utf8_lossy(bytes).into_owned(),
        });
        self.remaining -= 1;
        Ok(self.remaining > 0)
    }
}

/// Adapts a [`ByteSource`] to `Read + Seek`. A copy of the adapter in the `imageinfo` crate.
struct SourceReader {
    source: Box<dyn ByteSource>,
    size: u64,
    position: u64,
}

impl Read for SourceReader {
    fn read(&mut self, buf: &mut [u8]) -> io::Result<usize> {
        let length = buf.len().min(u32::MAX as usize) as u32;
        let bytes = self.source.read_at(self.position, length);
        let n = bytes.len().min(buf.len());
        buf[..n].copy_from_slice(&bytes[..n]);
        self.position += n as u64;
        Ok(n)
    }
}

impl Seek for SourceReader {
    fn seek(&mut self, to: SeekFrom) -> io::Result<u64> {
        let target = match to {
            SeekFrom::Start(offset) => Some(offset),
            SeekFrom::End(delta) => self.size.checked_add_signed(delta),
            SeekFrom::Current(delta) => self.position.checked_add_signed(delta),
        };
        self.position = target.ok_or_else(|| io::Error::new(io::ErrorKind::InvalidInput, "seek before start"))?;
        Ok(self.position)
    }
}

#[cfg(test)]
mod tests;
