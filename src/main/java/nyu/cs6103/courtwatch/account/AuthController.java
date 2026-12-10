package nyu.cs6103.courtwatch.account;

import java.util.Map;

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
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AccountService accountService;
    private final AccountRepository accounts;
    private final UserDetailsService userDetails;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();

    public AuthController(AccountService accountService, AccountRepository accounts, UserDetailsService userDetails) {
        this.accountService = accountService;
        this.accounts = accounts;
        this.userDetails = userDetails;
    }

    /** The secret from the emailed link (after the #) and the password the player chose. */
    public record PasswordLinkRequest(@NotBlank @Size(max = 100) String token,
            @NotBlank @Size(min = 8, max = 72) String password) {
    }

    /** The permit number or the email of the account whose password was forgotten. */
    public record ForgotRequest(@NotBlank @Size(max = 254) String login) {
    }

    public record Me(boolean authenticated, Long id, String fullName, String permitNumber, String email, String role,
            String displayName, String avatarName) {
    }

    /**
     * Sets the password from an emailed link; the link then stops working. The player is signed in right
     * away, so there is no second form to fill in.
     */
    @PostMapping("/password-link")
    public Map<String, String> setPassword(@Valid @RequestBody PasswordLinkRequest request,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        signIn(accountService.setPasswordWithLink(request.token(), request.password()), httpRequest, httpResponse);
        return Map.of("status", "UPDATED");
    }

    /** The answer is the same whether or not the account exists, so nobody can find out who has one. */
    @PostMapping("/forgot-password")
    public Map<String, String> forgotPassword(@Valid @RequestBody ForgotRequest request) {
        accountService.forgotPassword(request.login(), accountService.siteUrl());
        return Map.of("status", "SENT_IF_FOUND");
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
