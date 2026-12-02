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

/*
 * Builds the Rust crate in native/ for this host and generates the Java bindings.
 * The output holds the generated sources and native/<host-target>/ with the JNI library.
 * boltffi builds for the current host only; other hosts' libraries come in through CI.
 */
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
    // Libraries that other hosts built, laid out as <dir>/<host-target>/<library>. CI passes them in.
    providers.gradleProperty("nativeLibs").orNull?.let { dir ->
        from(dir) {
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
    // JarTest reads this: the platforms the jar must hold, for example "darwin-arm64,linux-x86_64".
    systemProperty("imageinfo.expectedTargets", providers.gradleProperty("expectedTargets").getOrElse(""))
}
