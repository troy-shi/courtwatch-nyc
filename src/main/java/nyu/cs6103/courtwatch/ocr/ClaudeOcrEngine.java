package nyu.cs6103.courtwatch.ocr;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.messages.Base64ImageSource;
import com.anthropic.models.messages.ContentBlockParam;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;

import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;

/**
 * Reads handwritten sheet entries with Claude (the API key comes from ANTHROPIC_API_KEY). Every line on the photo
 * is transcribed; this report's line is the one whose on-site code matches. In the demo profile the synthetic
 * text layer of test photos is still read first, so the demo keeps working without a network call.
 */
@Component
@ConditionalOnProperty(prefix = "courtwatch.ocr", name = "engine", havingValue = "claude")
public class ClaudeOcrEngine implements OcrEngine {

    static final String MODEL = "claude-haiku-5-5";
    /** Long enough to read handwriting, small enough to keep the request cheap. */
    private static final int MAX_SIDE = 1568;
    private static final Pattern TIME = Pattern.compile("(\\d{1,2}):(\\d{2})");

    private static final String PROMPT = """
            This is a photo of a tennis court sign-in sheet. Each line has a court number, a start time, a player's
            name, a permit number, and a 3-character on-site code. Transcribe every line that has handwriting.

            - Digits must be exact. Never guess a digit: if any digit of the court, time, permit number or code is
              unclear, still give your best reading but set confidence below 0.5.
            - Names may be loosely written; give the closest spelling you can read.
            - Time: 24-hour HH:MM (write 9 pm as 21:00). Court: digits only.
            - The on-site code uses only these characters: ACDEFGHJKLMNPQRTUVWXY34679.
            - Use an empty string for a field you cannot see at all.
            """;

    public record Line(
            @JsonPropertyDescription("Court number, digits only") String court,
            @JsonPropertyDescription("Start time, HH:MM 24-hour") String startTime,
            @JsonPropertyDescription("Player name as written") String name,
            @JsonPropertyDescription("Permit number as written") String permitNumber,
            @JsonPropertyDescription("3-character on-site code") String siteCode,
            @JsonPropertyDescription("0 to 1: how sure you are of every digit and the code on this line") double confidence) {
    }

    public record Sheet(List<Line> lines) {
    }

    private final AnthropicClient client;
    private final boolean demoMode;

    public ClaudeOcrEngine(CourtWatchProperties properties) {
        this.client = AnthropicOkHttpClient.fromEnv();
        this.demoMode = properties.demoMode();
    }

    @Override
    public OcrReading read(Path image, String expectedSiteCode) throws IOException {
        if (demoMode) {
            OcrReading synthetic = DemoOcrEngine.readTextLayer(image);
            if (synthetic != null) {
                return synthetic;
            }
        }
        String photo = Base64.getEncoder().encodeToString(EvidenceProcessor.jpegForReading(image, MAX_SIDE));
        try {
            StructuredMessage<Sheet> response = client.messages().create(MessageCreateParams.builder()
                    .model(MODEL)
                    .maxTokens(8000L)
                    .outputConfig(Sheet.class)
                    .addUserMessageOfContentBlockParams(List.of(
                            ContentBlockParam.ofImage(Base64ImageSource.builder()
                                    .mediaType(Base64ImageSource.MediaType.IMAGE_JPEG).data(photo).build()),
                            ContentBlockParam.ofText(PROMPT)))
                    .build());
            if (response.stopReason().filter(StopReason.REFUSAL::equals).isPresent()) {
                return OcrReading.nothing("The recognizer declined to read this photo.");
            }
            Sheet sheet = response.content().stream().flatMap(block -> block.text().stream())
                    .map(text -> text.text()).findFirst().orElse(null);
            return pick(sheet == null ? List.of() : sheet.lines(), expectedSiteCode);
        } catch (AnthropicException exception) {
            throw new IOException("Claude could not read the photo: " + exception.getMessage(), exception);
        }
    }

    /** This report's line: the one with the expected code, or the only line on the photo. */
    static OcrReading pick(List<Line> lines, String expectedSiteCode) {
        Line chosen = lines.stream()
                .filter(line -> expectedSiteCode != null && line.siteCode() != null
                        && expectedSiteCode.equalsIgnoreCase(line.siteCode().trim()))
                .findFirst()
                .orElse(lines.size() == 1 ? lines.get(0) : null);
        if (chosen == null) {
            return OcrReading.nothing(lines.isEmpty() ? "No handwritten line was found."
                    : "None of the " + lines.size() + " lines shows this report's on-site code.");
        }
        return new OcrReading(blankToNull(chosen.name()), blankToNull(chosen.permitNumber()), court(chosen.court()),
                time(chosen.startTime()), blankToNull(chosen.siteCode()), chosen.confidence(),
                "Read by " + MODEL + " from " + lines.size() + " line(s).");
    }

    private static Integer court(String text) {
        String digits = text == null ? "" : text.trim();
        return digits.matches("\\d{1,2}") ? Integer.valueOf(digits) : null;
    }

    private static LocalTime time(String text) {
        Matcher matcher = TIME.matcher(text == null ? "" : text.trim());
        if (!matcher.matches()) {
            return null;
        }
        int hour = Integer.parseInt(matcher.group(1));
        int minute = Integer.parseInt(matcher.group(2));
        return hour < 24 && minute < 60 ? LocalTime.of(hour, minute) : null;
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }
}
