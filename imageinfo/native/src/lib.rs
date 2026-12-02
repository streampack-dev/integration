//! Reads the size and color depth of an image from its header.
//!
//! Only the header is read, so the file size does not matter: a 50 GB BigTIFF costs a few
//! kilobytes of reads. The bytes come from a [`ByteSource`] that the caller implements, so the
//! image can live on any Java file system, not only on a local disk.

use std::io::{self, BufRead, BufReader, Read, Seek, SeekFrom};

use boltffi::*;

boltffi::scaffolding!();

/// Random-access bytes, implemented by the caller.
///
/// The Java side wraps a `SeekableByteChannel`. Header reads are few and small, so one callback
/// per buffered read costs nothing that matters.
#[export]
pub trait ByteSource {
    /// Returns the total size in bytes.
    fn size(&self) -> u64;

    /// Returns up to `length` bytes that start at `position`.
    ///
    /// An empty result means the end of the data, or a read error. The implementation keeps the
    /// error, because the caller reports it after `inspect` returns.
    fn read_at(&self, position: u64, length: u32) -> Vec<u8>;
}

/// The header values of one image.
#[data]
#[derive(Clone, Debug, PartialEq)]
pub struct ImageHeader {
    /// The width in pixels.
    pub width: u64,
    /// The height in pixels.
    pub height: u64,
    /// The bits per pixel, alpha included. For a palette image, the bits per palette index.
    pub bits_per_pixel: u32,
    /// The number of palette entries, or `None` when the image has no palette.
    pub palette_size: Option<u32>,
}

/// Reads the header of a PNG, GIF, JPEG, TIFF or BigTIFF image.
///
/// Returns an error message when the format is not one of these, or when the header is damaged.
#[export]
pub fn inspect(source: Box<dyn ByteSource>) -> Result<ImageHeader, String> {
    let size = source.size();
    let mut reader = BufReader::new(SourceReader { source, size, position: 0 });
    let magic = reader.fill_buf().map_err(|e| e.to_string())?.to_vec();
    match magic.as_slice() {
        [0x89, b'P', b'N', b'G', ..] => png_header(reader),
        [b'G', b'I', b'F', b'8', ..] => gif_header(reader),
        [0xFF, 0xD8, 0xFF, ..] => jpeg_header(reader),
        [b'I', b'I', 42 | 43, 0, ..] | [b'M', b'M', 0, 42 | 43, ..] => tiff_header(reader),
        _ => Err("unsupported image format".to_string()),
    }
}

fn png_header<R: BufRead + Seek>(reader: R) -> Result<ImageHeader, String> {
    let png = png::Decoder::new(reader).read_info().map_err(|e| e.to_string())?;
    let info = png.info();
    Ok(ImageHeader {
        width: info.width.into(),
        height: info.height.into(),
        bits_per_pixel: info.bits_per_pixel() as u32,
        palette_size: match info.color_type {
            png::ColorType::Indexed => info.palette.as_ref().map(|p| (p.len() / 3) as u32),
            _ => None,
        },
    })
}

fn gif_header<R: BufRead + Seek>(reader: R) -> Result<ImageHeader, String> {
    let mut gif = gif::DecodeOptions::new().read_info(reader).map_err(|e| e.to_string())?;
    let (width, height) = (gif.width().into(), gif.height().into());
    let entries = match gif.global_palette() {
        Some(palette) => palette.len() / 3,
        // Without a global palette, the first frame's local palette describes the image.
        None => gif
            .next_frame_info()
            .map_err(|e| e.to_string())?
            .and_then(|frame| frame.palette.as_ref())
            .map(|palette| palette.len() / 3)
            .ok_or("GIF has no palette")?,
    };
    Ok(ImageHeader {
        width,
        height,
        bits_per_pixel: entries.next_power_of_two().trailing_zeros(),
        palette_size: Some(entries as u32),
    })
}

fn jpeg_header<R: BufRead + Seek>(reader: R) -> Result<ImageHeader, String> {
    let mut jpeg = zune_jpeg::JpegDecoder::new(reader);
    jpeg.decode_headers().map_err(|e| e.to_string())?;
    let info = jpeg.info().ok_or("JPEG has no frame header")?;
    Ok(ImageHeader {
        width: info.width.into(),
        height: info.height.into(),
        // shortcut: assumes 8-bit samples, the only precision zune-jpeg decodes; read the SOF
        // precision byte if 12-bit JPEG support is ever needed.
        bits_per_pixel: u32::from(info.components) * 8,
        palette_size: None,
    })
}

fn tiff_header<R: Read + Seek>(reader: R) -> Result<ImageHeader, String> {
    use tiff::tags::Tag;
    let mut tiff = tiff::decoder::Decoder::new(reader).map_err(|e| e.to_string())?;
    let (width, height) = tiff.dimensions().map_err(|e| e.to_string())?;
    let bits: Vec<u32> = tiff
        .find_tag_unsigned_vec(Tag::BitsPerSample)
        .map_err(|e| e.to_string())?
        .unwrap_or_else(|| vec![1]);
    let samples: u32 = tiff
        .find_tag_unsigned(Tag::SamplesPerPixel)
        .map_err(|e| e.to_string())?
        .unwrap_or(1);
    // A single BitsPerSample value applies to every sample.
    let bits_per_pixel = match bits.as_slice() {
        [one] => one * samples,
        many => many.iter().sum(),
    };
    let palette_size = tiff
        .find_tag_unsigned_vec::<u16>(Tag::ColorMap)
        .map_err(|e| e.to_string())?
        .map(|map| (map.len() / 3) as u32);
    Ok(ImageHeader { width: width.into(), height: height.into(), bits_per_pixel, palette_size })
}

/// Adapts a [`ByteSource`] to `Read + Seek`.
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
