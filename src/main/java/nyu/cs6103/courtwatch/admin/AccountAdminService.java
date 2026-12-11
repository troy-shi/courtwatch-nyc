package nyu.cs6103.courtwatch.admin;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.AccountService;
import nyu.cs6103.courtwatch.account.RegistrationService;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Administrators add, edit, disable, and delete player accounts. A disabled account cannot sign in, and
 * its open browser sessions stop working on the next request. Administrators cannot change themselves
 * or another administrator here, so the console can never lock everyone out.
 */
@Service
public class AccountAdminService {

    private final AccountRepository accounts;
    private final AccountService accountService;
    private final RegistrationService registration;
    private final PasswordEncoder passwords;
    private final AuditRepository audit;
    private final EvidenceStorage storage;
    private final EvidenceRepository evidence;
    private final TransactionTemplate transactions;
    /** A savepoint inside the running transaction: a refused delete undoes only itself. */
    private final TransactionTemplate savepoint;
    private final Clock clock;

    public AccountAdminService(AccountRepository accounts, AccountService accountService,
            RegistrationService registration, PasswordEncoder passwords, AuditRepository audit,
            EvidenceStorage storage, EvidenceRepository evidence, PlatformTransactionManager transactionManager,
            Clock clock) {
        this.accounts = accounts;
        this.accountService = accountService;
        this.registration = registration;
        this.passwords = passwords;
        this.audit = audit;
        this.storage = storage;
        this.evidence = evidence;
        this.transactions = new TransactionTemplate(transactionManager);
        this.savepoint = new TransactionTemplate(transactionManager);
        this.savepoint.setPropagationBehavior(TransactionDefinition.PROPAGATION_NESTED);
        this.clock = clock;
    }

    /** emailDelivered: null when the administrator gave a password; for a link, whether the email left the server. */
    public record Created(Account account, Boolean emailDelivered) {
    }

    /**
     * Adds a player. With a password the administrator tells it in person; without one the player is
     * emailed a set-password link, and until then the account has a random password nobody knows.
     */
    public Created create(String fullName, String permitNumber, String email, String password, long adminId,
            String siteUrl) {
        long id = transactions.execute(status -> {
            long created = registration.register(fullName, permitNumber, email,
                    password != null ? password : accountService.randomSecret());
            audit.record(adminId, "ACCOUNT_CREATED", "ACCOUNT", created, AccountRepository.normalizePermit(permitNumber),
                    now());
            return created;
        });
        Boolean delivered = password == null
                ? accountService.sendPasswordLink(id, siteUrl, AccountService.LinkPurpose.NEW_ACCOUNT) : null;
        return new Created(accounts.findById(id).orElseThrow(), delivered);
    }

    public Account update(long accountId, String fullName, String permitNumber, String email, long adminId) {
        editable(accountId, adminId);
        transactions.executeWithoutResult(status -> {
            try {
                accounts.updateDetails(accountId, fullName, permitNumber, email);
            } catch (DuplicateKeyException taken) {
                throw new ConflictException(String.valueOf(taken.getMessage()).contains("session_participants_one_per_day_idx")
                        ? "That permit number is already in a booking on a day this player has one, so it cannot be moved."
                        : "That email or permit number is already linked to another account.");
            }
            audit.record(adminId, "ACCOUNT_UPDATED", "ACCOUNT", accountId, AccountRepository.normalizePermit(permitNumber),
                    now());
        });
        return accounts.findById(accountId).orElseThrow();
    }

    /**
     * Sets a new password the administrator tells the player, or (without one) emails a set-password link.
     *
     * @return for a link, whether the email really left the server; null for a password set here
     */
    public Boolean resetPassword(long accountId, String password, long adminId, String siteUrl) {
        editable(accountId, adminId);
        if (password == null) {
            boolean delivered = accountService.sendPasswordLink(accountId, siteUrl, AccountService.LinkPurpose.RESET);
            audit.record(adminId, "PASSWORD_LINK_SENT", "ACCOUNT", accountId, null, now());
            return delivered;
        }
        String hash = passwords.encode(password);
        transactions.executeWithoutResult(status -> {
            accounts.updatePasswordHash(accountId, hash);
            accounts.deletePasswordLink(accountId);
            audit.record(adminId, "ACCOUNT_PASSWORD_RESET", "ACCOUNT", accountId, null, now());
        });
        return null;
    }

    public Account setStatus(long accountId, Account.Status status, long adminId) {
        Account target = editable(accountId, adminId);
        if (target.status() != status) {
            transactions.executeWithoutResult(tx -> {
                accounts.setStatus(accountId, status);
                audit.record(adminId, status == Account.Status.DISABLED ? "ACCOUNT_DISABLED" : "ACCOUNT_ENABLED",
                        "ACCOUNT", accountId, target.permitNumber(), now());
            });
        }
        return accounts.findById(accountId).orElseThrow();
    }

    public enum Deleted { REMOVED, ERASED }

    /**
     * An account nothing points at is removed. One that was used (reports, sessions, warnings, changes)
     * keeps its records: the database refuses the removal, the savepoint undoes just that, and the
     * account's personal details are erased instead, in the same transaction. The photos of the sheet it sent show
     * its handwriting, so their files are deleted too once that is committed; photos other players sent stay.
     */
    public Deleted delete(long accountId, long adminId) {
        Account target = editable(accountId, adminId);
        String unusableHash = passwords.encode(accountService.randomSecret());
        String avatar = accounts.profile(accountId).avatarName();
        List<EvidenceRepository.EvidenceFile> photos = new ArrayList<>();
        Deleted outcome = transactions.execute(status -> {
            Deleted result;
            try {
                savepoint.executeWithoutResult(inner -> accounts.delete(accountId));
                result = Deleted.REMOVED;
            } catch (DataIntegrityViolationException used) {
                photos.addAll(evidence.eraseSentBy(accountId));
                accounts.erase(accountId, target.permitNumber(), unusableHash);
                result = Deleted.ERASED;
            }
            audit.eraseDetails("ACCOUNT", accountId);
            audit.record(adminId, "ACCOUNT_DELETED", "ACCOUNT", accountId,
                    result == Deleted.REMOVED ? "removed" : "personal details erased, records kept", now());
            return result;
        });
        if (avatar != null) {
            storage.deleteQuietly(storage.resolve(AccountService.AVATARS, avatar));
        }
        for (EvidenceRepository.EvidenceFile photo : photos) {
            storage.deleteQuietly(storage.resolve("original", photo.storageName()));
            if (photo.processedName() != null) storage.deleteQuietly(storage.resolve("processed", photo.processedName()));
            if (photo.thumbnailName() != null) storage.deleteQuietly(storage.resolve("processed", photo.thumbnailName()));
        }
        return outcome;
    }

    private Account editable(long accountId, long adminId) {
        Account target = accounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Account not found."));
        if (target.id() == adminId) {
            throw new ConflictException("You cannot change your own account here.");
        }
        if (target.role() == Account.Role.ADMIN) {
            throw new ConflictException("Administrator accounts cannot be changed here.");
        }
        if (target.status() == Account.Status.DELETED) {
            throw new ConflictException("This account was deleted.");
        }
        return target;
    }

    private OffsetDateTime now() {
        return OffsetDateTime.now(clock);
    }
}
