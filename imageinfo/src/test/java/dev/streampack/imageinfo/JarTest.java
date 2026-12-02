package dev.streampack.imageinfo;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Checks that the tests run against the jar that Gradle builds, not against the classes directory.
 *
 * <p>The convention plugin sets up the test classpath this way for every module. This test guards
 * that setup. The task {@code verifyNativeTargets} checks which platforms the jar holds.
 */
class JarTest {

    @Test
    void loadsFromJar() throws Exception {
        Path location = Path.of(ImageInfo.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        assertTrue(location.toString().endsWith(".jar"), "ImageInfo came from " + location);
    }
}
