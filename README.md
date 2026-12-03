# integration

This repository shows a repeatable way to build Rust code into a Java jar. The jar works on five
platforms. [boltffi](https://github.com/boltffi/boltffi) generates the Java bindings, and Gradle
runs the build. The modules are examples: what they compute is not the point.

## Modules

- `imageinfo` (`dev.streampack:imageinfo`) reads the width, height and color depth of an image
  from its header. It supports PNG, GIF, JPEG (8-bit samples only), TIFF and BigTIFF.

  ```java
  ImageInfo info = ImageInfo.inspect(Path.of("scan.tif"));
  info.bitsPerPixel();   // 24 for 8-bit RGB; 4 for a 16-color palette
  info.paletteSize();    // OptionalInt[16] for a 16-color palette, empty otherwise
  ```

- `textsearch` (`dev.streampack:textsearch`) reports each line of a file that matches a regular
  expression. It uses ripgrep's crates. The pattern uses Rust regex syntax.

  ```java
  TextSearch.search(Path.of("server.log"), "(?i)timeout", 100, match -> System.out.println(match));
  // Match[lineNumber=1042, byteOffset=88213, line=Connection timeout after 30 s]
  ```

  It is a brute-force search for one pattern, as a second example of the method.

Each module has the same layout:

- `native/` holds the Rust crate and its `boltffi.toml`.
- `native/src/tests.rs` holds the Rust tests. The task `cargoTest`, part of `check`, runs them.
- `src/main/java` holds the hand-written public API over the generated bindings.
- `src/test` holds the Java tests. They run against the jar.
- `src/test/resources/cases.json` holds the test cases. The Rust tests and the Java tests both
  read it.
- `build.gradle.kts` applies the plugin `dev.streampack.boltffi-jni` from `build-logic/`.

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

Each jar is in `<module>/build/libs/`. `build` runs `boltffiPack` in each module, which builds the
Rust crate in `native/`. Gradle skips that step when nothing in `native/` changed.

## A jar for several platforms

A build holds the native library for the build host only, because boltffi cannot cross-compile.
For a jar with several platforms, build once on each platform. Then copy each platform's
`<module>/build/boltffi/native/<host-target>/` folders into one directory, as
`<dir>/<module>/<host-target>/`, and build with it:

```sh
./gradlew build -PnativeLibs=<dir> -PexpectedTargets=darwin-arm64,darwin-x86_64,linux-x86_64,linux-aarch64,windows-x86_64
```

- `nativeLibs` adds the libraries in `<dir>/<module>/<host-target>/` to each module's jar. The
  library built on this host wins over a copy in `<dir>`.
- `expectedTargets` makes the task `verifyNativeTargets` (part of `check`) fail when a jar does
  not hold a library for each platform listed.

In CI, `.github/workflows/build.yml` builds and tests on one runner per platform. A last job merges
the libraries into one jar per module and uploads the jars as the artifact `jars`.

## Limits

- Not published to a Maven repository. Maven projects can use the jars as they are.

## Test images

`just fixtures` writes the `imageinfo` test images again. It needs only the JDK.
