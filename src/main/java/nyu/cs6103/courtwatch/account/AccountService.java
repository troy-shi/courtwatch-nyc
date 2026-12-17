package nyu.cs6103.courtwatch.account;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.config.CourtWatchProperties;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.notification.Mailer;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;
import nyu.cs6103.courtwatch.web.RetryLaterException;

/**
 * A user's own name, password, and public profile, and the emailed link that sets a password. Email
 * changes go through the emailed code.
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    /** Upload folder for processed profile pictures, separate from sheet evidence. */
    public static final String AVATARS = "avatars";

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final AuditRepository audit;
    private final TransactionTemplate transactions;
    private final EvidenceStorage storage;
    private final EvidenceProcessor processor;
    private final Mailer mailer;
    private final boolean demoMode;
    private final String publicUrl;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AccountService(AccountRepository accounts, PasswordEncoder passwords, AuditRepository audit,
            PlatformTransactionManager transactionManager, EvidenceStorage storage, EvidenceProcessor processor,
            Mailer mailer, CourtWatchProperties properties, Clock clock) {
        this.accounts = accounts;
        this.mailer = mailer;
        this.demoMode = properties.demoMode();
        this.publicUrl = properties.publicUrl();
        this.passwords = passwords;
        this.audit = audit;
        this.storage = storage;
        this.processor = processor;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Future reports are matched against the new name; existing sessions keep the name they were confirmed with. */
    @Transactional
    public void changeName(Account account, String fullName) {
        accounts.updateName(account.id(), fullName);
        audit.record(account.id(), "ACCOUNT_NAME_CHANGED", "ACCOUNT", account.id(), null, OffsetDateTime.now(clock));
    }

    /** The display name is unique (ignoring case) so nobody can pose as another player. */
    public void updateProfile(Account account, String displayName, String bio) {
        String name = displayName.trim().replaceAll("\\s+", " ");
        if (!accounts.updateProfile(account.id(), name, bio == null ? "" : bio.trim())) {
            throw new ConflictException("That display name is already taken.");
        }
        audit.record(account.id(), "ACCOUNT_PROFILE_CHANGED", "ACCOUNT", account.id(), name, OffsetDateTime.now(clock));
    }

    /** Same checks as sheet photos (size, magic bytes, pixel limit); only the re-encoded square is kept. */
    public String changeAvatar(Account account, MultipartFile file) {
        EvidenceStorage.StagedEvidence staged = storage.stage(file);
        String name = UUID.randomUUID() + ".png";
        try {
            processor.avatar(staged.path(), storage.resolve(AVATARS, name));
        } catch (IOException exception) {
            throw ApiException.badRequest("That picture could not be read.");
        } finally {
            storage.deleteQuietly(staged.path());
        }
        replaceAvatar(account, name);
        return name;
    }

    public void removeAvatar(Account account) {
        replaceAvatar(account, null);
    }

    private void replaceAvatar(Account account, String name) {
        String previous = accounts.profile(account.id()).avatarName();
        accounts.updateAvatar(account.id(), name);
        if (previous != null) {
            storage.deleteQuietly(storage.resolve(AVATARS, previous));
        }
        audit.record(account.id(), name == null ? "ACCOUNT_AVATAR_REMOVED" : "ACCOUNT_AVATAR_CHANGED", "ACCOUNT",
                account.id(), null, OffsetDateTime.now(clock));
    }

    public void changePassword(Account account, String currentPassword, String newPassword) {
        if (currentPassword == null || !passwords.matches(currentPassword, account.passwordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "WRONG_PASSWORD", "Your current password is not correct.");
        }
        // BCrypt runs before the transaction; the hash and its audit row then commit together.
        String hash = passwords.encode(newPassword);
        transactions.executeWithoutResult(status -> {
            accounts.updatePasswordHash(account.id(), hash);
            audit.record(account.id(), "ACCOUNT_PASSWORD_CHANGED", "ACCOUNT", account.id(), null,
                    OffsetDateTime.now(clock));
        });
    }

    /** A long random secret; nobody knows it, so as a password it cannot be used to sign in. */
    public String randomSecret() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Why a set-password link is sent; it decides the wording, and a forgotten password also waits a minute. */
    public enum LinkPurpose { NEW_ACCOUNT, RESET, FORGOTTEN }

    /**
     * Emails the account a link that sets its password, valid for {@link #LINK_HOURS} hours and only once.
     * The secret is after the # in the link, so browsers never send it to a server in a Referer or a log line.
     *
     * @return false when there is no mail server and the email was only written to the server log (demo profile)
     */
    public boolean sendPasswordLink(long accountId, String siteUrl, LinkPurpose purpose) {
        Account account = accounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Account not found."));
        if (!mailer.delivers(account.email()) && !demoMode) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_NOT_CONFIGURED",
                    "Email is not set up on this server. Give the player a password in person instead.");
        }
        String token = randomSecret();
        OffsetDateTime expires = OffsetDateTime.now(clock).plusHours(LINK_HOURS);
        // A forgotten password gets at most one email a minute, so nobody can flood a player's inbox.
        OffsetDateTime cooldownEdge = purpose == LinkPurpose.FORGOTTEN ? expires.minusMinutes(1) : null;
        if (!accounts.storePasswordLink(accountId, sha256(token), expires, cooldownEdge)) {
            return mailer.delivers(account.email());
        }
        String link = siteUrl + "/set-password.html#" + token;
        String text = purpose == LinkPurpose.NEW_ACCOUNT
                ? "Hi " + account.fullName() + ",\n\nAn administrator added your CourtWatch NYC account for permit "
                        + account.permitNumber() + ". Open this link to choose your password (it works once, within "
                        + LINK_HOURS + " hours):\n\n" + link + "\n\nThen sign in with your permit number or this email."
                        + "\n\nHow it works:\n"
                        + "1. Write your name and permit number on the paper sheet at the courts.\n"
                        + "2. Open CourtWatch NYC at the courts and send a photo of today's sheet.\n"
                        + "3. After your session starts, check in from the courts."
                : "Hi " + account.fullName() + ",\n\nA new password was requested for your CourtWatch NYC account (permit "
                        + account.permitNumber() + "). Open this link to choose it (it works once, within " + LINK_HOURS
                        + " hours):\n\n" + link + "\n\nIf you did not ask for this, ignore this email: your password "
                        + "stays the same.";
        try {
            mailer.send(account.email(), purpose == LinkPurpose.NEW_ACCOUNT ? "Set your CourtWatch NYC password"
                    : "Reset your CourtWatch NYC password", text);
        } catch (RuntimeException failed) {
            throw new RetryLaterException("The email could not be sent. Try sending the link again in a minute.", 60);
        }
        if (purpose == LinkPurpose.FORGOTTEN) {
            audit.record(account.id(), "PASSWORD_RESET_REQUESTED", "ACCOUNT", account.id(), null, OffsetDateTime.now(clock));
        }
        return mailer.delivers(account.email());
    }

    /**
     * "Forgot password": emails a link to the active player account with this permit number or email. An administrator
     * cannot reset a password by email, so an inbox is never enough to take over the site. The caller
     * answers the same whether or not such an account exists, so nobody can find out who has one.
     */
    public void forgotPassword(String login, String siteUrl) {
        accounts.findByLogin(login).filter(account -> account.status() == Account.Status.ACTIVE
                && account.role() == Account.Role.PLAYER).ifPresent(account -> {
            try {
                sendPasswordLink(account.id(), siteUrl, LinkPurpose.FORGOTTEN);
            } catch (ApiException failed) {
                log.warn("Password reset email for account {} not sent: {}", account.id(), failed.getMessage());
            }
        });
    }

    public static final int LINK_HOURS = 24;

    /** The address in emailed links: the configured public address, else the one the current request came to. */
    public String siteUrl() {
        return StringUtils.hasText(publicUrl) ? publicUrl.replaceAll("/+$", "")
                : ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
    }

    /**
     * Sets the password from an emailed link and uses the link up, in one transaction.
     *
     * @return the account's email, the name the caller signs in with
     */
    public String setPasswordWithLink(String token, String newPassword) {
        String hash = passwords.encode(newPassword);
        return transactions.execute(status -> {
            AccountRepository.PasswordLink link = accounts.lockPasswordLink(sha256(token))
                    .filter(found -> OffsetDateTime.now(clock).isBefore(found.expiresAt()))
                    .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "LINK_INVALID",
                            "This link has expired or was already used. Ask an administrator for a new one."));
            Account account = accounts.findById(link.accountId())
                    .filter(found -> found.status() == Account.Status.ACTIVE)
                    .orElseThrow(() -> ApiException.forbidden("This account is disabled."));
            accounts.updatePasswordHash(account.id(), hash);
            accounts.deletePasswordLink(account.id());
            audit.record(account.id(), "ACCOUNT_PASSWORD_SET", "ACCOUNT", account.id(), null, OffsetDateTime.now(clock));
            return account.email();
        });
    }

    private static String sha256(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
