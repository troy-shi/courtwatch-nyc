package nyu.cs6103.courtwatch.account;

import java.time.Clock;
import java.time.OffsetDateTime;

import java.io.IOException;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import org.springframework.web.multipart.MultipartFile;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.evidence.EvidenceProcessor;
import nyu.cs6103.courtwatch.evidence.EvidenceStorage;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/** A signed-in user's own name, password, and public profile. Email changes go through the emailed code. */
@Service
public class AccountService {

    /** Upload folder for processed profile pictures, separate from sheet evidence. */
    public static final String AVATARS = "avatars";

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final AuditRepository audit;
    private final TransactionTemplate transactions;
    private final EvidenceStorage storage;
    private final EvidenceProcessor processor;
    private final Clock clock;

    public AccountService(AccountRepository accounts, PasswordEncoder passwords, AuditRepository audit,
            PlatformTransactionManager transactionManager, EvidenceStorage storage, EvidenceProcessor processor,
            Clock clock) {
        this.accounts = accounts;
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
}
