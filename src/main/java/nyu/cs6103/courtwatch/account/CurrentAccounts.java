package nyu.cs6103.courtwatch.account;

import org.springframework.http.HttpStatus;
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
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in.");
        }
        return accounts.findByEmail(authentication.getName())
                .filter(account -> account.status() == Account.Status.ACTIVE)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Please sign in."));
    }
}
