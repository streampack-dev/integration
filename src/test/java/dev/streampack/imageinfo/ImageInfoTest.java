package dev.streampack.imageinfo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.net.URISyntaxException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Checks {@code ImageInfo.inspect(Path)} against the images in {@code images/}.
 *
 * <p>The expected values are in {@code cases.json}. They come from the file headers, and the
 * {@code file} tool and macOS {@code sips} confirm them. This class reaches {@code ImageInfo} through
 * reflection, so the tests compile before the class exists.
 */
class ImageInfoTest {

    /**
     * One row of {@code cases.json}.
     *
     * @param file the file name in {@code images/}
     * @param width the width in pixels
     * @param height the height in pixels
     * @param bitsPerPixel the bits per pixel, alpha included; for palette images, the bits per index
     * @param paletteSize the number of palette entries, or null when the image has no palette
     */
    record Case(String file, long width, long height, int bitsPerPixel, Integer paletteSize) {
        Map<String, Object> expected() {
            return new TreeMap<>(Map.of(
                "width", width,
                "height", height,
                "bitsPerPixel", bitsPerPixel,
                "paletteSize", paletteSize == null ? OptionalInt.empty() : OptionalInt.of(paletteSize)));
        }

        @Override
        public String toString() {
            return file;
        }
    }

    static List<Case> cases() throws IOException {
        try (InputStream in = ImageInfoTest.class.getResourceAsStream("/cases.json")) {
            return List.of(new ObjectMapper().readValue(in, Case[].class));
        }
    }

    @ParameterizedTest
    @MethodSource("cases")
    void readsFile(Case c) throws Throwable {
        assertEquals(c.expected(), inspect(image(c.file())));
    }

    @ParameterizedTest
    @MethodSource("cases")
    void readsZipEntry(Case c, @TempDir Path dir) throws Throwable {
        Path zip = dir.resolve("images.zip");
        try (FileSystem fs = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            Files.copy(image(c.file()), fs.getPath(c.file()));
        }
        try (FileSystem fs = FileSystems.newFileSystem(zip)) {
            assertEquals(c.expected(), inspect(fs.getPath(c.file())));
        }
    }

    /**
     * Moves the IFD of a small BigTIFF to an offset past 4 GiB.
     *
     * <p>The file is sparse on APFS and ext4, so it uses almost no disk space there. A reader that
     * loads the whole file, or that uses 32-bit offsets, fails this test.
     */
    @Test
    void readsIfdPast4GiB(@TempDir Path dir) throws Throwable {
        byte[] small = Files.readAllBytes(image("rgb8-big.tif"));
        long farOffset = 5L << 30;
        int ifdStart = 16;
        int ifdLength = 8 + 10 * 20 + 8;

        Path big = dir.resolve("far-ifd.tif");
        try (RandomAccessFile file = new RandomAccessFile(big.toFile(), "rw")) {
            file.write(small);
            file.seek(8);
            file.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(farOffset).array());
            file.seek(farOffset);
            file.write(small, ifdStart, ifdLength);
        }

        Case expected = new Case("far-ifd.tif", 9, 4, 24, null);
        assertEquals(expected.expected(), inspect(big));
    }

    @Test
    void rejectsText() {
        assertThrows(IOException.class, () -> inspect(image("not-an-image.txt")));
    }

    @Test
    void rejectsMissingFile(@TempDir Path dir) {
        assertThrows(NoSuchFileException.class, () -> inspect(dir.resolve("missing.png")));
    }

    private static Path image(String name) throws URISyntaxException {
        return Path.of(ImageInfoTest.class.getResource("/images/" + name).toURI());
    }

    /** Calls {@code ImageInfo.inspect(path)} and returns the record's components by name. */
    private static Map<String, Object> inspect(Path path) throws Throwable {
        Class<?> type = Class.forName("dev.streampack.imageinfo.ImageInfo");
        Object info;
        try {
            info = type.getMethod("inspect", Path.class).invoke(null, path);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
        Map<String, Object> components = new TreeMap<>();
        for (RecordComponent component : type.getRecordComponents()) {
            components.put(component.getName(), component.getAccessor().invoke(info));
        }
        return components;
    }
}
