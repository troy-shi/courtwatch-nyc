package nyu.cs6103.courtwatch.account;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import nyu.cs6103.courtwatch.verification.EmailVerificationService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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
    private final UserDetailsService userDetails;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthController(EmailVerificationService verification, AccountRepository accounts,
            UserDetailsService userDetails) {
        this.verification = verification;
        this.accounts = accounts;
        this.userDetails = userDetails;
    }

    public record CodeRequest(@NotBlank @Email @Size(max = 254) String email) {
    }

    public record RegisterRequest(
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Pattern(regexp = "\\s*[A-Za-z0-9-]{3,40}\\s*", message = "enter the permit number printed on your permit")
            String permitNumber,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Pattern(regexp = "\\d{6}", message = "enter the 6-digit code from the email")
            String verificationCode) {
    }

    public record Me(boolean authenticated, Long id, String fullName, String permitNumber, String email, String role,
            String displayName, String avatarName) {
    }

    /** Step 1 of registration: email a six-digit code to the address. */
    @PostMapping("/verification-code")
    public EmailVerificationService.CodeSent sendCode(@Valid @RequestBody CodeRequest request) {
        return verification.sendCode(request.email());
    }

    /**
     * Step 2: activate the player's own NYC Parks permit number, only when the emailed code matches.
     * A permit can be activated once. The new user is signed in right away, so there is no second login form.
     */
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public EmailVerificationService.Registered register(@Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        EmailVerificationService.Registered created = verification.register(request.fullName(), request.permitNumber(),
                request.email(), request.password(), request.verificationCode());
        signIn(request.email(), httpRequest, httpResponse);
        return created;
    }

    /** Same result as a form login: a fresh session id (no session fixation) holding the security context. */
    private void signIn(String email, HttpServletRequest request, HttpServletResponse response) {
        UserDetails user = userDetails.loadUserByUsername(email);
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(user, null,
                user.getAuthorities());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        contextRepository.saveContext(context, request, response);
    }

    @GetMapping("/me")
    public Me me(Authentication authentication) {
        Me anonymous = new Me(false, null, null, null, null, null, null, null);
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return anonymous;
        }
        return accounts.findByEmail(authentication.getName())
                .map(account -> {
                    AccountRepository.Profile profile = accounts.profile(account.id());
                    return new Me(true, account.id(), account.fullName(), account.permitNumber(), account.email(),
                            account.role().name(), profile.displayName(), profile.avatarName());
                })
                .orElse(anonymous);
    }

    /** Touching the token makes Spring Security write the XSRF-TOKEN cookie the pages read. */
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("headerName", token.getHeaderName());
    }
}
