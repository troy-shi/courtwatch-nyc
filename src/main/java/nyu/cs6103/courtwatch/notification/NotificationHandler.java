package nyu.cs6103.courtwatch.notification;

import java.time.LocalTime;
import java.util.Set;

import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.confirmation.SessionRepository;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobHandler;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.warning.WarningRepository;

/**
 * Emails players about booking changes and warning decisions. Each job is stored in the same
 * transaction as the change, so a committed change always gets its notification; a failed send is
 * retried by the job runner. Delivery is at least once: a crash right after sending can repeat it.
 */
@Component
public class NotificationHandler implements JobHandler {

    private final SessionRepository sessions;
    private final WarningRepository warnings;
    private final AccountRepository accounts;
    private final Mailer mailer;
    private final JobRepository jobs;

    public NotificationHandler(SessionRepository sessions, WarningRepository warnings, AccountRepository accounts,
            Mailer mailer, JobRepository jobs) {
        this.sessions = sessions;
        this.warnings = warnings;
        this.accounts = accounts;
        this.mailer = mailer;
        this.jobs = jobs;
    }

    @Override
    public Set<String> jobTypes() {
        return Set.of(BackgroundJob.NOTIFY_WARNING_DECISION, BackgroundJob.NOTIFY_SESSION_CONFIRMED,
                BackgroundJob.NOTIFY_SESSION_CANCELLED, BackgroundJob.NOTIFY_SESSION_REVOKED, BackgroundJob.NOTIFY_WELCOME,
                BackgroundJob.NOTIFY_CHECK_IN_SOON, BackgroundJob.NOTIFY_CHECK_IN_OPEN);
    }

    @Override
    public void handle(BackgroundJob job) {
        if (job.jobType().equals(BackgroundJob.NOTIFY_WARNING_DECISION)) {
            warningDecided(job.aggregateId());
        } else if (job.jobType().equals(BackgroundJob.NOTIFY_WELCOME)) {
            welcome(job.aggregateId());
        } else {
            sessionChanged(job);
        }
    }

    private void sessionChanged(BackgroundJob job) {
        long sessionId = job.aggregateId();
        SessionRepository.Session session = sessions.findById(sessionId).orElse(null);
        SessionRepository.Status expected = switch (job.jobType()) {
            case BackgroundJob.NOTIFY_SESSION_CANCELLED -> SessionRepository.Status.CANCELLED;
            case BackgroundJob.NOTIFY_SESSION_REVOKED -> SessionRepository.Status.REVOKED;
            default -> SessionRepository.Status.ACTIVE;
        };
        // Already superseded (for example confirmed, then cancelled before this ran): the later job reports it.
        // A reminder for a session that was cancelled in the meantime is dropped the same way.
        if (session == null || session.status() != expected) {
            return;
        }
        String booking = session.playType().toLowerCase() + " on court " + session.court() + ", " + session.date()
                + " at " + session.startTime();
        // Shown like on the website: a session that ends at midnight ends at 24:00, not 00:00.
        LocalTime endTime = session.startTime().plusHours(session.durationHours());
        String end = endTime.equals(LocalTime.MIDNIGHT) ? "24:00" : endTime.toString();
        String howTo = " Open CourtWatch NYC, choose Check in, and share your location inside the venue area.";
        String subject;
        String text;
        switch (job.jobType()) {
            case BackgroundJob.NOTIFY_SESSION_CONFIRMED -> {
                subject = "CourtWatch NYC: booking confirmed";
                text = "Your " + booking + " is confirmed."
                        + (session.attendanceTracked() ? " Check in on CourtWatch NYC after the start time." : "");
            }
            case BackgroundJob.NOTIFY_CHECK_IN_SOON -> {
                subject = "CourtWatch NYC: check-in opens at " + session.startTime();
                text = "Your " + booking + " starts in a few minutes. Check-in opens at " + session.startTime() + "." + howTo;
            }
            case BackgroundJob.NOTIFY_CHECK_IN_OPEN -> {
                subject = "CourtWatch NYC: check in now";
                text = "Your " + booking + " has started. Check in before " + end + "." + howTo
                        + " A missed check-in creates a warning.";
            }
            case BackgroundJob.NOTIFY_SESSION_CANCELLED -> {
                subject = "CourtWatch NYC: booking cancelled";
                text = "The " + booking + " was cancelled by the player who reported it. Reason: " + session.endReason();
            }
            default -> {
                subject = "CourtWatch NYC: booking revoked";
                text = "The " + booking + " was revoked by an administrator. Reason: " + session.endReason();
            }
        }
        // A retry after one failed recipient must not email the others again.
        for (String email : sessions.recipientEmails(sessionId)) {
            if (!jobs.wasDelivered(job.id(), email)) {
                mailer.send(email, subject, text);
                jobs.recordDelivery(job.id(), email);
            }
        }
    }

    private void welcome(long accountId) {
        accounts.findById(accountId).ifPresent(account -> mailer.send(account.email(), "Welcome to CourtWatch NYC",
                "Hi " + account.fullName() + ",\n\n"
                        + "Your CourtWatch NYC account is active for permit " + account.permitNumber()
                        + ". You can sign in with this permit number or your email.\n\nHow it works:\n"
                        + "1. Write your name and permit number on the paper sheet at the courts.\n"
                        + "2. Open CourtWatch NYC, choose the court and time, and send a photo of your entry.\n"
                        + "3. After your session starts, check in from the courts.\n\n"
                        + "You can set a display name and a profile picture under Account."));
    }

    private void warningDecided(long warningId) {
        WarningRepository.WarningView warning = warnings.findView(warningId).orElse(null);
        if (warning == null || !(warning.status().equals("CONFIRMED") || warning.status().equals("DISMISSED"))) {
            return;
        }
        warnings.findAccountId(warningId).flatMap(accounts::findById).ifPresent(account -> mailer.send(account.email(),
                "CourtWatch NYC: warning " + warning.status().toLowerCase(),
                "Your " + warning.type().replace('_', ' ').toLowerCase() + " warning for " + warning.date()
                        + (warning.court() != null ? ", court " + warning.court() + " at " + warning.startTime() : "")
                        + " was " + warning.status().toLowerCase() + " by an administrator"
                        + (warning.appealedAt() != null ? " after your appeal. This decision is final." : ".")));
    }
}
