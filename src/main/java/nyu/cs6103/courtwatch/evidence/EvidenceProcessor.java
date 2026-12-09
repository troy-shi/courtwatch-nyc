package nyu.cs6103.courtwatch.evidence;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.springframework.stereotype.Component;

/**
 * Re-encodes evidence from raw pixels. Writing a fresh image drops EXIF data such as the GPS
 * position and camera details, so only the processed copy is ever served.
 */
@Component
public class EvidenceProcessor {

    private static final int THUMBNAIL_WIDTH = 320;
    /** A phone photo is about 12 megapixels; anything far larger is refused before decoding. */
    static final long MAX_PIXELS = 50_000_000L;

    public record Processed(String processedName, String thumbnailName) {
    }

    private final EvidenceStorage storage;

    public EvidenceProcessor(EvidenceStorage storage) {
        this.storage = storage;
    }

    public Processed process(String storageName) throws IOException {
        BufferedImage source = readBounded(storage.resolve("original", storageName));
        String base = storageName.substring(0, storageName.lastIndexOf('.'));
        String processedName = base + ".png";
        String thumbnailName = base + "_thumb.png";

        BufferedImage clean = copy(source, source.getWidth(), source.getHeight());
        write(clean, storage.resolve("processed", processedName));

        int height = Math.max(1, Math.round((float) source.getHeight() * THUMBNAIL_WIDTH / source.getWidth()));
        BufferedImage thumbnail = copy(source, Math.min(THUMBNAIL_WIDTH, source.getWidth()),
                source.getWidth() <= THUMBNAIL_WIDTH ? source.getHeight() : height);
        write(thumbnail, storage.resolve("processed", thumbnailName));
        return new Processed(processedName, thumbnailName);
    }

    /** A square profile picture: center crop, scaled to 256 px, re-encoded as PNG without metadata. */
    public void avatar(Path source, Path target) throws IOException {
        BufferedImage image = readBounded(source);
        int side = Math.min(image.getWidth(), image.getHeight());
        BufferedImage square = image.getSubimage((image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side);
        write(copy(square, Math.min(256, side), Math.min(256, side)), target);
    }

    /** The photo as a JPEG whose longer side is at most maxSide, without metadata: small enough to send for reading. */
    public static byte[] jpegForReading(Path file, int maxSide) throws IOException {
        BufferedImage source = readBounded(file);
        double scale = Math.min(1.0, (double) maxSide / Math.max(source.getWidth(), source.getHeight()));
        BufferedImage scaled = copy(source, Math.max(1, (int) Math.round(source.getWidth() * scale)),
                Math.max(1, (int) Math.round(source.getHeight() * scale)));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(scaled, "jpg", out)) {
            throw new IOException("No JPEG writer available");
        }
        return out.toByteArray();
    }

    /**
     * Reads the declared size from the header first, so a small file that claims huge dimensions
     * (a decompression bomb) is rejected instead of exhausting memory.
     */
    public static BufferedImage readBounded(Path file) throws IOException {
        try (ImageInputStream input = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = input == null ? null : ImageIO.getImageReaders(input);
            if (readers == null || !readers.hasNext()) {
                throw new IOException("Unreadable image");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels > MAX_PIXELS) {
                    throw new IOException("Image is too large (" + reader.getWidth(0) + "x" + reader.getHeight(0) + ")");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage copy(BufferedImage source, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static void write(BufferedImage image, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        if (!ImageIO.write(image, "png", target.toFile())) {
            throw new IOException("No PNG writer available");
        }
    }
}
