package nyu.cs6103.courtwatch.account;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.web.ApiException;

/** A signed-in user's own name and password. Email changes go through the emailed code. */
@Service
public class AccountService {

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;
    private final AuditRepository audit;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public AccountService(AccountRepository accounts, PasswordEncoder passwords, AuditRepository audit,
            PlatformTransactionManager transactionManager, Clock clock) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.audit = audit;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Future reports are matched against the new name; existing sessions keep the name they were confirmed with. */
    @Transactional
    public void changeName(Account account, String fullName) {
        accounts.updateName(account.id(), fullName);
        audit.record(account.id(), "ACCOUNT_NAME_CHANGED", "ACCOUNT", account.id(), null, OffsetDateTime.now(clock));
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
