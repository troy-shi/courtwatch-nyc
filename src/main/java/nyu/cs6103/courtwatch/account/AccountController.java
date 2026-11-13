package nyu.cs6103.courtwatch.account;

import java.util.Map;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import nyu.cs6103.courtwatch.verification.EmailVerificationService;

/** The signed-in user's own profile: name, password, and a verified email change. */
@RestController
@RequestMapping("/api/account")
public class AccountController {

    private final AccountService accountService;
    private final EmailVerificationService verification;
    private final CurrentAccounts currentAccounts;

    public AccountController(AccountService accountService, EmailVerificationService verification,
            CurrentAccounts currentAccounts) {
        this.accountService = accountService;
        this.verification = verification;
        this.currentAccounts = currentAccounts;
    }

    public record NameRequest(@NotBlank @Size(max = 100) String fullName) {
    }

    public record PasswordRequest(@NotBlank String currentPassword, @NotBlank @Size(min = 8, max = 72) String newPassword) {
    }

    public record EmailCodeRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record EmailChangeRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "enter the 6-digit code from the email") String verificationCode) {
    }

    @PostMapping("/name")
    public Map<String, String> changeName(@Valid @RequestBody NameRequest request, Authentication authentication) {
        accountService.changeName(currentAccounts.require(authentication), request.fullName());
        return Map.of("status", "UPDATED");
    }

    @PostMapping("/password")
    public Map<String, String> changePassword(@Valid @RequestBody PasswordRequest request, Authentication authentication) {
        accountService.changePassword(currentAccounts.require(authentication), request.currentPassword(),
                request.newPassword());
        return Map.of("status", "UPDATED");
    }

    @PostMapping("/email/code")
    public EmailVerificationService.CodeSent emailCode(@Valid @RequestBody EmailCodeRequest request,
            Authentication authentication) {
        currentAccounts.require(authentication);
        return verification.sendCode(request.email());
    }

    /** The login name is the email, so the user signs in again with the new address. */
    @PostMapping("/email")
    public Map<String, String> changeEmail(@Valid @RequestBody EmailChangeRequest request,
            Authentication authentication, HttpServletRequest httpRequest) {
        Account account = currentAccounts.require(authentication);
        String email = verification.changeEmail(account.id(), request.email(), request.verificationCode());
        HttpSession session = httpRequest.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
        return Map.of("status", "UPDATED", "email", email);
    }
}
