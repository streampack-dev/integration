package dev.streampack.textsearch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.net.URISyntaxException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks {@code TextSearch.search(Path, String, int, Consumer)} against the files in {@code files/}.
 *
 * <p>The expected matches are in {@code cases.json}. A Python script computed them from the file
 * bytes, without the code under test. This class reaches {@code TextSearch} through reflection, so
 * the tests compile before the class exists.
 */
class TextSearchTest {

    /**
     * One expected match: a line that contains the pattern.
     *
     * @param lineNumber the line number, starting at 1
     * @param byteOffset the offset of the line's first byte in the file, starting at 0
     * @param line the line without its line ending; invalid UTF-8 becomes U+FFFD
     */
    record Expected(long lineNumber, long byteOffset, String line) {
        Map<String, Object> asMap() {
            return new TreeMap<>(Map.of("lineNumber", lineNumber, "byteOffset", byteOffset, "line", line));
        }
    }

    /**
     * One row of {@code cases.json}.
     *
     * @param name a short name for the report
     * @param file the file name in {@code files/}
     * @param pattern the regular expression, in Rust regex syntax
     * @param maxMatches the most matching lines to report
     * @param matches the expected matches, in file order
     */
    record Case(String name, String file, String pattern, int maxMatches, List<Expected> matches) {
        List<Map<String, Object>> expected() {
            return matches.stream().map(Expected::asMap).toList();
        }

        @Override
        public String toString() {
            return name;
        }
    }

    static List<Case> cases() throws IOException {
        try (InputStream in = TextSearchTest.class.getResourceAsStream("/cases.json")) {
            return List.of(new ObjectMapper().readValue(in, Case[].class));
        }
    }

    @ParameterizedTest
    @MethodSource("cases")
    void searchesFile(Case c) throws Throwable {
        assertEquals(c.expected(), search(file(c.file()), c.pattern(), c.maxMatches()));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void searchesZipEntry(Case c, @TempDir Path dir) throws Throwable {
        Path zip = dir.resolve("files.zip");
        try (FileSystem fs = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            Files.copy(file(c.file()), fs.getPath(c.file()));
        }
        try (FileSystem fs = FileSystems.newFileSystem(zip)) {
            assertEquals(c.expected(), search(fs.getPath(c.file()), c.pattern(), c.maxMatches()));
        }
    }

    @Test
    void rejectsMissingFile(@TempDir Path dir) {
        assertThrows(NoSuchFileException.class, () -> search(dir.resolve("missing.txt"), "fox", 10));
    }

    @Test
    void rejectsInvalidPattern() {
        assertThrows(IllegalArgumentException.class, () -> search(file("notes.txt"), "(unclosed", 10));
    }

    @Test
    void rejectsZeroMaxMatches() {
        assertThrows(IllegalArgumentException.class, () -> search(file("notes.txt"), "fox", 0));
    }

    private static Path file(String name) throws URISyntaxException {
        return Path.of(TextSearchTest.class.getResource("/files/" + name).toURI());
    }

    /** Calls {@code TextSearch.search} and returns each reported match's components by name. */
    private static List<Map<String, Object>> search(Path path, String pattern, int maxMatches) throws Throwable {
        Class<?> type = Class.forName("dev.streampack.textsearch.TextSearch");
        List<Object> found = new ArrayList<>();
        Consumer<Object> onMatch = found::add;
        try {
            type.getMethod("search", Path.class, String.class, int.class, Consumer.class)
                .invoke(null, path, pattern, maxMatches, onMatch);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Object match : found) {
            Map<String, Object> components = new TreeMap<>();
            for (RecordComponent component : match.getClass().getRecordComponents()) {
                components.put(component.getName(), component.getAccessor().invoke(match));
            }
            matches.add(components);
        }
        return matches;
    }
}
