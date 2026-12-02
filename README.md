# imageinfo

`dev.streampack:imageinfo` reads the width, height and color depth of an image from its header.
The work happens in Rust. [boltffi](https://github.com/boltffi/boltffi) generates the Java bindings.
The jar contains the Java classes and the native library.

```java
ImageInfo info = ImageInfo.inspect(Path.of("scan.tif"));
info.width();          // pixels
info.bitsPerPixel();   // 24 for 8-bit RGB; 4 for a 16-color palette
info.paletteSize();    // OptionalInt[16] for a 16-color palette, empty otherwise
```

Formats: PNG, GIF, JPEG, TIFF and BigTIFF. Only the header is read, so file size does not matter.
The `Path` can be on any Java file system, for example a zip file system.

## Build

You need:

- JDK 17 or later. Gradle uses a Java 17 toolchain.
- Rust (`cargo`).
- The boltffi CLI 0.32.1: `cargo install boltffi_cli --version 0.32.1`.
- A C compiler. boltffi compiles the JNI glue with it.
  - On macOS, run `xcode-select --install`.
  - On Debian or Ubuntu, run `sudo apt install clang`.

Then run:

```sh
./gradlew build
```

Or run `just` to list the shortcuts: `just test`, `just build`, `just inspect <image>` and more.

The jar is in `build/libs/`. `build` runs `boltffiPack`, which builds the Rust crate in `native/`.
Gradle skips that step when nothing in `native/` changed.

## Limits

- The jar holds the native library for the build host only. boltffi cannot cross-compile.
  A jar for several platforms needs one build per platform and a merge step. That is not set up yet.
- JPEG: only 8-bit samples.
- Not published to a Maven repository yet.

## Test images

`java tools/MakeFixtures.java src/test/resources/images` writes the test images again.
