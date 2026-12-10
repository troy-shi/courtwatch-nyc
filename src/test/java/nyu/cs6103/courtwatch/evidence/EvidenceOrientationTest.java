package nyu.cs6103.courtwatch.evidence;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A phone's portrait photo (landscape pixels plus EXIF orientation 6) is turned upright before it is read. */
class EvidenceOrientationTest {

    @TempDir
    Path dir;

    @Test
    void aPortraitPhoneJpegIsReadUpright() throws Exception {
        // 40 x 20 pixels as stored by the camera, with a red block at the top-left.
        BufferedImage stored = new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 10; y++) {
                stored.setRGB(x, y, Color.RED.getRGB());
            }
        }
        Path photo = dir.resolve("portrait.jpg");
        Files.write(photo, withOrientation(stored, 6));

        assertThat(EvidenceProcessor.exifOrientation(photo)).isEqualTo(6);
        BufferedImage upright = EvidenceProcessor.readBounded(photo);
        assertThat(upright.getWidth()).isEqualTo(20);
        assertThat(upright.getHeight()).isEqualTo(40);
        // Turned 90 degrees clockwise, the top-left corner ends up at the top-right.
        assertThat(new Color(upright.getRGB(15, 4)).getRed()).isGreaterThan(200);
        assertThat(new Color(upright.getRGB(4, 4)).getRed()).isLessThan(100);
    }

    @Test
    void aPhotoWithoutOrientationIsLeftAsItIs() throws Exception {
        Path photo = dir.resolve("plain.png");
        ImageIO.write(new BufferedImage(30, 10, BufferedImage.TYPE_INT_RGB), "png", photo.toFile());
        assertThat(EvidenceProcessor.exifOrientation(photo)).isEqualTo(1);
        assertThat(EvidenceProcessor.readBounded(photo).getWidth()).isEqualTo(30);
    }

    /** A JPEG with a minimal big-endian EXIF block holding only the orientation tag. */
    private static byte[] withOrientation(BufferedImage image, int orientation) throws Exception {
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", jpeg);
        byte[] plain = jpeg.toByteArray();
        byte[] exif = {
                'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 42, 0, 0, 0, 8,
                0, 1,
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0,
                0, 0, 0, 0 };
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(plain, 0, 2);
        out.write(0xFF);
        out.write(0xE1);
        out.write((exif.length + 2) >> 8);
        out.write((exif.length + 2) & 0xFF);
        out.write(exif);
        out.write(plain, 2, plain.length - 2);
        return out.toByteArray();
    }
}
