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
  - Java always opens a `SeekableByteChannel`, on any file system. Rust reads it through the
    boltffi callback trait `ByteSource`. Rust never opens files itself.
  - The plan had Rust open local files directly. Only headers are read, so the callback cost does
    not matter, and one code path is simpler. Java also reports a missing file in its own way.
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
- Fixtures, made by `just fixtures`.
- Red tests: `ImageInfoTest`, with cases in `src/test/resources/cases.json`.
- Green: the Rust crate in `native/`, the `boltffiPack` Gradle task and the `ImageInfo` facade.
  All 25 tests pass on darwin-arm64. The jar runs from a fresh JVM on JDK 17 and JDK 25.
- The tests run against the jar. `-PnativeLibs=<dir>` adds other hosts' libraries, as
  `<dir>/<module>/<host-target>/`. `-PexpectedTargets=<list>` makes `verifyNativeTargets` fail
  when one is missing.

## Purpose

The repository works out a repeatable method for Rust-in-a-jar builds with boltffi. The modules
are examples. It is not a product, and publishing is not planned.

## Next (issue #2)

1. Done on this branch: modules and the convention plugin `dev.streampack.boltffi-jni` in
   `build-logic/`. The platform check is the task `verifyNativeTargets`, not a test.
2. Red: the `textsearch` module, with tests, JSON cases and fixtures (Hebrew text included).
3. Green, then CI.
4. An article draft for bytecode.news, as GitHub-flavored Markdown in `docs/`.

- CI: `.github/workflows/build.yml` on GitHub (streampack-dev/integration). One runner per
  platform builds and tests, then a Linux job merges the five libraries into one jar.
  `.github/install-boltffi.sh` installs the boltffi release binary and checks its SHA-256.
  CI passes on all five platforms. The merged jar (5.9 MB) holds all five libraries and runs
  from a fresh JVM on darwin-arm64.

## Not checked

- The CI workflow was not linted: actionlint is not installed.
- Any host other than darwin-arm64.
- Real large BigTIFFs. The test moves the IFD past 4 GiB in a sparse file instead.

## Traps

- Maven Central can answer HTTP 429 (too many requests) to a CI runner. Rerun the job. Add a
  dependency cache if it happens often.
- The boltffi `.sha256` files for Windows have CRLF line endings. Strip the CR before checking.
- GitHub Actions starts no run for this repository: no run, no check suite, no error. This
  happened with SHA-256 and again after recreating it with SHA-1, so SHA-256 is not the proven
  cause. The repository's Actions setting is on, the workflow YAML is valid, and other
  repositories in the organization have Actions runs. At the time, githubstatus.com reported an
  Actions outage and delayed webhooks. That is the likely cause; it was not confirmed.
- `boltffi pack java` builds for the host only. It refuses other `host_targets`, and the JNI glue
  is C compiled with clang. Do not try to cross-compile from one machine.
- `sips` expands palette TIFFs to RGB. Use `file` to see the palette.
- boltffi turns a `Result<_, String>` error into a plain `RuntimeException`.
- A boltffi callback cannot throw a checked exception. `ImageInfo` keeps the `IOException` and
  throws it after the native call returns.
- Inside a Gradle Kotlin script, `java` is the Java extension, not the package. Import
  `java.util.zip.ZipFile` instead of writing the full name.
- Java cannot reference a class that does not exist yet, so red tests use reflection until green.
