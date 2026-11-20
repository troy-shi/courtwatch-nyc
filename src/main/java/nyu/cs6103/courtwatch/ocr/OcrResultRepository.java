package nyu.cs6103.courtwatch.ocr;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OcrResultRepository {

    public record StoredReading(String name, String permitNumber, Integer court, String startTime, String siteCode,
            BigDecimal confidence, String diagnostic) {
    }

    private final JdbcClient jdbc;

    public OcrResultRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Upsert keeps a retried job from failing on the one-result-per-report key. */
    public void save(long reportId, OcrEngine.OcrReading reading, OffsetDateTime at) {
        jdbc.sql("""
                INSERT INTO ocr_results (report_id, extracted_name, extracted_permit, extracted_court, extracted_time,
                                         extracted_code, confidence, raw_diagnostic, created_at)
                VALUES (:reportId, :name, :permit, :court, :time, :code, :confidence, :diagnostic, :at)
                ON CONFLICT (report_id) DO UPDATE SET
                    extracted_name = EXCLUDED.extracted_name, extracted_permit = EXCLUDED.extracted_permit,
                    extracted_court = EXCLUDED.extracted_court, extracted_time = EXCLUDED.extracted_time,
                    extracted_code = EXCLUDED.extracted_code,
                    confidence = EXCLUDED.confidence, raw_diagnostic = EXCLUDED.raw_diagnostic,
                    created_at = EXCLUDED.created_at
                """)
                .param("reportId", reportId)
                .param("name", truncate(reading.name(), 100))
                .param("permit", truncate(reading.permitNumber(), 40))
                .param("court", reading.court())
                .param("time", reading.startTime())
                .param("code", truncate(reading.siteCode(), 8))
                .param("confidence", BigDecimal.valueOf(Math.max(0, Math.min(1, reading.confidence())))
                        .setScale(4, RoundingMode.HALF_UP))
                .param("diagnostic", reading.diagnostic())
                .param("at", at)
                .update();
    }

    public Optional<StoredReading> findByReport(long reportId) {
        return jdbc.sql("""
                SELECT extracted_name, extracted_permit, extracted_court, extracted_time, extracted_code, confidence,
                       raw_diagnostic
                FROM ocr_results WHERE report_id = :reportId
                """)
                .param("reportId", reportId)
                .query((rs, row) -> mapReading(rs))
                .optional();
    }

    /** Shared with the review queue query, which selects the same columns. */
    public static StoredReading mapReading(ResultSet rs) throws SQLException {
        LocalTime time = rs.getObject("extracted_time", LocalTime.class);
        Integer court = rs.getObject("extracted_court", Integer.class);
        return new StoredReading(
                rs.getString("extracted_name"),
                rs.getString("extracted_permit"),
                court,
                time == null ? null : time.toString(),
                rs.getString("extracted_code"),
                rs.getBigDecimal("confidence"),
                rs.getString("raw_diagnostic"));
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
