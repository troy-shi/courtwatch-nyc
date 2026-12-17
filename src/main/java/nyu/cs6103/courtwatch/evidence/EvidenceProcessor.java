package nyu.cs6103.courtwatch.evidence;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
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

    /** A venue's cover picture: at most 1600 px on the longer side, re-encoded as JPEG without metadata. */
    public void cover(Path source, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Files.write(target, jpegForReading(source, 1600));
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
                return upright(reader.read(0), exifOrientation(file));
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * Phones store a portrait photo as landscape pixels plus an EXIF orientation tag. The tag is dropped when
     * the photo is re-encoded, so the pixels are turned first; otherwise the sheet is read lying on its side.
     */
    static BufferedImage upright(BufferedImage image, int orientation) {
        int w = image.getWidth();
        int h = image.getHeight();
        AffineTransform turn = switch (orientation) {
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
            default -> null;
        };
        if (turn == null) {
            return image;
        }
        boolean sideways = orientation != 3;
        BufferedImage target = new BufferedImage(sideways ? h : w, sideways ? w : h, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.drawImage(image, turn, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /** The EXIF orientation (1-8) of a JPEG, or 1 when the file has none. Only the APP1 header is read. */
    static int exifOrientation(Path file) throws IOException {
        byte[] head;
        try (var in = Files.newInputStream(file)) {
            head = in.readNBytes(128 * 1024);
        }
        ByteBuffer bytes = ByteBuffer.wrap(head);
        if (head.length < 4 || bytes.getShort(0) != (short) 0xFFD8) {
            return 1;
        }
        int at = 2;
        while (at + 4 <= head.length && (head[at] & 0xFF) == 0xFF) {
            int marker = head[at + 1] & 0xFF;
            int length = bytes.getShort(at + 2) & 0xFFFF;
            if (marker == 0xE1 && at + 10 <= head.length && "Exif".equals(new String(head, at + 4, 4, StandardCharsets.US_ASCII))) {
                return orientationTag(bytes, at + 10, Math.min(head.length, at + 2 + length));
            }
            if (marker == 0xDA) {
                break;
            }
            at += 2 + length;
        }
        return 1;
    }

    private static int orientationTag(ByteBuffer bytes, int tiff, int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        bytes.order(bytes.get(tiff) == 'I' ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int ifd = tiff + bytes.getInt(tiff + 4);
        if (ifd < tiff || ifd + 2 > end) {
            return 1;
        }
        int entries = bytes.getShort(ifd) & 0xFFFF;
        for (int i = 0; i < entries && ifd + 2 + 12 * (i + 1) <= end; i++) {
            int entry = ifd + 2 + 12 * i;
            if ((bytes.getShort(entry) & 0xFFFF) == 0x0112) {
                int value = bytes.getShort(entry + 8) & 0xFFFF;
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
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
