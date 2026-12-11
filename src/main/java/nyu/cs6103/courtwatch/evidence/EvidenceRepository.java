package nyu.cs6103.courtwatch.evidence;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EvidenceRepository {

    public record EvidenceFile(long id, long reportId, String storageName, String mediaType, String processingStatus,
            String processedName, String thumbnailName) {
    }

    private final JdbcClient jdbc;

    public EvidenceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long insert(long reportId, EvidenceStorage.StagedEvidence staged, OffsetDateTime at) {
        return jdbc.sql("""
                INSERT INTO evidence_files (report_id, storage_name, original_media_type, size_bytes, sha256, created_at)
                VALUES (:reportId, :name, :mediaType, :size, :sha256, :at)
                RETURNING id
                """)
                .param("reportId", reportId)
                .param("name", staged.storageName())
                .param("mediaType", staged.mediaType())
                .param("size", staged.sizeBytes())
                .param("sha256", staged.sha256())
                .param("at", at)
                .query(Long.class)
                .single();
    }

    private static final RowMapper<EvidenceFile> ROW = (rs, row) -> new EvidenceFile(
            rs.getLong("id"),
            rs.getLong("report_id"),
            rs.getString("storage_name"),
            rs.getString("original_media_type"),
            rs.getString("processing_status"),
            rs.getString("processed_name"),
            rs.getString("thumbnail_name"));

    public Optional<EvidenceFile> findByReport(long reportId) {
        return jdbc.sql("""
                SELECT id, report_id, storage_name, original_media_type, processing_status, processed_name, thumbnail_name
                FROM evidence_files WHERE report_id = :reportId
                ORDER BY id LIMIT 1
                """)
                .param("reportId", reportId)
                .query(ROW)
                .optional();
    }

    /**
     * Marks the photos of every report an account sent as ERASED and returns them as they were, so the caller can
     * delete their files once the change is committed.
     */
    public List<EvidenceFile> eraseSentBy(long accountId) {
        List<EvidenceFile> files = jdbc.sql("""
                SELECT e.id, e.report_id, e.storage_name, e.original_media_type, e.processing_status, e.processed_name,
                       e.thumbnail_name
                FROM evidence_files e JOIN reports r ON r.id = e.report_id
                WHERE r.reporter_id = :accountId AND e.processing_status <> 'ERASED'
                FOR UPDATE OF e
                """)
                .param("accountId", accountId)
                .query(ROW)
                .list();
        jdbc.sql("""
                UPDATE evidence_files e SET processing_status = 'ERASED', processed_name = NULL, thumbnail_name = NULL
                FROM reports r WHERE r.id = e.report_id AND r.reporter_id = :accountId
                """)
                .param("accountId", accountId)
                .update();
        return files;
    }

    public void markProcessed(long id, String processedName, String thumbnailName) {
        jdbc.sql("""
                UPDATE evidence_files SET processing_status = 'READY', processed_name = :processed, thumbnail_name = :thumb
                WHERE id = :id
                """)
                .param("id", id)
                .param("processed", processedName)
                .param("thumb", thumbnailName)
                .update();
    }

    public void markFailed(long id) {
        jdbc.sql("UPDATE evidence_files SET processing_status = 'FAILED' WHERE id = :id")
                .param("id", id)
                .update();
    }
}
