package nyu.cs6103.courtwatch.admin;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.account.Account;
import nyu.cs6103.courtwatch.account.AccountRepository;
import nyu.cs6103.courtwatch.account.AccountService;
import nyu.cs6103.courtwatch.account.CurrentAccounts;
import nyu.cs6103.courtwatch.audit.AuditRepository;

/** Accounts: search page by page, add, edit, reset a password, disable or enable, delete; and the change log. */
@RestController
@RequestMapping("/api/admin")
public class AdminAccountController {

    private final AccountRepository accounts;
    private final AccountAdminService accountAdmin;
    private final AuditRepository audit;
    private final CurrentAccounts currentAccounts;
    private final AccountService accountService;

    public AdminAccountController(AccountRepository accounts, AccountAdminService accountAdmin, AuditRepository audit,
            CurrentAccounts currentAccounts, AccountService accountService) {
        this.accounts = accounts;
        this.accountAdmin = accountAdmin;
        this.audit = audit;
        this.currentAccounts = currentAccounts;
        this.accountService = accountService;
    }

    /** Adding without a password emails the player a link to set one; editing ignores the password. */
    public record AccountRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9-]{3,40}\\s*", message = "use 3 to 40 letters, digits, or dashes")
            String permitNumber,
            @NotBlank @Email @Size(max = 254) String email,
            @Size(min = 8, max = 72) String password) {
    }

    /** No password: the player is emailed a link to set one. */
    public record PasswordRequest(@Size(min = 8, max = 72) String password) {
    }

    @GetMapping("/accounts")
    public AccountRepository.AccountPage search(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(required = false) Account.Status status) {
        return accounts.search(q, Math.max(0, page), status);
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody AccountRequest request, Authentication authentication) {
        AccountAdminService.Created created = accountAdmin.create(request.fullName(), request.permitNumber(),
                request.email(), request.password(), adminId(authentication), accountService.siteUrl());
        return result(created.account(), created.emailDelivered());
    }

    @PutMapping("/accounts/{id}")
    public Map<String, Object> update(@PathVariable long id, @Valid @RequestBody AccountRequest request,
            Authentication authentication) {
        return result(accountAdmin.update(id, request.fullName(), request.permitNumber(), request.email(),
                adminId(authentication)), null);
    }

    @PostMapping("/accounts/{id}/password")
    public Map<String, Object> resetPassword(@PathVariable long id, @Valid @RequestBody PasswordRequest request,
            Authentication authentication) {
        Boolean delivered = accountAdmin.resetPassword(id, request.password(), adminId(authentication),
                accountService.siteUrl());
        return result(accounts.findById(id).orElseThrow(), delivered);
    }

    @PostMapping("/accounts/{id}/disable")
    public Map<String, Object> disable(@PathVariable long id, Authentication authentication) {
        return result(accountAdmin.setStatus(id, Account.Status.DISABLED, adminId(authentication)), null);
    }

    @PostMapping("/accounts/{id}/enable")
    public Map<String, Object> enable(@PathVariable long id, Authentication authentication) {
        return result(accountAdmin.setStatus(id, Account.Status.ACTIVE, adminId(authentication)), null);
    }

    /** REMOVED: the account never did anything and is gone; ERASED: its records stay without personal details. */
    @DeleteMapping("/accounts/{id}")
    public Map<String, String> delete(@PathVariable long id, Authentication authentication) {
        return Map.of("outcome", accountAdmin.delete(id, adminId(authentication)).name());
    }

    /** Change log: every decision and modification, newest first. */
    @GetMapping("/audit")
    public List<AuditRepository.AuditEntry> audit(@RequestParam(defaultValue = "100") int limit) {
        return audit.recent(Math.max(1, Math.min(limit, 500)));
    }

    @GetMapping("/audit/search")
    public AuditRepository.AuditPage searchAudit(@RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page) {
        return audit.search(q, type, date, Math.max(0, page));
    }

    private long adminId(Authentication authentication) {
        return currentAccounts.require(authentication).id();
    }

    /** emailDelivered is left out when no email was involved; false means it went to the server log (demo). */
    private static Map<String, Object> result(Account account, Boolean emailDelivered) {
        Map<String, Object> body = new HashMap<>();
        body.put("id", account.id());
        body.put("status", account.status().name());
        if (emailDelivered != null) {
            body.put("emailDelivered", emailDelivered);
        }
        return body;
    }
}
