package nyu.cs6103.courtwatch.support;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import nyu.cs6103.courtwatch.ocr.DemoOcrEngine;

/** Builds synthetic sheet photos. No real sheet or person is used anywhere in the tests. */
public final class SyntheticPhotos {

    private SyntheticPhotos() {
    }

    /** A PNG whose demo text layer says the given entry, as the demo OCR engine expects, without an on-site code. */
    public static byte[] entry(String name, String permit, int court, String time, double confidence) {
        return entry(name, permit, court, time, confidence, null);
    }

    /** The same, with the on-site code written next to the entry. */
    public static byte[] entry(String name, String permit, int court, String time, double confidence, String code) {
        String text = "name=" + name + ";permit=" + permit + ";court=" + court + ";time=" + time
                + (code != null ? ";code=" + code : "") + ";confidence=" + confidence;
        return withTextChunk(plainPng(name + " " + permit), DemoOcrEngine.KEYWORD, text);
    }

    /** A PNG with no text layer, like a real camera photo the demo engine cannot read. */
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
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /** Inserts a tEXt chunk right after the 8-byte signature and the 25-byte IHDR chunk. */
    static byte[] withTextChunk(byte[] png, String keyword, String text) {
        byte[] data = (keyword + "\0" + text).getBytes(StandardCharsets.ISO_8859_1);
        byte[] type = "tEXt".getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(type);
        crc.update(data);
        ByteBuffer chunk = ByteBuffer.allocate(12 + data.length);
        chunk.putInt(data.length).put(type).put(data).putInt((int) crc.getValue());

        int insertAt = 8 + 25;
        byte[] result = new byte[png.length + chunk.capacity()];
        System.arraycopy(png, 0, result, 0, insertAt);
        System.arraycopy(chunk.array(), 0, result, insertAt, chunk.capacity());
        System.arraycopy(png, insertAt, result, insertAt + chunk.capacity(), png.length - insertAt);
        return result;
    }
}
