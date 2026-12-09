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
import org.springframework.beans.factory.ObjectProvider;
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
    /** Absent when no engine is configured; every photo then goes to review. */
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
            EvidenceProcessor processor, ObjectProvider<OcrEngine> ocr, OcrResultRepository ocrResults, AccountRepository accounts,
            ConfirmationService confirmations, ScheduleRepository schedules, AuditRepository audit,
            ScheduleEvents events, PlatformTransactionManager transactionManager, CourtWatchProperties properties,
            Clock clock) {
        this.reports = reports;
        this.evidence = evidence;
        this.storage = storage;
        this.processor = processor;
        this.ocr = ocr.getIfAvailable();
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

        if (!imageOk) {
            sendToReview(report, "The photo could not be processed.");
            return;
        }
        if (ocr == null) {
            sendToReview(report, "No automatic text recognition; an administrator checks the photo.");
            return;
        }
        String siteCode = reports.siteCodeForReport(reportId).orElse(null);
        OcrEngine.OcrReading reading;
        try {
            reading = ocr.read(storage.resolve("original", file.get().storageName()), siteCode);
        } catch (IOException exception) {
            reading = OcrEngine.OcrReading.nothing("Text recognition failed: " + exception.getMessage());
        }
        ocrResults.save(reportId, reading, OffsetDateTime.now(clock));

        if (reading.confidence() < confidenceThreshold) {
            sendToReview(report, "Low-confidence text recognition.");
            return;
        }
        Account reporter = accounts.findById(report.reporterId()).orElseThrow();
        List<String> mismatches = mismatches(reading, reporter, report, siteCode);
        if (!mismatches.isEmpty()) {
            sendToReview(report, "Recognized entry does not match: " + String.join(", ", mismatches) + ".");
            return;
        }
        confirmations.confirm(reportId, null);
    }

    /** After the last failed attempt the report goes to an administrator instead of staying in processing. */
    @Override
    public void onFinalFailure(BackgroundJob job) {
        reports.findById(job.aggregateId())
                .ifPresent(report -> sendToReview(report, "Automatic processing failed; please check the photo."));
    }

    /**
     * The photographed entry must match the account and the court and time the player selected, and
     * show the on-site code issued for this report. Every digit and the code must be exact; handwritten
     * names only need to be close (see {@link #NAME_SIMILARITY}).
     */
    static List<String> mismatches(OcrEngine.OcrReading reading, Account reporter, Report report, String siteCode) {
        List<String> mismatches = new ArrayList<>();
        if (siteCode != null && (reading.siteCode() == null || !reading.siteCode().trim().equalsIgnoreCase(siteCode))) {
            mismatches.add("on-site code");
        }
        if (nameSimilarity(reading.name(), reporter.fullName()) < NAME_SIMILARITY) {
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

    /** Letters a hand can blur (a/o, n/u, rn/m) still pass at this level; a different name does not. */
    static final double NAME_SIMILARITY = 0.75;

    /**
     * A sheet row may list several players ("Avery Test + Morgan Lee"); the best-matching name counts. Each is
     * compared as 1 minus the edit distance over the longer name, on letters and digits only, ignoring case,
     * spacing and punctuation.
     */
    static double nameSimilarity(String read, String expected) {
        if (read == null) {
            return 0.0;
        }
        double best = 0.0;
        for (String name : read.split("\\s*(?:[+/&,]|\\band\\b)\\s*")) {
            best = Math.max(best, similarity(name, expected));
        }
        return best;
    }

    private static double similarity(String read, String expected) {
        String a = comparable(read);
        String b = comparable(expected);
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitution = previous[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(substitution, Math.min(previous[j], current[j - 1]) + 1);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return 1.0 - (double) previous[b.length()] / Math.max(a.length(), b.length());
    }

    private static String comparable(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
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
