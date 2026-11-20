package nyu.cs6103.courtwatch.verification;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.job.BackgroundJob;
import nyu.cs6103.courtwatch.job.JobRepository;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Registration with an emailed six-digit code. The code is stored only as an HMAC, expires,
 * allows a limited number of guesses, and is consumed in the same transaction that creates the
 * account.
 */
@Service
public class EmailVerificationService {

    private static final String DUPLICATE_MESSAGE = "That email or permit number is already linked to an account. "
            + "If the permit is yours, contact an administrator.";

    private final EmailVerificationRepository verifications;
    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final VerificationMailer mailer;
    private final AuditRepository audit;
    private final JobRepository jobs;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final CourtWatchProperties.Verification limits;
    private final SecretKeySpec hmacKey;
    private final SecureRandom random = new SecureRandom();

    public EmailVerificationService(EmailVerificationRepository verifications, AccountRepository accounts,
            PasswordEncoder passwords, VerificationMailer mailer, AuditRepository audit, JobRepository jobs,
            TransactionTemplate transactions, Clock clock, CourtWatchProperties properties) {
        this.verifications = verifications;
        this.accounts = accounts;
        this.passwords = passwords;
        this.mailer = mailer;
        this.audit = audit;
        this.jobs = jobs;
        this.transactions = transactions;
        this.clock = clock;
        this.limits = properties.verification();
        this.hmacKey = new SecretKeySpec(properties.passwordPepper().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    public record CodeSent(String email, int validMinutes, int resendAfterSeconds, VerificationMailer.Delivery delivery) {
    }

    public CodeSent sendCode(String rawEmail) {
        String email = normalize(rawEmail);
        if (accounts.findByEmail(email).isPresent()) {
            throw new ConflictException("That email is already linked to an account.");
        }
        String code = "%06d".formatted(random.nextInt(1_000_000));
        String codeHash = hash(email, code);
        OffsetDateTime now = OffsetDateTime.now(clock);
        boolean stored = verifications.storeIfAllowed(email, codeHash, now, now.plusMinutes(limits.codeTtlMinutes()),
                now.minusSeconds(limits.resendCooldownSeconds()), now.minusHours(1), limits.maxSendsPerHour());
        if (!stored) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS",
                    "A code was sent to this email recently. Wait a minute, then ask again.");
        }
        try {
            mailer.send(email, code, limits.codeTtlMinutes());
        } catch (RuntimeException exception) {
            verifications.deleteIfCode(email, codeHash);
            throw exception;
        }
        return new CodeSent(email, limits.codeTtlMinutes(), limits.resendCooldownSeconds(), mailer.delivery());
    }

    private enum Outcome {
        DONE, NO_CODE, TOO_MANY_ATTEMPTS, EXPIRED, WRONG_CODE, DUPLICATE
    }

    private record Result<T>(Outcome outcome, T value) {
    }

    /** The new account and the permit number the server assigned to it. */
    public record Registered(long accountId, String permitNumber) {
    }

    public Registered register(String fullName, String rawPermit, String rawEmail, String rawPassword, String code) {
        String permitNumber = AccountRepository.normalizePermit(rawPermit);
        String email = normalize(rawEmail);
        // Hash the password before the transaction so the row lock is held only briefly.
        String passwordHash = passwords.encode(rawPassword);
        return withVerifiedCode(email, code, () -> {
            long id = accounts.insert(fullName, permitNumber, email, passwordHash, Account.Role.PLAYER);
            audit.record(id, "ACCOUNT_REGISTERED", "ACCOUNT", id, permitNumber, OffsetDateTime.now(clock));
            // The welcome email is a durable job, so a mail outage never blocks or undoes registration.
            jobs.enqueue(BackgroundJob.NOTIFY_WELCOME, "ACCOUNT", id, "welcome:" + id);
            return new Registered(id, permitNumber);
        });
    }

    /** Moves an existing account to a new, verified address. The caller signs the user out afterwards. */
    public String changeEmail(long accountId, String rawEmail, String code) {
        String email = normalize(rawEmail);
        return withVerifiedCode(email, code, () -> {
            accounts.updateEmail(accountId, email);
            audit.record(accountId, "ACCOUNT_EMAIL_CHANGED", "ACCOUNT", accountId, null, OffsetDateTime.now(clock));
            return email;
        });
    }

    /**
     * Checks the emailed code and, only when it matches, runs the change and consumes the code in
     * the same transaction. Wrong guesses are counted and committed; a duplicate email rolls back.
     */
    private <T> T withVerifiedCode(String email, String code, java.util.function.Supplier<T> change) {
        Result<T> result = transactions.execute(status -> {
            Optional<EmailVerificationRepository.Pending> pending = verifications.lock(email);
            if (pending.isEmpty()) {
                return new Result<T>(Outcome.NO_CODE, null);
            }
            if (pending.get().attempts() >= limits.maxAttempts()) {
                return new Result<T>(Outcome.TOO_MANY_ATTEMPTS, null);
            }
            if (!OffsetDateTime.now(clock).isBefore(pending.get().expiresAt())) {
                return new Result<T>(Outcome.EXPIRED, null);
            }
            // Counted and committed even when the code is wrong.
            verifications.countAttempt(email);
            if (code == null || !MessageDigest.isEqual(hash(email, code).getBytes(StandardCharsets.US_ASCII),
                    pending.get().codeHash().getBytes(StandardCharsets.US_ASCII))) {
                return new Result<T>(Outcome.WRONG_CODE, null);
            }
            try {
                T value = change.get();
                verifications.delete(email);
                return new Result<T>(Outcome.DONE, value);
            } catch (DuplicateKeyException exception) {
                // The email was taken meanwhile. PostgreSQL has aborted the transaction.
                status.setRollbackOnly();
                return new Result<T>(Outcome.DUPLICATE, null);
            }
        });
        return switch (result.outcome()) {
            case DONE -> result.value();
            case DUPLICATE -> throw new ConflictException(DUPLICATE_MESSAGE);
            case NO_CODE -> throw invalid("Ask for a verification code for this email first.");
            case TOO_MANY_ATTEMPTS -> throw invalid("Too many wrong codes. Ask for a new code.");
            case EXPIRED -> throw invalid("This code has expired. Ask for a new code.");
            case WRONG_CODE -> throw invalid("That verification code is not correct.");
        };
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VERIFICATION_FAILED", message);
    }

    static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String hash(String email, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(hmacKey);
            return HexFormat.of().formatHex(mac.doFinal((email + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("HmacSHA256 unavailable", exception);
        }
    }
}
