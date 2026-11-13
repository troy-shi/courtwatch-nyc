package nyu.cs6103.courtwatch.account;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.verification.EmailVerificationService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final EmailVerificationService verification;
    private final AccountRepository accounts;

    public AuthController(EmailVerificationService verification, AccountRepository accounts) {
        this.verification = verification;
        this.accounts = accounts;
    }

    public record CodeRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "enter the 6-digit code from the email")
            String verificationCode) {
    }

    public record Me(boolean authenticated, Long id, String fullName, String permitNumber, String email, String role) {
    }

    /** Step 1 of registration: email a six-digit code to the address. */
    @PostMapping("/verification-code")
    public EmailVerificationService.CodeSent sendCode(@Valid @RequestBody CodeRequest request) {
        return verification.sendCode(request.email());
    }

    /** Step 2: create the account only when the emailed code matches; the server assigns the permit number. */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public EmailVerificationService.Registered register(@Valid @RequestBody RegisterRequest request) {
        return verification.register(request.fullName(), request.email(), request.password(),
                request.verificationCode());
    }

    @GetMapping("/me")
    public Me me(Authentication authentication) {
        Me anonymous = new Me(false, null, null, null, null, null);
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return anonymous;
        }
        return accounts.findByEmail(authentication.getName())
                .map(account -> new Me(true, account.id(), account.fullName(), account.permitNumber(), account.email(),
                        account.role().name()))
                .orElse(anonymous);
    }

    /** Touching the token makes Spring Security write the XSRF-TOKEN cookie the pages read. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName());
    }
}
