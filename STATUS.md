# Status

Goal: a Gradle build that compiles a Rust crate through boltffi and produces one jar. The jar holds
the Java API and the native library for each supported platform. First feature: read the width,
height and color depth of an image.

## Decided

- Coordinates: `dev.streampack:imageinfo`. The API is `dev.streampack.imageinfo.ImageInfo`.
- Java 17 (Gradle toolchain). boltffi 0.32.1. JUnit 6.
- API: `static ImageInfo inspect(Path) throws IOException`. `ImageInfo` is a record with
  `long width`, `long height`, `int bitsPerPixel`, `OptionalInt paletteSize`.
- The input is a `Path`, not a `byte[]`: a BigTIFF can be larger than a Java array.
  - On the default file system, Rust opens the file itself.
  - On any other file system (zipfs, S3 and so on), Java opens a `SeekableByteChannel`.
    Rust reads it through a boltffi callback trait.
- The color count is what the format declares, from the header only. No pixel is read.
  - A palette image reports its palette size and the bits per index.
  - Other images report the bits per pixel, alpha included. The caller computes 2^bits.
- Formats: PNG, GIF, JPEG, TIFF and BigTIFF. Any other input throws `IOException`.
  A missing file throws `NoSuchFileException`.
- Build entry points are the standard Gradle tasks: `assemble`, `jar`, `test`, `check`, `build`, `clean`.
- Multiplatform: boltffi builds only for the host. The build accepts native libraries that other
  hosts built, and CI is where the hosts come together. CI is not set up yet.
- Maven: consumers only need the jar. A Maven build of this project is not planned.

## Done

- Spike: a boltffi trait method that returns `Vec<u8>` works from Java 17 (`byte[]`). The JNI
  library loads from `native/<host>/` on the classpath and links only to system libraries.
- Fixtures, made by `java tools/MakeFixtures.java src/test/resources/images`.
- Red tests: `ImageInfoTest`, with cases in `src/test/resources/cases.json`.

## Next

1. Green: the Rust crate in `native/`, the `boltffiPack` Gradle task and the Java `Path` facade.
2. Run the tests against the jar, not against the classes directory.
3. An input for native libraries from other hosts (`-PnativeLibs=<dir>`).
4. Later: CI matrix and merge job.

## Traps

- `boltffi pack java` builds for the host only. It refuses other `host_targets`, and the JNI glue
  is C compiled with clang. Do not try to cross-compile from one machine.
- `sips` expands palette TIFFs to RGB. Use `file` to see the palette.
- Java cannot reference a class that does not exist yet, so the red tests use reflection.
