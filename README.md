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

- A build holds the native library for the build host only. boltffi cannot cross-compile.
  For a jar with several platforms, build once on each platform, then merge (see below).
  The GitHub Actions workflow `build` does this.
- JPEG: only 8-bit samples.
- Not published to a Maven repository yet.

## A jar for several platforms

Each `build/boltffi/native/` directory holds one `<host-target>/` folder. Copy these folders from
each platform's build into one directory, then run the build with it:

```sh
./gradlew build -PnativeLibs=<dir> -PexpectedTargets=darwin-arm64,darwin-x86_64,linux-x86_64,linux-aarch64,windows-x86_64
```

- `nativeLibs` adds the libraries in `<dir>/<host-target>/` to the jar. The library built on this
  host wins over a copy in `<dir>`.
- `expectedTargets` makes the tests fail when the jar does not hold a library for each platform listed.
- The tests always run against the jar, so they load the native library the way a user does.

In CI, `.github/workflows/build.yml` builds and tests on one runner per platform. A last job merges
the five libraries into one jar and uploads it as the artifact `imageinfo-jar`.

## Test images

`java tools/MakeFixtures.java src/test/resources/images` writes the test images again.
