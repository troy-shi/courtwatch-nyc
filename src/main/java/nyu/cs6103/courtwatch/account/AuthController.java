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

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final RegistrationService registration;
    private final AccountRepository accounts;

    public AuthController(RegistrationService registration, AccountRepository accounts) {
        this.registration = registration;
        this.accounts = accounts;
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Size(max = 40) @Pattern(regexp = "[A-Za-z0-9-]+", message = "use letters, digits, and dashes")
            String permitNumber,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record Me(boolean authenticated, Long id, String fullName, String permitNumber, String email, String role) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest request) {
        long id = registration.register(request.fullName(), request.permitNumber(), request.email(), request.password());
        return Map.of("id", id);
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
