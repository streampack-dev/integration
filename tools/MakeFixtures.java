import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/**
 * Writes the small test images in {@code src/test/resources/images}.
 *
 * <p>Run it with {@code java tools/MakeFixtures.java <output-directory>}. It needs only the JDK.
 * ImageIO writes PNG, GIF, JPEG and classic TIFF. ImageIO cannot write BigTIFF, so this program
 * writes the BigTIFF files byte by byte.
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

        write(rgb(3, 2, BufferedImage.TYPE_3BYTE_BGR), "png", out.resolve("rgb8.png"));
        write(rgb(4, 5, BufferedImage.TYPE_4BYTE_ABGR), "png", out.resolve("rgba8.png"));
        write(rgb(6, 7, BufferedImage.TYPE_USHORT_GRAY), "png", out.resolve("gray16.png"));
        write(indexed(5, 3, 4), "png", out.resolve("indexed4.png"));
        write(indexed(7, 9, 16), "gif", out.resolve("palette16.gif"));
        write(rgb(16, 8, BufferedImage.TYPE_3BYTE_BGR), "jpeg", out.resolve("rgb8.jpg"));
        write(rgb(8, 16, BufferedImage.TYPE_BYTE_GRAY), "jpeg", out.resolve("gray8.jpg"));
        write(rgb(10, 11, BufferedImage.TYPE_3BYTE_BGR), "tiff", out.resolve("rgb8.tif"));
        write(indexed(12, 13, 16), "tiff", out.resolve("palette16.tif"));
        Files.write(out.resolve("rgb8-big.tif"), bigTiff(9, 4, 8));
        Files.write(out.resolve("rgb16-big.tif"), bigTiff(5, 6, 16));
        Files.writeString(out.resolve("not-an-image.txt"), "This file is text, not an image.\n");
    }

    private static void write(BufferedImage image, String format, Path file) throws IOException {
        if (!ImageIO.write(image, format, file.toFile())) {
            throw new IOException("No ImageIO writer for " + format + " and this image type");
        }
    }

    /** Returns an image of the given type, filled with a gradient so that it has several colors. */
    private static BufferedImage rgb(int width, int height, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, 0xFF000000 | (x * 40) << 16 | (y * 40) << 8 | 0x80);
            }
        }
        return image;
    }

    /** Returns an indexed image whose palette has exactly {@code colors} entries. */
    private static BufferedImage indexed(int width, int height, int colors) {
        byte[] red = new byte[colors];
        byte[] green = new byte[colors];
        byte[] blue = new byte[colors];
        for (int i = 0; i < colors; i++) {
            red[i] = (byte) (i * 255 / (colors - 1));
            green[i] = (byte) (255 - i * 255 / (colors - 1));
            blue[i] = (byte) (i * 16);
        }
        int bits = Integer.numberOfTrailingZeros(colors);
        IndexColorModel model = new IndexColorModel(bits, colors, red, green, blue);
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY, model);
        if (bits > 4) {
            image = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_INDEXED, model);
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.getRaster().setSample(x, y, 0, (x + y) % colors);
            }
        }
        return image;
    }

    /**
     * Returns an uncompressed, little-endian, single-strip RGB BigTIFF.
     *
     * <p>Layout: a 16-byte header, one IFD at offset 16, then the pixel data.
     *
     * @param bitsPerSample 8 or 16
     */
    private static byte[] bigTiff(int width, int height, int bitsPerSample) {
        final short SHORT = 3, LONG = 4, LONG8 = 16;
        int entries = 10;
        int ifdSize = 8 + entries * 20 + 8;
        long dataOffset = 16 + ifdSize;
        int dataSize = width * height * 3 * bitsPerSample / 8;

        ByteBuffer b = ByteBuffer.allocate((int) dataOffset + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        b.put((byte) 'I').put((byte) 'I').putShort((short) 43).putShort((short) 8).putShort((short) 0);
        b.putLong(16);

        b.putLong(entries);
        entry(b, 256, LONG, 1, width);
        entry(b, 257, LONG, 1, height);
        // Three SHORT values fit inline in the 8-byte value field.
        b.putShort((short) 258).putShort(SHORT).putLong(3)
            .putShort((short) bitsPerSample).putShort((short) bitsPerSample).putShort((short) bitsPerSample)
            .putShort((short) 0);
        entry(b, 259, SHORT, 1, 1);
        entry(b, 262, SHORT, 1, 2);
        entry(b, 273, LONG8, 1, dataOffset);
        entry(b, 277, SHORT, 1, 3);
        entry(b, 278, LONG, 1, height);
        entry(b, 279, LONG8, 1, dataSize);
        entry(b, 284, SHORT, 1, 1);
        b.putLong(0);

        for (int i = 0; i < width * height * 3; i++) {
            if (bitsPerSample == 8) {
                b.put((byte) (i * 7));
            } else {
                b.putShort((short) (i * 1031));
            }
        }
        return b.array();
    }

    /** Writes one 20-byte BigTIFF IFD entry with a single value stored inline. */
    private static void entry(ByteBuffer b, int tag, short type, long count, long value) {
        b.putShort((short) tag).putShort(type).putLong(count);
        if (type == 3) {
            b.putShort((short) value).putShort((short) 0).putInt(0);
        } else if (type == 4) {
            b.putInt((int) value).putInt(0);
        } else {
            b.putLong(value);
        }
    }
}
