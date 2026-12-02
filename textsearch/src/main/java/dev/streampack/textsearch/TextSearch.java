package dev.streampack.textsearch;

import dev.streampack.textsearch.ffi.ByteSource;
import dev.streampack.textsearch.ffi.SearchError;
import dev.streampack.textsearch.ffi.TextSearchNative;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Searches a file for a regular expression, line by line, in Rust.
 *
 * <p>This is a brute-force search for one pattern. It shows how a second, unrelated module reuses
 * the build. A search for many patterns, with a scan plan or content extraction, needs a
 * different design.
 */
public final class TextSearch {

    private TextSearch() {}

    /**
     * Reports each line of the file that contains the pattern, in file order.
     *
     * <p>The pattern uses Rust regex syntax, not {@link java.util.regex.Pattern}. {@code (?i)} makes
     * it case-insensitive. The file is searched as text, NUL bytes included. The file can be of
     * any size and on any file system that supports
     * {@link Files#newByteChannel(Path, java.nio.file.OpenOption...)}.
     *
     * @param path the file; must not be null
     * @param pattern the regular expression; must not be null
     * @param maxMatches the most lines to report; must be at least 1
     * @param onMatch called once per matching line, on the calling thread; must not be null.
     *     An exception that it throws stops the search and reaches the caller.
     * @throws IllegalArgumentException when the pattern is not valid, or maxMatches is less than 1
     * @throws java.nio.file.NoSuchFileException when the file does not exist
     * @throws IOException when the file cannot be read
     */
    public static void search(Path path, String pattern, int maxMatches, Consumer<Match> onMatch)
            throws IOException {
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(onMatch, "onMatch");
        if (maxMatches < 1) {
            throw new IllegalArgumentException("maxMatches must be at least 1, not " + maxMatches);
        }
        try (SeekableByteChannel channel = Files.newByteChannel(path)) {
            ChannelSource source = new ChannelSource(channel);
            try {
                TextSearchNative.search(source, pattern, maxMatches,
                    found -> onMatch.accept(new Match(found.lineNumber(), found.byteOffset(), found.line())));
            } catch (SearchError.InvalidPattern e) {
                throw new IllegalArgumentException(e.message, e);
            } catch (SearchError e) {
                if (source.failure != null) {
                    source.failure.addSuppressed(e);
                    throw source.failure;
                }
                throw new IOException(path + ": " + e.getMessage(), e);
            }
            if (source.failure != null) {
                throw source.failure;
            }
        }
    }

    /**
     * Gives the native code random access to a channel. A copy of the class in {@code imageinfo}.
     *
     * <p>A callback cannot throw a checked exception through the native code. So a read error
     * ends the data (an empty result) and is kept in {@link #failure}, and {@code search} throws
     * it after the native call returns.
     */
    private static final class ChannelSource implements ByteSource {
        /** The largest read per callback. The native reader accepts short reads. */
        private static final int MAX_READ = 1 << 20;

        private final SeekableByteChannel channel;
        private IOException failure;

        ChannelSource(SeekableByteChannel channel) {
            this.channel = channel;
        }

        @Override
        public long size() {
            try {
                return channel.size();
            } catch (IOException e) {
                failure = e;
                return 0;
            }
        }

        @Override
        public byte[] readAt(long position, int length) {
            try {
                ByteBuffer buffer = ByteBuffer.allocate(Math.min(length, MAX_READ));
                channel.position(position);
                while (buffer.hasRemaining() && channel.read(buffer) >= 0) {
                    // Read until the buffer is full or the channel ends.
                }
                byte[] bytes = new byte[buffer.position()];
                buffer.flip().get(bytes);
                return bytes;
            } catch (IOException e) {
                failure = e;
                return new byte[0];
            }
        }
    }
}
