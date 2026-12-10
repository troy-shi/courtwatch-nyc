package nyu.cs6103.courtwatch.account;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import nyu.cs6103.courtwatch.web.ConflictException;

@Service
public class RegistrationService {

    private final AccountRepository accounts;
    private final PasswordEncoder passwords;

    public RegistrationService(AccountRepository accounts, PasswordEncoder passwords) {
        this.accounts = accounts;
        this.passwords = passwords;
    }

    @Transactional
    public long register(String fullName, String permitNumber, String email, String rawPassword) {
        try {
            return accounts.insert(fullName, permitNumber, email, passwords.encode(rawPassword), Account.Role.PLAYER);
        } catch (DuplicateKeyException exception) {
            throw new ConflictException("That email or permit number is already linked to an account.");
        }
    }

    @Transactional
    public long createAdministrator(String fullName, String permitNumber, String email, String rawPassword) {
        return accounts.insert(fullName, permitNumber, email, passwords.encode(rawPassword), Account.Role.ADMIN);
    }
}
