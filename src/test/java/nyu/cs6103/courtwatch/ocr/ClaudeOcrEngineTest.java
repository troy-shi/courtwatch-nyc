package nyu.cs6103.courtwatch.ocr;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.ocr.ClaudeOcrEngine.Line;

/** How a transcribed sheet becomes one reading; no request is sent to the API here. */
class ClaudeOcrEngineTest {

    private static final Line OTHER = new Line("2", "9:00", "Morgan Lee", "TEST-2002", "KXM", 0.9);
    private static final Line OURS = new Line("3", "21:00", "Avery Test", "TEST-1001", "a7c", 0.95);

    @Test
    void picksTheLineWithThisReportsCodeAmongSeveral() {
        OcrEngine.OcrReading reading = ClaudeOcrEngine.pick(List.of(OTHER, OURS), "A7C");
        assertThat(reading.name()).isEqualTo("Avery Test");
        assertThat(reading.permitNumber()).isEqualTo("TEST-1001");
        assertThat(reading.court()).isEqualTo(3);
        assertThat(reading.startTime()).isEqualTo(LocalTime.of(21, 0));
        assertThat(reading.confidence()).isEqualTo(0.95);
    }

    @Test
    void aSingleLineIsUsedEvenWhenItsCodeIsMisreadSoTheMismatchIsReported() {
        OcrEngine.OcrReading reading = ClaudeOcrEngine.pick(List.of(OTHER), "A7C");
        assertThat(reading.siteCode()).isEqualTo("KXM");
        assertThat(reading.startTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void aCodeMisreadByOneCharacterStillPicksThatLineSoTheMismatchIsRecorded() {
        Line misread = new Line("3", "16:00", "Avery Test", "TEST-1001", "RFR", 0.8);
        OcrEngine.OcrReading reading = ClaudeOcrEngine.pick(List.of(OTHER, misread), "R7R");
        assertThat(reading.siteCode()).isEqualTo("RFR");
        assertThat(reading.name()).isEqualTo("Avery Test");
    }

    @Test
    void severalLinesWithoutTheCodeOrNoLinesGiveNothing() {
        assertThat(ClaudeOcrEngine.pick(List.of(OTHER, OTHER), "A7C").confidence()).isZero();
        assertThat(ClaudeOcrEngine.pick(List.of(), "A7C").diagnostic()).contains("No handwritten line");
    }

    @Test
    void unreadableNumbersBecomeEmptyInsteadOfGuesses() {
        Line smudged = new Line("3?", "nine", "Avery Test", " ", "A7C", 0.3);
        OcrEngine.OcrReading reading = ClaudeOcrEngine.pick(List.of(smudged), "A7C");
        assertThat(reading.court()).isNull();
        assertThat(reading.startTime()).isNull();
        assertThat(reading.permitNumber()).isNull();
    }
}
