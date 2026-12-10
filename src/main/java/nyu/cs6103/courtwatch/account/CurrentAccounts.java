package nyu.cs6103.courtwatch.account;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import nyu.cs6103.courtwatch.web.ApiException;

@Component
public class CurrentAccounts {

    private final AccountRepository accounts;

    public CurrentAccounts(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public Account require(Authentication authentication) {
        return find(authentication)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in."));
    }

    /** The signed-in, active account, or empty for visitors on public pages. */
    public Optional<Account> find(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return Optional.empty();
        }
        return accounts.findByEmail(authentication.getName())
                .filter(account -> account.status() == Account.Status.ACTIVE);
    }
}
