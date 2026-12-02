# Run `just` to list the recipes.

# List the recipes.
default:
    @just --list

# Run the tests of every module. Extra arguments go to Gradle, for example -PexpectedTargets=linux-x86_64.
test *args:
    ./gradlew test {{args}}

# Build every jar, run the tests and checks, and list the native libraries in each jar.
build:
    ./gradlew build
    for crate in */native; do unzip -l "${crate%/native}"/build/libs/*.jar 'native/*'; done

# Build the native libraries and generate the Java bindings only.
native:
    ./gradlew boltffiPack

# Lint every Rust crate.
lint:
    for crate in */native; do (cd "${crate}" && cargo clippy -- -D warnings); done

# Print the header values of an image, with the built imageinfo jar on a fresh JVM.
inspect image: build
    java -cp imageinfo/build/libs/imageinfo-0.1.0-SNAPSHOT.jar imageinfo/tools/Inspect.java "{{image}}"

# Write the test fixtures of every module again.
fixtures:
    java imageinfo/tools/MakeFixtures.java imageinfo/src/test/resources/images
    java textsearch/tools/MakeFixtures.java textsearch/src/test/resources/files

# Remove the Gradle build output. The Cargo caches in */native/target stay.
clean:
    ./gradlew clean
