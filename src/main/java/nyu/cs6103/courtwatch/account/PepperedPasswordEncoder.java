package nyu.cs6103.courtwatch.account;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * BCrypt reads at most 72 bytes, so the password is first keyed with the pepper through HMAC-SHA256: a password of
 * any length becomes 44 characters, and the pepper never shares the 72 bytes with it. Hashes made before this
 * change (BCrypt of password + pepper) still match, so existing accounts keep their passwords.
 */
public final class PepperedPasswordEncoder implements PasswordEncoder {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final String pepper;
    private final SecretKeySpec key;

    public PepperedPasswordEncoder(String pepper) {
        if (pepper == null || pepper.isBlank()) {
            throw new IllegalArgumentException("COURTWATCH_PASSWORD_PEPPER must not be blank");
        }
        this.pepper = pepper;
        this.key = new SecretKeySpec(pepper.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Override
    public String encode(CharSequence rawPassword) {
        return bcrypt.encode(keyed(rawPassword));
    }

    @Override
    public boolean matches(CharSequence rawPassword, String encodedPassword) {
        if (bcrypt.matches(keyed(rawPassword), encodedPassword)) {
            return true;
        }
        String legacy = rawPassword + pepper;
        return legacy.getBytes(StandardCharsets.UTF_8).length <= BCRYPT_MAX_BYTES && bcrypt.matches(legacy, encodedPassword);
    }

    private String keyed(CharSequence rawPassword) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return Base64.getEncoder().encodeToString(mac.doFinal(rawPassword.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HmacSHA256 is part of every Java runtime", impossible);
        }
    }
}
