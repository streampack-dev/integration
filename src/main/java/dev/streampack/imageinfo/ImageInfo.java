package dev.streampack.imageinfo;

import dev.streampack.imageinfo.ffi.ByteSource;
import dev.streampack.imageinfo.ffi.ImageHeader;
import dev.streampack.imageinfo.ffi.ImageInfoNative;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalInt;

/**
 * The size and color depth of an image, read from its header.
 *
 * <p>The color count is what the format declares. It is not a count of the colors that the pixels
 * use. For a palette image it is {@link #paletteSize()}. For other images it is 2 to the power of
 * {@link #bitsPerPixel()}.
 *
 * @param width the width in pixels
 * @param height the height in pixels
 * @param bitsPerPixel the bits per pixel, alpha included; for a palette image, the bits per index
 * @param paletteSize the number of palette entries; empty when the image has no palette
 */
public record ImageInfo(long width, long height, int bitsPerPixel, OptionalInt paletteSize) {

    /**
     * Reads the header of a PNG, GIF, JPEG, TIFF or BigTIFF image.
     *
     * <p>Only the header is read, so the file size does not matter. The path can be on any file
     * system that supports {@link Files#newByteChannel(Path, java.nio.file.OpenOption...)}. The
     * native code reads the bytes through that channel.
     *
     * @param path the image; must not be null
     * @return the header values
     * @throws java.nio.file.NoSuchFileException when the file does not exist
     * @throws IOException when the file cannot be read, the format is not supported, or the header
     *     is damaged
     */
    public static ImageInfo inspect(Path path) throws IOException {
        try (SeekableByteChannel channel = Files.newByteChannel(path)) {
            ChannelSource source = new ChannelSource(channel);
            ImageHeader header;
            try {
                header = ImageInfoNative.inspect(source);
            } catch (RuntimeException e) {
                if (source.failure != null) {
                    source.failure.addSuppressed(e);
                    throw source.failure;
                }
                throw new IOException(path + ": " + e.getMessage(), e);
            }
            if (source.failure != null) {
                throw source.failure;
            }
            return new ImageInfo(
                header.width(),
                header.height(),
                header.bitsPerPixel(),
                header.paletteSize().map(OptionalInt::of).orElse(OptionalInt.empty()));
        }
    }

    /**
     * Gives the native code random access to a channel.
     *
     * <p>A callback cannot throw a checked exception through the native code. So a read error
     * ends the data (an empty result) and is kept in {@link #failure}, and {@code inspect} throws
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
