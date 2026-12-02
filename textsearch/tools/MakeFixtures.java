import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes the small test files in {@code src/test/resources/files}.
 *
 * <p>Run it with {@code java tools/MakeFixtures.java <output-directory>}. It needs only the JDK.
 * The files are written byte by byte, so that Git line-ending rules and editors cannot change them.
 */
public class MakeFixtures {

    /**
     * Writes every fixture into the given directory.
     *
     * @param args one argument: the output directory, which is created when it does not exist
     * @throws IOException when a file cannot be written
     */
    public static void main(String[] args) throws IOException {
        Path out = Path.of(args[0]);
        Files.createDirectories(out);

        // English and Hebrew lines, LF line endings. "שלום עולם" means "hello world".
        write(out.resolve("notes.txt"), utf8(
            "The quick brown fox\n"
                + "שלום עולם\n"
                + "jumps over the lazy dog\n"
                + "Fox and dog: שלום\n"));

        write(out.resolve("crlf.txt"), utf8("first line\r\nsecond fox\r\n"));

        // NUL bytes, as in a binary file. The search treats the file as text.
        write(out.resolve("binary.bin"), bytes(utf8("header"), new byte[] {0, 0, 0}, utf8("\nfox in binary\n"),
            new byte[] {0}, utf8("end\n")));

        // 0xFF is never valid in UTF-8.
        write(out.resolve("invalid-utf8.txt"), bytes(utf8("bad "), new byte[] {(byte) 0xFF},
            utf8(" byte fox\nclean line\n")));
    }

    private static void write(Path file, byte[] content) throws IOException {
        Files.write(file, content);
    }

    private static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] bytes(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }
}
