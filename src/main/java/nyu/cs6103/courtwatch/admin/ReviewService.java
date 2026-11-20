package nyu.cs6103.courtwatch.admin;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.ocr.OcrResultRepository;
import nyu.cs6103.courtwatch.report.Report;
import nyu.cs6103.courtwatch.report.ReportRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;
import nyu.cs6103.courtwatch.warning.WarningRepository;

@Service
public class ReviewService {

    public record ReviewItem(ReportRepository.ReportSummary report, String reporterName, String reporterPermit,
            List<Report.Participant> participants, BigDecimal distanceMeters, boolean locationValid,
            OcrResultRepository.StoredReading ocr, boolean evidenceReady, List<Report.Participant> replacedParticipants,
            String siteCode) {
    }

    private final ReportRepository reports;
    private final ConfirmationService confirmations;
    private final WarningRepository warnings;
    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ReviewService(ReportRepository reports, ConfirmationService confirmations, WarningRepository warnings,
            ScheduleRepository schedules, AuditRepository audit, ScheduleEvents events,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.reports = reports;
        this.confirmations = confirmations;
        this.warnings = warnings;
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Two queries in total, however many reports are waiting. Replaced player lists are shown too. */
    public List<ReviewItem> list(Report.Status status) {
        List<ReportRepository.ReviewRow> rows = reports.reviewQueue(status);
        Map<Long, Map<Boolean, List<Report.Participant>>> players = reports.participantsFor(
                rows.stream().map(row -> row.summary().id()).toList());
        return rows.stream().map(row -> {
            Map<Boolean, List<Report.Participant>> lists = players.getOrDefault(row.summary().id(), Map.of());
            return new ReviewItem(row.summary(), row.reporterName(), row.reporterPermit(),
                    lists.getOrDefault(true, List.of()), row.distanceMeters(), row.locationValid(), row.ocr(),
                    row.evidenceReady(), lists.getOrDefault(false, List.of()), row.siteCode());
        }).toList();
    }

    /**
     * Approves a report waiting for review, or a disputed (CONFLICT) report, for example after the
     * session that held its slot was cancelled or revoked. Approval still goes through the same
     * constrained confirmation, so it can never overwrite an active session.
     */
    public ConfirmationService.Result approve(long reportId, long adminId) {
        transactions.executeWithoutResult(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (report.status() == Report.Status.CONFLICT) {
                OffsetDateTime now = OffsetDateTime.now(clock);
                reports.updateStatus(reportId, Report.Status.PENDING_REVIEW, "Reconsidered by an administrator.", now);
                audit.record(adminId, "REPORT_RECONSIDERED", "REPORT", reportId, null, now);
            } else if (report.status() != Report.Status.PENDING_REVIEW) {
                throw new ConflictException("Only reports waiting for review or disputed reports can be approved.");
            }
        });
        return confirmations.confirm(reportId, adminId);
    }

    public void reject(long reportId, long adminId, String reason, boolean suspectedFalseReport) {
        transactions.executeWithoutResult(status -> {
            Report report = reports.lockById(reportId).orElseThrow(() -> ApiException.notFound("Report not found."));
            if (!report.isOpen()) {
                throw new ConflictException("This report has already been decided.");
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            String safeReason = reason == null || reason.isBlank() ? "Rejected by an administrator." : reason.trim();
            reports.updateStatus(reportId, Report.Status.REJECTED, safeReason, now);
            reports.markReviewed(reportId, adminId, now);
            audit.record(adminId, "REPORT_REJECTED", "REPORT", reportId, safeReason, now);
            if (suspectedFalseReport) {
                // Pending only: it counts after a separate administrator decision on the warning.
                warnings.insertReportWarning(reportId, report.reporterId(), "SUSPECTED_FALSE_REPORT", now);
            }
            schedules.findById(report.scheduleId())
                    .ifPresent(schedule -> events.publishAfterCommit(schedule.date(), "rejected"));
        });
    }
}
