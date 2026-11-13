package nyu.cs6103.courtwatch.account;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

public final class PepperedPasswordEncoder implements PasswordEncoder {

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final String pepper;

    public PepperedPasswordEncoder(String pepper) {
        if (pepper == null || pepper.isBlank()) {
            throw new IllegalArgumentException("COURTWATCH_PASSWORD_PEPPER must not be blank");
        }
        this.pepper = pepper;
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return bcrypt.encode(rawPassword + pepper);
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        return bcrypt.matches(rawPassword + pepper, encodedPassword);
    }
}
