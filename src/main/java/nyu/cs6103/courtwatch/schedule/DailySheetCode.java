package nyu.cs6103.courtwatch.schedule;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.ReaderException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;

/**
 * The QR code printed on a venue's paper sheet for one day. It opens the report page and carries a token signed with
 * a server secret, so a photo of the sheet shows which venue and day it belongs to: a photo of an older sheet or of
 * another venue's sheet does not pass, and nobody can print a valid code without the secret. Sheets for later days
 * can be printed in advance.
 */
@Component
public class DailySheetCode {

    private static final int TOKEN_LENGTH = 16;
    /** Large phone photos are scaled down first; a printed code still spans hundreds of pixels at this size. */
    private static final int MAX_SIDE = 2400;
    private static final String FOREIGN = "The QR code in the photo is not from a CourtWatch sheet.";

    private final SecretKeySpec key;

    public DailySheetCode(CourtWatchProperties properties) {
        if (properties.sheetSecret() == null || properties.sheetSecret().isBlank()) {
            throw new IllegalArgumentException("COURTWATCH_SHEET_SECRET must not be blank");
        }
        this.key = new SecretKeySpec(properties.sheetSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public String token(String venueSlug, LocalDate date) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] digest = mac.doFinal(("sheet:" + venueSlug + ":" + date).getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, TOKEN_LENGTH);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HmacSHA256 is part of every Java runtime", impossible);
        }
    }

    /** What the QR code says: the report page for this venue, with the day and its token. */
    public String link(String baseUrl, String venueSlug, LocalDate date) {
        return baseUrl.replaceAll("/+$", "") + "/report.html?v=" + venueSlug + "&d=" + date + "&t=" + token(venueSlug, date);
    }

    /** Null when the text is this venue's code for that day; otherwise the reason, worded for the player. */
    public String problem(String text, Venue venue, LocalDate date) {
        Map<String, String> query = query(text);
        String slug = query.get("v");
        String token = query.get("t");
        LocalDate printed;
        try {
            printed = LocalDate.parse(query.getOrDefault("d", ""));
        } catch (DateTimeParseException notADate) {
            return FOREIGN;
        }
        if (slug == null || token == null
                || !MessageDigest.isEqual(token(slug, printed).getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            return FOREIGN;
        }
        if (!slug.equals(venue.slug())) {
            return "The photo shows another venue's sheet, not the " + venue.name() + " sheet.";
        }
        if (!printed.equals(date)) {
            return "The photo shows the sheet for " + printed + ", not today's sheet (" + date + ").";
        }
        return null;
    }

    /** The text of the QR code in a photo, if one can be read: first on a smaller copy (fast), then at full size. */
    public static Optional<String> read(BufferedImage photo) {
        BufferedImage smaller = scaledDown(photo);
        Optional<String> text = decode(smaller);
        return text.isPresent() || smaller == photo ? text : decode(photo);
    }

    private static Optional<String> decode(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(width, height, pixels)));
        try {
            return Optional.of(new QRCodeReader().decode(bitmap, Map.of(DecodeHintType.TRY_HARDER, Boolean.TRUE)).getText());
        } catch (ReaderException notFound) {
            return Optional.empty();
        }
    }

    private static BufferedImage scaledDown(BufferedImage image) {
        double scale = (double) MAX_SIDE / Math.max(image.getWidth(), image.getHeight());
        if (scale >= 1) {
            return image;
        }
        int width = (int) Math.round(image.getWidth() * scale);
        int height = (int) Math.round(image.getHeight() * scale);
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scaled.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return scaled;
    }

    private static Map<String, String> query(String text) {
        Map<String, String> values = new HashMap<>();
        String raw;
        try {
            raw = URI.create(text.trim()).getRawQuery();
        } catch (IllegalArgumentException notALink) {
            return values;
        }
        if (raw == null) {
            return values;
        }
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            if (equals > 0) {
                values.putIfAbsent(URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8),
                        URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8));
            }
        }
        return values;
    }
}
