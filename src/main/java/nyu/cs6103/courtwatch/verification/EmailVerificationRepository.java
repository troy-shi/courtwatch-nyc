package nyu.cs6103.courtwatch.verification;

import java.time.OffsetDateTime;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class EmailVerificationRepository {

    private final JdbcClient jdbc;

    public EmailVerificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Pending(String codeHash, OffsetDateTime expiresAt, int attempts) {
    }

    /**
     * Stores a new code unless the address is still in its resend cooldown or has used up its
     * hourly sends. The check and the write are one statement, so two simultaneous requests
     * cannot both slip past the limit.
     *
     * @return true when the code was stored and may be sent
     */
    public boolean storeIfAllowed(String email, String codeHash, OffsetDateTime now, OffsetDateTime expiresAt,
            OffsetDateTime cooldownStart, OffsetDateTime windowStart, int maxSendsPerWindow) {
        return jdbc.sql("""
                INSERT INTO email_verifications
                       (email, code_hash, expires_at, attempts, last_sent_at, window_started_at, sends_in_window)
                VALUES (:email, :codeHash, :expiresAt, 0, :now, :now, 1)
                ON CONFLICT (email) DO UPDATE SET
                    code_hash = EXCLUDED.code_hash,
                    expires_at = EXCLUDED.expires_at,
                    attempts = 0,
                    last_sent_at = EXCLUDED.last_sent_at,
                    window_started_at = CASE WHEN email_verifications.window_started_at <= :windowStart
                                             THEN EXCLUDED.last_sent_at
                                             ELSE email_verifications.window_started_at END,
                    sends_in_window = CASE WHEN email_verifications.window_started_at <= :windowStart
                                           THEN 1
                                           ELSE email_verifications.sends_in_window + 1 END
                WHERE email_verifications.last_sent_at <= :cooldownStart
                  AND (email_verifications.window_started_at <= :windowStart
                       OR email_verifications.sends_in_window < :maxSends)
                RETURNING email
                """)
                .param("email", email)
                .param("codeHash", codeHash)
                .param("expiresAt", expiresAt)
                .param("now", now)
                .param("cooldownStart", cooldownStart)
                .param("windowStart", windowStart)
                .param("maxSends", maxSendsPerWindow)
                .query(String.class)
                .optional()
                .isPresent();
    }

    /** Locks the row for the rest of the transaction so concurrent guesses are counted one by one. */
    public Optional<Pending> lock(String email) {
        return jdbc.sql("SELECT code_hash, expires_at, attempts FROM email_verifications WHERE email = :email FOR UPDATE")
                .param("email", email)
                .query((rs, row) -> new Pending(rs.getString("code_hash"),
                        rs.getObject("expires_at", OffsetDateTime.class), rs.getInt("attempts")))
                .optional();
    }

    public void countAttempt(String email) {
        jdbc.sql("UPDATE email_verifications SET attempts = attempts + 1 WHERE email = :email")
                .param("email", email)
                .update();
    }

    public void delete(String email) {
        jdbc.sql("DELETE FROM email_verifications WHERE email = :email").param("email", email).update();
    }

    /** Undoes a stored code whose email could not be sent, so the user may retry at once. */
    public void deleteIfCode(String email, String codeHash) {
        jdbc.sql("DELETE FROM email_verifications WHERE email = :email AND code_hash = :codeHash")
                .param("email", email)
                .param("codeHash", codeHash)
                .update();
    }
}
