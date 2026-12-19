package nyu.cs6103.courtwatch.warning;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobDispatcher;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Missed check-in warnings start as PENDING. A player may explain one; only an administrator's decision
 * makes it count. An administrator can also warn a player directly. The decision, its audit
 * row, and the notification job commit together. Three confirmed warnings pause reporting for seven days.
 */
@Service
public class WarningService {

    public enum Decision { CONFIRM, DISMISS }

    /** Why an administrator warns: a booking that does not match the paper sheet, or a report that is wrong. */
    public enum Reason { SHEET_MISMATCH, SUSPECTED_FALSE_REPORT }

    public record NewWarning(@NotNull Long accountId, @NotNull Reason reason, @Size(max = 300) String comment) {
    }

    /** Proposal rule: three confirmed warnings pause reporting for seven days after the latest one. */
    static final int WARNINGS_BEFORE_PAUSE = 3;
    static final Duration REPORTING_PAUSE = Duration.ofDays(7);
    private static final DateTimeFormatter PAUSE_END = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US);

    private final WarningRepository warnings;
    private final AccountRepository accounts;
    private final AuditRepository audit;
    private final JobRepository jobs;
    private final JobDispatcher dispatcher;
    private final Clock clock;

    public WarningService(WarningRepository warnings, AccountRepository accounts, AuditRepository audit,
            JobRepository jobs, JobDispatcher dispatcher, Clock clock) {
        this.warnings = warnings;
        this.accounts = accounts;
        this.audit = audit;
        this.jobs = jobs;
        this.dispatcher = dispatcher;
        this.clock = clock;
    }

    @Transactional
    public void explain(long warningId, long accountId, String explanation) {
        WarningRepository.Warning warning = lockOwn(warningId, accountId);
        if (!isOpen(warning)) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        warnings.insertExplanation(warningId, accountId, checkedText(explanation), now);
        warnings.updateStatus(warningId, "EXPLAINED");
        audit.record(accountId, "WARNING_EXPLAINED", "WARNING", warningId, null, now);
    }

    /** The proposal's formal appeal: once per confirmed warning, which keeps counting until an administrator overturns it. */
    @Transactional
    public void appeal(long warningId, long accountId, String reason) {
        WarningRepository.Warning warning = lockOwn(warningId, accountId);
        if (warning.appealedAt() != null) {
            throw new ConflictException("This warning was already appealed. The decision on an appeal is final.");
        }
        if (!warning.status().equals("CONFIRMED")) {
            throw new ConflictException("Only a confirmed warning can be appealed.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        warnings.insertExplanation(warningId, accountId, checkedText(reason), now);
        warnings.appeal(warningId, now);
        audit.record(accountId, "WARNING_APPEALED", "WARNING", warningId, null, now);
    }

    /**
     * status: CONFIRMED or DISMISSED for the warning decided. When the administrator chose another player, the warning
     * was moved: the original is DISMISSED, and movedToWarningId is the new confirmed warning of the chosen player.
     */
    public record Decided(String status, long warningId, Long movedToWarningId, Long accountId) {
    }

    /** Decides an open warning, or an appeal: CONFIRM upholds the warning, DISMISS overturns it. Both are final. */
    @Transactional
    public String decide(long warningId, long adminId, Decision decision) {
        return decide(warningId, adminId, decision, null).status();
    }

    /**
     * As above, for the player the administrator picked by hand: the handwriting on the sheet is not read, so the person
     * to warn is always chosen by them. Confirming (or upholding) for a different player than the one on the warning
     * moves it: the original is dismissed (an appeal overturned) and the chosen player gets the same warning, confirmed.
     */
    @Transactional
    public Decided decide(long warningId, long adminId, Decision decision, Long chosenAccountId) {
        WarningRepository.Warning warning = warnings.lockById(warningId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
        boolean appeal = warning.status().equals("APPEALED");
        if (!appeal && !isOpen(warning)) {
            throw new ConflictException("This warning has already been decided.");
        }
        OffsetDateTime now = OffsetDateTime.now(clock);
        if (decision == Decision.CONFIRM && chosenAccountId != null && chosenAccountId != warning.accountId()) {
            return moveTo(warning, appeal, chosenAccountId, adminId, now);
        }
        String status = decision == Decision.CONFIRM ? "CONFIRMED" : "DISMISSED";
        if (appeal) {
            warnings.decideAppeal(warningId, status, adminId, now);
            audit.record(adminId, decision == Decision.CONFIRM ? "WARNING_APPEAL_UPHELD" : "WARNING_APPEAL_OVERTURNED",
                    "WARNING", warningId, null, now);
        } else {
            warnings.decide(warningId, status, adminId, now);
            audit.record(adminId, "WARNING_" + status, "WARNING", warningId, null, now);
        }
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", warningId,
                (appeal ? "warning-appeal:" : "warning-decision:") + warningId);
        dispatcher.wakeAfterCommit();
        return new Decided(status, warningId, null, warning.accountId());
    }

    private Decided moveTo(WarningRepository.Warning warning, boolean appeal, long chosenAccountId, long adminId,
            OffsetDateTime now) {
        Account chosen = requireWarnable(new NewWarning(chosenAccountId, Reason.SHEET_MISMATCH, null));
        if (warnings.hasSame(warning.sessionId(), warning.reportId(), chosen.id(), warning.type())) {
            throw new ConflictException(chosen.fullName() + " (" + chosen.permitNumber()
                    + ") already has this warning for the same booking.");
        }
        String original = accounts.findById(warning.accountId()).map(a -> a.fullName() + " (" + a.permitNumber() + ")")
                .orElse("account " + warning.accountId());
        if (appeal) {
            warnings.decideAppeal(warning.id(), "DISMISSED", adminId, now);
        } else {
            warnings.decide(warning.id(), "DISMISSED", adminId, now);
        }
        audit.record(adminId, appeal ? "WARNING_APPEAL_OVERTURNED" : "WARNING_DISMISSED", "WARNING", warning.id(),
                "Moved to " + chosen.fullName() + " (" + chosen.permitNumber() + ")", now);
        long movedId = warnings.copyConfirmedTo(warning.id(), chosen.id(), adminId, now);
        audit.record(adminId, "WARNING_CONFIRMED", "WARNING", movedId, "Moved from " + original + ", warning #" + warning.id(), now);
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", warning.id(),
                (appeal ? "warning-appeal:" : "warning-decision:") + warning.id());
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", movedId, "warning-decision:" + movedId);
        dispatcher.wakeAfterCommit();
        return new Decided("DISMISSED", warning.id(), movedId, chosen.id());
    }

    /**
     * An administrator warns a player directly, with or without the report it is about: the warning counts at once, the
     * player is told, and can appeal it once. sessionId is the booking a mismatch is about: one mistake, one warning.
     */
    @Transactional
    public long warn(NewWarning warning, Long reportId, Long sessionId, long adminId) {
        Account player = requireWarnable(warning);
        String comment = warning.comment() == null || warning.comment().isBlank() ? null : warning.comment().trim();
        OffsetDateTime now = OffsetDateTime.now(clock);
        long warningId = warnings.insertConfirmed(reportId, sessionId, player.id(), warning.reason().name(), comment, adminId, now);
        audit.record(adminId, "WARNING_CONFIRMED", "WARNING", warningId,
                warning.reason() + (reportId == null ? "" : ", report=" + reportId), now);
        jobs.enqueue(BackgroundJob.NOTIFY_WARNING_DECISION, "WARNING", warningId, "warning-decision:" + warningId);
        dispatcher.wakeAfterCommit();
        return warningId;
    }

    /** Only players get warnings; checked before anything else changes when a warning comes with another decision. */
    public Account requireWarnable(NewWarning warning) {
        return accounts.findById(warning.accountId())
                .filter(account -> account.role() == Account.Role.PLAYER && account.status() != Account.Status.DELETED)
                .orElseThrow(() -> ApiException.badRequest("Choose a player to warn."));
    }

    private WarningRepository.Warning lockOwn(long warningId, long accountId) {
        return warnings.lockById(warningId).filter(warning -> warning.accountId() == accountId)
                .orElseThrow(() -> ApiException.notFound("Warning not found."));
    }

    private static boolean isOpen(WarningRepository.Warning warning) {
        return warning.status().equals("PENDING") || warning.status().equals("EXPLAINED");
    }

    private static String checkedText(String text) {
        if (text == null || text.isBlank() || text.length() > 2000) {
            throw ApiException.badRequest("Write up to 2000 characters.");
        }
        return text.trim();
    }

    /** Until when the player may not report bookings: seven days after the latest confirmation, once three count. */
    public Optional<OffsetDateTime> reportingPausedUntil(long accountId) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        return warnings.latestConfirmationOnceAtLeast(accountId, WARNINGS_BEFORE_PAUSE)
                .map(latest -> latest.plus(REPORTING_PAUSE))
                .filter(now::isBefore);
    }

    /** Refuses a report while the player's reporting is paused. */
    public void requireReportingAllowed(long accountId) {
        reportingPausedUntil(accountId).ifPresent(until -> {
            throw ApiException.forbidden("Reporting is paused until " + PAUSE_END.format(until.atZoneSameInstant(clock.getZone()))
                    + ": three confirmed warnings pause reporting for seven days after the latest one.");
        });
    }
}
