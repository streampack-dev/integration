/*
 * Convention plugin for a Java library whose implementation is a Rust crate, bound with boltffi.
 *
 * A module that applies it needs:
 * - native/: a Rust crate with crate-type ["cdylib", "staticlib"] and a boltffi.toml whose
 *   [targets.java.jvm] output is "../build/boltffi";
 * - src/main/java: the hand-written public API over the generated bindings;
 * - src/test: tests. They run against the jar, so they also prove that the jar loads its library.
 * - native/src/tests.rs (optional): Rust tests. The task cargoTest, part of check, runs them.
 *   They may read the module's test resources, for example a shared cases.json.
 *
 * Project properties:
 * - nativeLibs=<dir>: libraries that other hosts built, as <dir>/<project name>/<host-target>/<library>.
 *   A relative <dir> is relative to the root project. The build fails when <dir>/<project name> is missing.
 *   boltffi builds for the current host only, so a multiplatform jar needs one build per platform.
 *   The library built on this host wins over a copy in <dir>.
 * - expectedTargets=<list>: comma-separated host targets, for example "linux-x86_64,windows-x86_64".
 *   The task verifyNativeTargets, part of check, fails when the jar misses one. When the list is
 *   empty, the jar must hold at least one library.
 */
import java.util.zip.ZipFile

plugins {
    `java-library`
}

group = "dev.streampack"
version = "0.1.0-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("com.fasterxml.jackson.core:jackson-databind:2.23.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Builds the Rust crate in native/ for this host and generates the Java bindings.
// The output holds the generated sources and native/<host-target>/ with the JNI library.
val boltffiPack = tasks.register<Exec>("boltffiPack") {
    description = "Builds the native library and generates the Java bindings with boltffi."
    group = "build"
    workingDir = file("native")
    commandLine("boltffi", "pack", "java", "--release", "--quiet")
    inputs.dir("native/src")
    inputs.files("native/Cargo.toml", "native/Cargo.lock", "native/boltffi.toml")
    outputs.dir(layout.buildDirectory.dir("boltffi"))
}

sourceSets.main {
    java.srcDir(boltffiPack)
}

tasks.processResources {
    from(boltffiPack) {
        include("native/**")
    }
    providers.gradleProperty("nativeLibs").orNull?.let { dir ->
        // A relative path is relative to the root project, not to this module.
        val libs = rootDir.resolve(dir).resolve(project.name)
        if (!libs.isDirectory) {
            throw GradleException("nativeLibs: $libs does not exist; expected <dir>/<module>/<host-target>/")
        }
        from(libs) {
            into("native")
        }
    }
    // The library built on this host comes first and wins over a copy from another build.
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.test {
    useJUnitPlatform()
    // Test the jar, not the classes directory, so the tests also prove that the jar loads its library.
    classpath = files(tasks.jar) + classpath - sourceSets.main.get().output
    // Print each failure with its message and stack trace, so the console is enough to read it.
    testLogging {
        events("failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

val verifyNativeTargets = tasks.register("verifyNativeTargets") {
    description = "Fails when the jar does not hold a native library for each expected host target."
    group = "verification"
    val jar = tasks.jar.flatMap { it.archiveFile }
    val expected = providers.gradleProperty("expectedTargets")
        .map { list -> list.split(',').map(String::trim).filter(String::isNotEmpty) }
        .orElse(emptyList())
    inputs.file(jar)
    inputs.property("expectedTargets", expected)
    doLast {
        val file = jar.get().asFile
        val found = ZipFile(file).use { zip ->
            zip.entries().asSequence()
                .map { it.name.split('/') }
                .filter { it.size == 3 && it[0] == "native" && it[2].isNotEmpty() }
                .map { it[1] }
                .toSortedSet()
        }
        if (found.isEmpty()) {
            throw GradleException("${file.name} holds no native library")
        }
        val missing = expected.get().toSortedSet() - found
        if (missing.isNotEmpty()) {
            throw GradleException("${file.name} misses $missing; it holds $found")
        }
    }
}

// Runs the Rust tests. The marker file lets Gradle skip the task when no input changed.
val cargoTest = tasks.register<Exec>("cargoTest") {
    description = "Runs the Rust tests of the crate in native/."
    group = "verification"
    workingDir = file("native")
    commandLine("cargo", "test", "--quiet")
    inputs.dir("native/src")
    inputs.files("native/Cargo.toml", "native/Cargo.lock")
    inputs.dir("src/test/resources").optional()
    val marker = layout.buildDirectory.file("cargo-test.ok")
    outputs.file(marker)
    doLast {
        marker.get().asFile.writeText("passed\n")
    }
}

tasks.check {
    dependsOn(verifyNativeTargets, cargoTest)
}
