package nyu.cs6103.courtwatch.support;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/** Builds synthetic sheet photos. No real sheet or person is used anywhere in the tests. */
public final class SyntheticPhotos {

    private SyntheticPhotos() {
    }

    /** A PNG of a sheet whose printed QR code says the given text, next to a handwritten-looking row. */
    public static byte[] sheet(String qrText) {
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(qrText, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, 4));
        } catch (WriterException exception) {
            throw new IllegalArgumentException(exception);
        }
        int unit = 6;
        BufferedImage image = new BufferedImage(600, 800, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 600, 800);
        graphics.setColor(Color.BLACK);
        graphics.drawString("Court 1   Avery Test   TEST-1001", 20, 60);
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                if (matrix.get(x, y)) {
                    graphics.fillRect(20 + x * unit, 500 + y * unit, unit, unit);
                }
            }
        }
        graphics.dispose();
        return png(image);
    }

    /** A file that starts like a PNG but cannot be decoded, so processing fails. */
    public static byte[] broken() {
        byte[] png = plainPng("broken");
        return java.util.Arrays.copyOf(png, 60);
    }

    /** A photo without any QR code, like a close-up of handwriting. */
    public static byte[] unreadable() {
        return plainPng("handwriting");
    }

    public static byte[] plainPng(String label) {
        BufferedImage image = new BufferedImage(240, 80, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 240, 80);
        graphics.setColor(Color.BLACK);
        graphics.drawString(label, 10, 40);
        graphics.dispose();
        return png(image);
    }

    private static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
