package nyu.cs6103.courtwatch.ocr;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalTime;

/**
 * Reads the sheet entry in a photo. Implementations only extract text; the report pipeline still
 * applies location, time, identity, and slot-conflict rules to whatever they return.
 */
public interface OcrEngine {

    OcrReading read(Path image) throws IOException;

    record OcrReading(String name, String permitNumber, Integer court, LocalTime startTime, double confidence,
            String diagnostic) {

        public static OcrReading nothing(String diagnostic) {
            return new OcrReading(null, null, null, null, 0.0, diagnostic);
        }
    }
}
