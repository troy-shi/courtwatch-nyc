import java.awt.*;
import java.awt.geom.*;
import java.awt.image.*;
import java.io.File;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.regex.*;
import javax.imageio.*;
import javax.imageio.stream.ImageOutputStream;

/**
 * Draws the CourtWatch paper sign-up sheet (same layout as sheet.html / sheet.css) at 150 dpi with today's real QR
 * code, fills in handwritten-looking lines, and turns it into a phone-style photo. For local testing only: the site
 * itself never reads the handwriting, only the QR code.
 *
 * Usage: java SheetPhoto <qr.svg> <entries.txt> <page 1|2> <weekday> <date label> <out.jpg> <seed> [--paper out.png]
 * entries.txt lines: hour(0-23)|court|names|permits|font(0-2)
 */
public class SheetPhoto {
    static final double S = 150.0;              // pixels per inch
    static final double PX = S / 96.0;          // one CSS pixel
    static final int W = (int) (8.5 * S), H = (int) (11 * S);

    public static void main(String[] a) throws Exception {
        String svg = Files.readString(Path.of(a[0]));
        List<String[]> entries = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(a[1]))) {
            if (!line.isBlank() && !line.startsWith("#")) entries.add(line.split("\\|", -1));
        }
        int page = Integer.parseInt(a[2]);
        int[] hours = page == 1 ? range(7, 14) : range(14, 22);
        long seed = Long.parseLong(a[6]);
        BufferedImage paper = paper(svg, entries, hours, page, a[3], a[4], new Random(seed));
        for (int i = 7; i < a.length; i++) if (a[i].equals("--paper")) ImageIO.write(paper, "png", new File(a[i + 1]));
        writeJpeg(photo(paper, new Random(seed * 31 + 7)), new File(a[5]), 0.9f);
    }

    static int[] range(int from, int to) { int[] r = new int[to - from]; for (int i = 0; i < r.length; i++) r[i] = from + i; return r; }

    static Font[] hands() throws Exception {
        Font bradley = Font.createFont(Font.TRUETYPE_FONT, new File("/System/Library/Fonts/Supplemental/Bradley Hand Bold.ttf"));
        Font note = Font.createFonts(new File("/System/Library/Fonts/Noteworthy.ttc"))[0];
        Font marker = Font.createFonts(new File("/System/Library/Fonts/MarkerFelt.ttc"))[0];
        return new Font[] { bradley, note, marker };
    }

    static BufferedImage paper(String svg, List<String[]> entries, int[] hours, int page, String weekday, String dateLabel,
            Random rnd) throws Exception {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, W, H);

        double left = 0.5 * S, top = 0.45 * S, width = 7.5 * S;
        double[] cols = { 0.13, 0.08, 0.56, 0.23 };
        double[] x = new double[5];
        x[0] = left;
        for (int i = 0; i < 4; i++) x[i + 1] = x[i] + cols[i] * width;
        double topH = 0.62 * S, labelH = 0.18 * S;
        int courts = 6;
        double rowH = 7.7 / (hours.length * courts) * S;
        Color dark = new Color(0x22, 0x22, 0x22), light = new Color(0x99, 0x99, 0x99);
        Font helv = new Font("Helvetica", Font.PLAIN, 12);

        // Header row.
        double y = top;
        // Brand cell: the app icon (green square with a ball) and the name.
        g.setColor(new Color(0x16, 0x2a, 0x1d));
        double icon = 0.36 * S, ix = x[0] + (x[1] - x[0] - icon) / 2, iy = y + 0.09 * S;
        g.fill(new RoundRectangle2D.Double(ix, iy, icon, icon, 14, 14));
        g.setColor(new Color(0xc8, 0xf0, 0x3c));
        g.fill(new Ellipse2D.Double(ix + icon * 0.22, iy + icon * 0.22, icon * 0.56, icon * 0.56));
        g.setColor(dark);
        g.setFont(helv.deriveFont(Font.BOLD, (float) (8 * PX)));
        centered(g, "CourtWatch", x[0], x[1], iy + icon + 14 * PX);
        g.setFont(helv.deriveFont(Font.BOLD, (float) (21 * PX)));
        g.drawString("COURTWATCH NYC SIGN-UP SHEET", (float) (x[1] + 0.08 * S), (float) (y + 0.31 * S));
        g.setFont(helv.deriveFont(Font.BOLD, (float) (11 * PX)));
        float rx = (float) (x[1] + 0.08 * S), ry = (float) (y + 0.49 * S);
        g.drawString("Fort Greene Park", rx, ry);
        rx += g.getFontMetrics().stringWidth("Fort Greene Park");
        g.setFont(helv.deriveFont(Font.ITALIC, (float) (11 * PX)));
        g.drawString(" · Only sign up for 1 session per day: 1 hr of singles or 2 hrs of doubles.", rx, ry);
        g.setFont(helv.deriveFont(Font.BOLD, (float) (16 * PX)));
        centered(g, weekday.toUpperCase(), x[3], x[4], y + 0.28 * S);
        centered(g, dateLabel.toUpperCase(), x[3], x[4], y + 0.50 * S);
        g.setStroke(new BasicStroke((float) (2 * PX)));
        g.setColor(dark);
        g.draw(new Rectangle2D.Double(x[0], y, x[1] - x[0], topH));
        g.draw(new Rectangle2D.Double(x[1], y, x[3] - x[1], topH));
        g.draw(new Rectangle2D.Double(x[3], y, x[4] - x[3], topH));
        y += topH;

        // Column labels.
        g.setFont(helv.deriveFont(Font.BOLD, (float) (10 * PX)));
        String[] labels = { "", "COURT #", "NAMES OF PLAYERS", "PERMIT #" };
        for (int i = 0; i < 4; i++) {
            g.drawString(labels[i], (float) (x[i] + 0.05 * S), (float) (y + labelH * 0.72));
            g.draw(new Rectangle2D.Double(x[i], y, x[i + 1] - x[i], labelH));
        }
        y += labelH;

        // Hour blocks.
        double tableTop = y;
        Map<String, Double> rowY = new HashMap<>();
        for (int h = 0; h < hours.length; h++) {
            boolean shade = h % 2 == 1;
            double blockTop = y;
            if (shade) {
                g.setColor(new Color(0xdc, 0xdc, 0xdc));
                g.fill(new Rectangle2D.Double(x[1], y, x[4] - x[1], rowH * courts));
                g.setColor(new Color(0xca, 0xca, 0xca));
                g.fill(new Rectangle2D.Double(x[0], y, x[1] - x[0], rowH * courts));
            }
            g.setStroke(new BasicStroke((float) (1.5 * PX)));
            for (int c = 0; c < courts; c++) {
                rowY.put(hours[h] + ":" + (c + 1), y);
                g.setColor(light);
                for (int i = 1; i < 4; i++) g.draw(new Rectangle2D.Double(x[i], y, x[i + 1] - x[i], rowH));
                g.setColor(dark);
                g.setFont(helv.deriveFont((float) (9 * PX)));
                centered(g, String.valueOf(c + 1), x[1], x[2], y + rowH * 0.68);
                y += rowH;
            }
            g.setColor(dark);
            g.setStroke(new BasicStroke((float) (2 * PX)));
            g.draw(new Rectangle2D.Double(x[0], blockTop, x[1] - x[0], rowH * courts));
            g.draw(new Line2D.Double(x[1], blockTop, x[4], blockTop));
            int hr = hours[h];
            String label = (hr % 12 == 0 ? 12 : hr % 12) + (hr < 12 ? "a" : "p");
            g.setFont(helv.deriveFont((float) (36 * PX)));
            centered(g, label, x[0], x[1], blockTop + rowH * courts / 2 + 18 * PX);
        }
        g.setStroke(new BasicStroke((float) (2 * PX)));
        g.draw(new Rectangle2D.Double(x[0], top, width, y - top));

        // Footer: QR code, instructions, page number.
        double fy = y + 0.1 * S, qr = 1.35 * S;
        drawQr(g, svg, x[0], fy, qr);
        g.setColor(dark);
        g.setFont(helv.deriveFont((float) (11 * PX)));
        double tx0 = x[0] + qr + 0.2 * S, tx1 = x[4] - 0.4 * S, mid = fy + qr / 2;
        centered(g, "Report your booking: scan this code, then send a photo of this sheet with the whole QR code in view.", tx0, tx1, mid);
        centered(g, "This code is for this date only. See which courts are signed up: 77-113-144-116.sslip.io", tx0, tx1, mid + 17 * PX);
        g.drawString(String.valueOf(page), (float) (x[4] - 0.15 * S), (float) mid);

        // Handwriting.
        Font[] hands = hands();
        Color[] inks = { new Color(0x1b, 0x2f, 0x8a), new Color(0x22, 0x22, 0x2a), new Color(0x1d, 0x3d, 0x9e) };
        for (String[] e : entries) {
            Double ry0 = rowY.get(Integer.parseInt(e[0]) + ":" + Integer.parseInt(e[1]));
            if (ry0 == null) continue;
            int f = Integer.parseInt(e[4].trim());
            Font hand = hands[f].deriveFont((float) (rowH * (f == 0 ? 0.92 : 0.82)));
            Color ink = inks[rnd.nextInt(inks.length)];
            double nx = x[2] + 0.1 * S + rnd.nextInt(18), px = x[3] + 0.06 * S + rnd.nextInt(8);
            scrawl(g, e[2], fit(g, hand, e[2], x[3] - nx - 12), ink, nx, ry0 + rowH * 0.8, rnd);
            scrawl(g, e[3], fit(g, hand, e[3], x[4] - px - 10), ink, px, ry0 + rowH * 0.8, rnd);
        }
        g.dispose();
        return img;
    }

    /** Text with a small tilt and wobbling letters, like a pen on a clipboard. */
    static void scrawl(Graphics2D g, String text, Font font, Color ink, double x, double baseline, Random rnd) {
        AffineTransform saved = g.getTransform();
        g.rotate(Math.toRadians(rnd.nextGaussian() * 0.9), x, baseline);
        g.setColor(ink);
        double cx = x;
        for (char ch : text.toCharArray()) {
            Font letter = font.deriveFont(AffineTransform.getRotateInstance(Math.toRadians(rnd.nextGaussian() * 2.5)));
            g.setFont(letter);
            g.drawString(String.valueOf(ch), (float) cx, (float) (baseline + rnd.nextGaussian() * 0.9));
            cx += g.getFontMetrics(font).charWidth(ch) * (0.96 + rnd.nextDouble() * 0.08);
        }
        g.setTransform(saved);
    }

    /** Smaller writing when the line would run past its box, as people squeeze long permit numbers in. */
    static Font fit(Graphics2D g, Font font, String text, double room) {
        double w = g.getFontMetrics(font).stringWidth(text) * 1.02;
        return w <= room ? font : font.deriveFont((float) (font.getSize2D() * room / w));
    }

    static void centered(Graphics2D g, String s, double x0, double x1, double baseline) {
        int w = g.getFontMetrics().stringWidth(s);
        g.drawString(s, (float) ((x0 + x1 - w) / 2), (float) baseline);
    }

    static void drawQr(Graphics2D g, String svg, double x, double y, double size) {
        int n = Integer.parseInt(svg.replaceAll("(?s).*viewBox=\"0 0 (\\d+).*", "$1"));
        double u = size / n;
        g.setColor(Color.WHITE);
        g.fill(new Rectangle2D.Double(x, y, size, size));
        g.setColor(Color.BLACK);
        Matcher m = Pattern.compile("M(\\d+) (\\d+)h1").matcher(svg);
        while (m.find()) {
            g.fill(new Rectangle2D.Double(x + Integer.parseInt(m.group(1)) * u, y + Integer.parseInt(m.group(2)) * u, u + 0.3, u + 0.3));
        }
    }

    /** The sheet on a park bench, shot a little off-axis, with uneven light and sensor noise. */
    static BufferedImage photo(BufferedImage paper, Random rnd) {
        int pw = 1500, ph = 2000;
        BufferedImage out = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // Green-painted wood board behind the sheet.
        g.setPaint(new GradientPaint(0, 0, new Color(0x3d, 0x52, 0x45), pw, ph, new Color(0x26, 0x36, 0x2d)));
        g.fillRect(0, 0, pw, ph);
        for (int i = 0; i < 9; i++) {
            g.setColor(new Color(0, 0, 0, 40));
            int by = i * ph / 9 + rnd.nextInt(20);
            g.fillRect(0, by, pw, 3);
        }
        double scale = 1380.0 / paper.getWidth();
        double angle = Math.toRadians((rnd.nextBoolean() ? 1 : -1) * (1.2 + rnd.nextDouble() * 1.6));
        AffineTransform t = new AffineTransform();
        t.translate(pw / 2.0, ph / 2.0 + 10);
        t.rotate(angle);
        t.scale(scale, scale);
        t.translate(-paper.getWidth() / 2.0, -paper.getHeight() / 2.0);
        // Soft shadow under the paper.
        Shape outline = t.createTransformedShape(new Rectangle2D.Double(0, 0, paper.getWidth(), paper.getHeight()));
        for (int i = 14; i > 0; i--) {
            g.setColor(new Color(0, 0, 0, 10));
            g.fill(AffineTransform.getTranslateInstance(i * 0.9, i * 1.3).createTransformedShape(outline));
        }
        // Paper, mapped pixel by pixel (Java2D's own rotated drawImage leaves seams on an image this large).
        warp(out, paper, t);
        // Four tacks holding it up.
        double[][] corners = { { 30, 30 }, { paper.getWidth() - 30, 30 }, { 30, paper.getHeight() - 30 }, { paper.getWidth() - 30, paper.getHeight() - 30 } };
        for (double[] c : corners) {
            Point2D p = t.transform(new Point2D.Double(c[0], c[1]), null);
            g.setColor(new Color(0xb3, 0x2b, 0x2b));
            g.fill(new Ellipse2D.Double(p.getX() - 9, p.getY() - 9, 18, 18));
            g.setColor(new Color(255, 255, 255, 120));
            g.fill(new Ellipse2D.Double(p.getX() - 4, p.getY() - 6, 6, 5));
        }
        // Daylight falling off toward one corner, plus a faint shadow band from the phone.
        g.setPaint(new RadialGradientPaint(new Point2D.Double(pw * (0.35 + rnd.nextDouble() * 0.3), ph * 0.35), pw * 1.05f,
                new float[] { 0f, 1f }, new Color[] { new Color(255, 248, 230, 25), new Color(20, 20, 30, 95) }));
        g.fillRect(0, 0, pw, ph);
        g.setPaint(new GradientPaint(0, ph * 0.72f, new Color(0, 0, 0, 0), 0, ph, new Color(0, 0, 0, 45)));
        g.fillRect(0, 0, pw, ph);
        g.dispose();
        // Slight lens softness and sensor noise.
        float k = 1f / 16f;
        BufferedImage soft = new ConvolveOp(new Kernel(3, 3, new float[] { k, 2 * k, k, 2 * k, 4 * k, 2 * k, k, 2 * k, k }),
                ConvolveOp.EDGE_NO_OP, null).filter(out, null);
        for (int yy = 0; yy < ph; yy++) for (int xx = 0; xx < pw; xx++) {
            int rgb = soft.getRGB(xx, yy), n = (int) (rnd.nextGaussian() * 4);
            int r = clamp(((rgb >> 16) & 255) + n + 2), gg = clamp(((rgb >> 8) & 255) + n), b = clamp((rgb & 255) + n - 3);
            soft.setRGB(xx, yy, (r << 16) | (gg << 8) | b);
        }
        return soft;
    }

    static int clamp(int v) { return Math.max(0, Math.min(255, v)); }

    /** Bilinear inverse mapping of src into dst through t; pixels outside the paper keep the background. */
    static void warp(BufferedImage dst, BufferedImage src, AffineTransform t) {
        AffineTransform inv;
        try { inv = t.createInverse(); } catch (NoninvertibleTransformException e) { throw new IllegalStateException(e); }
        int sw = src.getWidth(), sh = src.getHeight();
        int[] s = src.getRGB(0, 0, sw, sh, null, 0, sw);
        double[] p = new double[2];
        for (int y = 0; y < dst.getHeight(); y++) for (int x = 0; x < dst.getWidth(); x++) {
            p[0] = x + 0.5; p[1] = y + 0.5;
            inv.transform(p, 0, p, 0, 1);
            double fx = p[0] - 0.5, fy = p[1] - 0.5;
            if (fx < 0 || fy < 0 || fx >= sw - 1 || fy >= sh - 1) continue;
            int x0 = (int) fx, y0 = (int) fy;
            double ax = fx - x0, ay = fy - y0;
            int c00 = s[y0 * sw + x0], c10 = s[y0 * sw + x0 + 1], c01 = s[(y0 + 1) * sw + x0], c11 = s[(y0 + 1) * sw + x0 + 1];
            int rgb = 0;
            for (int sh8 = 16; sh8 >= 0; sh8 -= 8) {
                double v = ((c00 >> sh8) & 255) * (1 - ax) * (1 - ay) + ((c10 >> sh8) & 255) * ax * (1 - ay)
                        + ((c01 >> sh8) & 255) * (1 - ax) * ay + ((c11 >> sh8) & 255) * ax * ay;
                rgb |= clamp((int) Math.round(v)) << sh8;
            }
            dst.setRGB(x, y, rgb);
        }
    }

    static void writeJpeg(BufferedImage img, File file, float quality) throws Exception {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpg").next();
        ImageWriteParam p = writer.getDefaultWriteParam();
        p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        p.setCompressionQuality(quality);
        try (ImageOutputStream os = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(os);
            writer.write(null, new IIOImage(img, null, null), p);
        }
        writer.dispose();
    }
}
