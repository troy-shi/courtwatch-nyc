package nyu.cs6103.courtwatch.report;

import java.io.IOException;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.confirmation.ConfirmationService;
import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.evidence.EvidenceRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;
import nyu.cs6103.courtwatch.ocr.OcrEngine;
import nyu.cs6103.courtwatch.ocr.OcrResultRepository;
import nyu.cs6103.courtwatch.schedule.ScheduleRepository;
import nyu.cs6103.courtwatch.sse.ScheduleEvents;

/**
 * Background step for one report: strip photo metadata, make a thumbnail, read the entry, and
 * either confirm automatically or hand the report to an administrator.
 */
@Component
public class ReportProcessingHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(ReportProcessingHandler.class);

    private final ReportRepository reports;
    private final EvidenceRepository evidence;
    private final EvidenceStorage storage;
    private final EvidenceProcessor processor;
    private final OcrEngine ocr;
    private final OcrResultRepository ocrResults;
    private final AccountRepository accounts;
    private final ConfirmationService confirmations;
    private final ScheduleRepository schedules;
    private final AuditRepository audit;
    private final ScheduleEvents events;
    private final TransactionTemplate transactions;
    private final double confidenceThreshold;
    private final Clock clock;

    public ReportProcessingHandler(ReportRepository reports, EvidenceRepository evidence, EvidenceStorage storage,
            EvidenceProcessor processor, OcrEngine ocr, OcrResultRepository ocrResults, AccountRepository accounts,
            ConfirmationService confirmations, ScheduleRepository schedules, AuditRepository audit,
            ScheduleEvents events, PlatformTransactionManager transactionManager, CourtWatchProperties properties,
            Clock clock) {
        this.reports = reports;
        this.evidence = evidence;
        this.storage = storage;
        this.processor = processor;
        this.ocr = ocr;
        this.ocrResults = ocrResults;
        this.accounts = accounts;
        this.confirmations = confirmations;
        this.schedules = schedules;
        this.audit = audit;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
        this.confidenceThreshold = properties.ocr().confidenceThreshold();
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

        boolean imageOk = true;
        try {
            EvidenceProcessor.Processed processed = processor.process(file.get().storageName());
            evidence.markProcessed(file.get().id(), processed.processedName(), processed.thumbnailName());
        } catch (IOException exception) {
            imageOk = false;
            evidence.markFailed(file.get().id());
            log.info("Evidence for report {} could not be processed: {}", reportId, exception.getMessage());
        }

        OcrEngine.OcrReading reading;
        try {
            reading = ocr.read(storage.resolve("original", file.get().storageName()));
        } catch (IOException exception) {
            reading = OcrEngine.OcrReading.nothing("Text recognition failed: " + exception.getMessage());
        }
        ocrResults.save(reportId, reading, OffsetDateTime.now(clock));

        if (!imageOk) {
            sendToReview(report, "The photo could not be processed.");
            return;
        }
        if (reading.confidence() < confidenceThreshold) {
            sendToReview(report, "Low-confidence text recognition.");
            return;
        }
        Account reporter = accounts.findById(report.reporterId()).orElseThrow();
        List<String> mismatches = mismatches(reading, reporter, report);
        if (!mismatches.isEmpty()) {
            sendToReview(report, "Recognized entry does not match: " + String.join(", ", mismatches) + ".");
            return;
        }
        confirmations.confirm(reportId, null);
    }

    /** The photographed entry must match the account and the court and time the player selected. */
    static List<String> mismatches(OcrEngine.OcrReading reading, Account reporter, Report report) {
        List<String> mismatches = new ArrayList<>();
        if (!normalizeName(reading.name()).equals(normalizeName(reporter.fullName()))) {
            mismatches.add("name");
        }
        if (reading.permitNumber() == null
                || !AccountRepository.normalizePermit(reading.permitNumber()).equals(reporter.permitNumber())) {
            mismatches.add("permit number");
        }
        if (reading.court() == null || reading.court() != report.court()) {
            mismatches.add("court");
        }
        if (reading.startTime() == null || !reading.startTime().equals(report.startTime())) {
            mismatches.add("time");
        }
        return mismatches;
    }

    private static String normalizeName(String name) {
        return name == null ? "" : name.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private void sendToReview(Report report, String reason) {
        transactions.executeWithoutResult(status -> {
            Report locked = reports.lockById(report.id()).orElseThrow();
            if (locked.status() != Report.Status.PENDING_PROCESSING) {
                return;
            }
            OffsetDateTime now = OffsetDateTime.now(clock);
            reports.updateStatus(report.id(), Report.Status.PENDING_REVIEW, reason, now);
            audit.record(null, "REPORT_SENT_TO_REVIEW", "REPORT", report.id(), reason, now);
            schedules.findById(report.scheduleId())
                    .ifPresent(schedule -> events.publishAfterCommit(schedule.date(), "review"));
        });
    }
}
