package nyu.cs6103.courtwatch.admin;

import java.util.List;
import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.audit.AuditRepository;

@RestController
@RequestMapping("/api/admin")
public class AdminAccountController {

    private final AccountRepository accounts;
    private final AccountAdminService accountAdmin;
    private final AuditRepository audit;
    private final CurrentAccounts currentAccounts;

    public AdminAccountController(AccountRepository accounts, AccountAdminService accountAdmin, AuditRepository audit,
            CurrentAccounts currentAccounts) {
        this.accounts = accounts;
        this.accountAdmin = accountAdmin;
        this.audit = audit;
        this.currentAccounts = currentAccounts;
    }

    @GetMapping("/accounts")
    public List<AccountRepository.AccountSummary> search(@RequestParam(defaultValue = "") String q) {
        return accounts.search(q);
    }

    @PostMapping("/accounts/{id}/disable")
    public Map<String, String> disable(@PathVariable long id, Authentication authentication) {
        Account account = accountAdmin.setStatus(id, Account.Status.DISABLED, currentAccounts.require(authentication).id());
        return Map.of("status", account.status().name());
    }

    @PostMapping("/accounts/{id}/enable")
    public Map<String, String> enable(@PathVariable long id, Authentication authentication) {
        Account account = accountAdmin.setStatus(id, Account.Status.ACTIVE, currentAccounts.require(authentication).id());
        return Map.of("status", account.status().name());
    }

    /** Change log: every decision and modification, newest first. */
    @GetMapping("/audit")
    public List<AuditRepository.AuditEntry> audit(@RequestParam(defaultValue = "100") int limit) {
        return audit.recent(Math.max(1, Math.min(limit, 500)));
    }
}
