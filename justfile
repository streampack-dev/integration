# Run `just` to list the recipes.

jar := "build/libs/imageinfo-0.1.0-SNAPSHOT.jar"

# List the recipes.
default:
    @just --list

# Run the tests. Extra arguments go to Gradle, for example -PexpectedTargets=linux-x86_64.
test *args:
    ./gradlew test {{args}}

# Build the jar, run the tests, and list the native libraries in the jar.
build:
    ./gradlew build
    unzip -l {{jar}} 'native/*'

# Build the native library and generate the Java bindings only.
native:
    ./gradlew boltffiPack

# Lint the Rust crate.
lint:
    cd native && cargo clippy -- -D warnings

# Print the header values of an image, with the built jar on a fresh JVM.
inspect image: build
    java -cp {{jar}} tools/Inspect.java "{{image}}"

# Write the test images again.
fixtures:
    java tools/MakeFixtures.java src/test/resources/images

# Remove the Gradle build output. The Cargo cache in native/target stays.
clean:
    ./gradlew clean
