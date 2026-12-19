package nyu.cs6103.courtwatch.report;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.evidence.EvidenceRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;
import nyu.cs6103.courtwatch.schedule.DailySheetCode;
import nyu.cs6103.courtwatch.schedule.Schedule;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.schedule.VenueRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;

/**
 * Background step for one report: strip photo metadata, make a thumbnail, and find the day's QR code from the
 * venue's paper sheet in the photo. The player was inside the venue area when sending it (checked on receipt), so a
 * photo showing today's sheet for this venue confirms the booking; any other photo is turned down with the reason.
 * Handwriting on the sheet is not read.
 */
@Component
public class ReportProcessingHandler implements JobHandler {

    static final String NO_QR_CODE = "No QR code found in the photo. Take it again with the whole QR code "
            + "at the bottom of today's sheet in view.";

    private static final Logger log = LoggerFactory.getLogger(ReportProcessingHandler.class);

    private final ReportRepository reports;
    private final EvidenceRepository evidence;
    private final EvidenceStorage storage;
    private final EvidenceProcessor processor;
    private final DailySheetCode sheetCodes;
    private final VenueRepository venues;
    private final ConfirmationService confirmations;
    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ReportProcessingHandler(ReportRepository reports, EvidenceRepository evidence, EvidenceStorage storage,
            EvidenceProcessor processor, DailySheetCode sheetCodes, VenueRepository venues,
            ConfirmationService confirmations, ScheduleRepository schedules, AuditRepository audit,
            ScheduleEvents events, PlatformTransactionManager transactionManager, Clock clock) {
        this.reports = reports;
        this.evidence = evidence;
        this.storage = storage;
        this.processor = processor;
        this.sheetCodes = sheetCodes;
        this.venues = venues;
        this.confirmations = confirmations;
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Override
    public Set<String> jobTypes() {
        return Set.of(BackgroundJob.PROCESS_REPORT);
    }

    @Override
    public void handle(BackgroundJob job) {
        long reportId = job.aggregateId();
        Report report = reports.findById(reportId).orElse(null);
        if (report == null || report.status() != Report.Status.PENDING_PROCESSING) {
            return; // Already decided by an earlier run or an administrator.
        }
        Optional<EvidenceRepository.EvidenceFile> file = evidence.findByReport(reportId);
        if (file.isEmpty()) {
            sendToReview(report, "No photo is attached to this report.");
            return;
        }

        BufferedImage photo;
        try {
            EvidenceProcessor.Processed processed = processor.process(file.get().storageName());
            evidence.markProcessed(file.get().id(), processed.processedName(), processed.thumbnailName());
            photo = EvidenceProcessor.readBounded(storage.resolve("original", file.get().storageName()));
        } catch (IOException exception) {
            evidence.markFailed(file.get().id());
            log.info("Evidence for report {} could not be processed: {}", reportId, exception.getMessage());
            sendToReview(report, "The photo could not be processed.");
            return;
        }

        Schedule schedule = schedules.findById(report.scheduleId()).orElseThrow();
        Optional<String> qrCode = DailySheetCode.read(photo);
        String problem = qrCode.isEmpty() ? NO_QR_CODE
                : sheetCodes.problem(qrCode.get(), venues.require(schedule.venueId()), schedule.date());
        if (problem != null) {
            decide(report, Report.Status.REJECTED, "REPORT_REJECTED", problem);
        } else if (report.source() == Report.Source.SHEET_CHECK) {
            // The photo is today's sheet from this venue; only a person can compare its lines with the app. No reason is
            // stored: the player's own note says what is wrong, and the admin list already says to compare.
            sendToReview(report, null);
        } else {
            confirmations.confirm(reportId, null);
        }
    }

    /** After the last failed attempt the report goes to an administrator instead of staying in processing. */
    @Override
    public void onFinalFailure(BackgroundJob job) {
        reports.findById(job.aggregateId())
                .ifPresent(report -> sendToReview(report, "Automatic processing failed; please check the photo."));
    }

    private void sendToReview(Report report, String reason) {
        decide(report, Report.Status.PENDING_REVIEW, "REPORT_SENT_TO_REVIEW", reason);
    }

    private void decide(Report report, Report.Status status, String action, String reason) {
        transactions.executeWithoutResult(transaction -> {
            Report locked = reports.lockById(report.id()).orElseThrow();
            if (locked.status() != Report.Status.PENDING_PROCESSING) {
                return;
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            reports.updateStatus(report.id(), status, reason, now);
            audit.record(null, action, "REPORT", report.id(), reason, now);
            schedules.findById(report.scheduleId())
                    .ifPresent(schedule -> events.publishAfterCommit(schedule.date(), "review"));
        });
    }
}
