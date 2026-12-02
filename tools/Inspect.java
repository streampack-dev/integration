import dev.streampack.imageinfo.ImageInfo;
import java.nio.file.Path;

/**
 * Prints the header values of each image given on the command line.
 *
 * <p>Run it with {@code java -cp <imageinfo jar> tools/Inspect.java <image>...}, or with
 * {@code just inspect <image>}.
 */
public class Inspect {

    /**
     * Prints one line per image.
     *
     * @param args the image paths
     * @throws Exception when an image cannot be read
     */
    public static void main(String[] args) throws Exception {
        for (String arg : args) {
            System.out.println(arg + ": " + ImageInfo.inspect(Path.of(arg)));
        }
    }
}
