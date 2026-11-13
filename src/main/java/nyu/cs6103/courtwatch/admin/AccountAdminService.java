package nyu.cs6103.courtwatch.admin;

import java.time.Clock;
import java.time.OffsetDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.audit.AuditRepository;
import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

/**
 * Disables or re-enables player accounts. A disabled account cannot sign in, and its open browser
 * sessions stop working on the next request. Administrators cannot disable themselves or another
 * administrator, so the console can never lock everyone out.
 */
@Service
public class AccountAdminService {

    private final AccountRepository accounts;
    private final AuditRepository audit;
    private final Clock clock;

    public AccountAdminService(AccountRepository accounts, AuditRepository audit, Clock clock) {
        this.accounts = accounts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public Account setStatus(long accountId, Account.Status status, long adminId) {
        Account target = accounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Account not found."));
        if (target.id() == adminId) {
            throw new ConflictException("You cannot change your own account status.");
        }
        if (target.role() == Account.Role.ADMIN) {
            throw new ConflictException("Administrator accounts cannot be disabled here.");
        }
        if (target.status() != status) {
            accounts.setStatus(accountId, status);
            audit.record(adminId, status == Account.Status.DISABLED ? "ACCOUNT_DISABLED" : "ACCOUNT_ENABLED",
                    "ACCOUNT", accountId, target.permitNumber(), OffsetDateTime.now(clock));
        }
        return accounts.findById(accountId).orElseThrow();
    }
}
