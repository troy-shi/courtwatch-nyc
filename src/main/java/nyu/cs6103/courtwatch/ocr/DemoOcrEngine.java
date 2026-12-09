package nyu.cs6103.courtwatch.ocr;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Deterministic stand-in for handwriting recognition. Synthetic test photos carry their sheet
 * text in a PNG tEXt chunk named {@value #KEYWORD}; this engine reads that chunk. Real camera
 * photos have no such chunk, so they get zero confidence and go to an administrator.
 */
@Component
@ConditionalOnProperty(prefix = "courtwatch.ocr", name = "engine", havingValue = "demo")
public class DemoOcrEngine implements OcrEngine {

    public static final String KEYWORD = "courtwatch-demo-ocr";
    private static final byte[] PNG_SIGNATURE = { (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A };
    private static final int MAX_CHUNK_BYTES = 64 * 1024;

    @Override
    public OcrReading read(Path image, String expectedSiteCode) throws IOException {
        OcrReading reading = readTextLayer(image);
        return reading != null ? reading : OcrReading.nothing("No readable text layer found; administrator review needed.");
    }

    /** The synthetic entry of a test photo, or null for a photo without the demo text layer. */
    public static OcrReading readTextLayer(Path image) throws IOException {
        String text = findTextChunk(image);
        if (text == null) {
            return null;
        }
        Map<String, String> fields = new HashMap<>();
        for (String part : text.split(";")) {
            int equals = part.indexOf('=');
            if (equals > 0) {
                fields.put(part.substring(0, equals).trim(), part.substring(equals + 1).trim());
            }
        }
        try {
            return new OcrReading(
                    fields.get("name"),
                    fields.get("permit"),
                    fields.containsKey("court") ? Integer.valueOf(fields.get("court")) : null,
                    fields.containsKey("time") ? LocalTime.parse(fields.get("time")) : null,
                    fields.get("code"),
                    fields.containsKey("confidence") ? Double.parseDouble(fields.get("confidence")) : 0.0,
                    "Demo text layer read.");
        } catch (RuntimeException exception) {
            return OcrReading.nothing("Text layer was malformed.");
        }
    }

    private static String findTextChunk(Path image) throws IOException {
        try (InputStream raw = Files.newInputStream(image); DataInputStream in = new DataInputStream(raw)) {
            byte[] signature = in.readNBytes(PNG_SIGNATURE.length);
            if (!java.util.Arrays.equals(signature, PNG_SIGNATURE)) {
                return null;
            }
            while (true) {
                int length = in.readInt();
                byte[] type = in.readNBytes(4);
                String chunkType = new String(type, StandardCharsets.US_ASCII);
                if (length < 0 || length > MAX_CHUNK_BYTES && chunkType.equals("tEXt")) {
                    return null;
                }
                if (chunkType.equals("tEXt")) {
                    byte[] data = in.readNBytes(length);
                    in.readInt();
                    int separator = indexOf(data, (byte) 0);
                    if (separator > 0) {
                        String keyword = new String(data, 0, separator, StandardCharsets.ISO_8859_1);
                        if (keyword.equals(KEYWORD)) {
                            return new String(data, separator + 1, data.length - separator - 1, StandardCharsets.ISO_8859_1);
                        }
                    }
                } else if (chunkType.equals("IEND")) {
                    return null;
                } else {
                    in.skipNBytes(length + 4L);
                }
            }
        } catch (EOFException exception) {
            return null;
        }
    }

    private static int indexOf(byte[] data, byte value) {
        for (int i = 0; i < data.length; i++) {
            if (data[i] == value) {
                return i;
            }
        }
        return -1;
    }
}
