package dev.streampack.imageinfo;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Checks the jar that Gradle builds, not only the classes in it.
 *
 * <p>The system property {@code imageinfo.expectedTargets} lists the platforms the jar must hold,
 * separated by commas, for example {@code darwin-arm64,linux-x86_64}. Gradle sets it from the
 * project property {@code expectedTargets}. When it is empty, the jar must hold at least one platform.
 */
class JarTest {

    @Test
    void loadsFromJar() throws Exception {
        assertTrue(jar().toString().endsWith(".jar"), "ImageInfo came from " + jar());
    }

    @Test
    void holdsExpectedTargets() throws Exception {
        Set<String> targets = new TreeSet<>();
        try (JarFile file = new JarFile(jar().toFile())) {
            file.stream()
                .map(entry -> entry.getName().split("/"))
                .filter(parts -> parts.length == 3 && parts[0].equals("native") && !parts[2].isEmpty())
                .forEach(parts -> targets.add(parts[1]));
        }
        Set<String> expected = Arrays.stream(System.getProperty("imageinfo.expectedTargets", "").split(","))
            .map(String::trim)
            .filter(target -> !target.isEmpty())
            .collect(Collectors.toCollection(TreeSet::new));

        assertFalse(targets.isEmpty(), "The jar holds no native library");
        assertTrue(targets.containsAll(expected), "Expected " + expected + ", the jar holds " + targets);
    }

    private static Path jar() throws Exception {
        return Path.of(ImageInfo.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    }
}
