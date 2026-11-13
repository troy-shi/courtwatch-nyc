package nyu.cs6103.courtwatch.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    /** Synthetic permit format: this prefix plus four digits from {@code permit_number_seq}. */
    public static final String PERMIT_PREFIX = "TEST-";

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findByEmail(String email) {
        return jdbc.sql("""
                SELECT id, full_name, permit_number, email, password_hash, role, status, created_at
                FROM accounts
                WHERE email = :email
                """)
                .param("email", normalizeEmail(email))
                .query(this::mapAccount)
                .optional();
    }

    public Optional<Account> findById(long id) {
        return jdbc.sql("""
                SELECT id, full_name, permit_number, email, password_hash, role, status, created_at
                FROM accounts
                WHERE id = :id
                """)
                .param("id", id)
                .query(this::mapAccount)
                .optional();
    }

    public Optional<Long> findActiveIdByPermit(String permitNumber) {
        return jdbc.sql("""
                SELECT id FROM accounts
                WHERE permit_number = :permit AND status = 'ACTIVE'
                """)
                .param("permit", normalizePermit(permitNumber))
                .query(Long.class)
                .optional();
    }

    public long insert(String fullName, String permitNumber, String email, String passwordHash, Account.Role role) {
        return jdbc.sql("""
                INSERT INTO accounts (full_name, permit_number, email, password_hash, role)
                VALUES (:fullName, :permitNumber, :email, :passwordHash, :role)
                RETURNING id
                """)
                .param("fullName", fullName.trim())
                .param("permitNumber", normalizePermit(permitNumber))
                .param("email", normalizeEmail(email))
                .param("passwordHash", passwordHash)
                .param("role", role.name())
                .query(Long.class)
                .single();
    }

    public record AccountSummary(long id, String fullName, String permitNumber, String email, String role,
            String status, java.time.OffsetDateTime createdAt) {
    }

    /** Administrator search by name, email, or permit; newest first. */
    public java.util.List<AccountSummary> search(String query) {
        String pattern = "%" + (query == null ? "" : query.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        return jdbc.sql("""
                SELECT id, full_name, permit_number, email, role, status, created_at
                FROM accounts
                WHERE lower(full_name) LIKE :pattern OR email LIKE :pattern OR lower(permit_number) LIKE :pattern
                ORDER BY created_at DESC, id DESC
                LIMIT 100
                """)
                .param("pattern", pattern)
                .query((rs, row) -> new AccountSummary(rs.getLong("id"), rs.getString("full_name"),
                        rs.getString("permit_number"), rs.getString("email"), rs.getString("role"),
                        rs.getString("status"), rs.getObject("created_at", java.time.OffsetDateTime.class)))
                .list();
    }

    public void setStatus(long id, Account.Status status) {
        jdbc.sql("UPDATE accounts SET status = :status WHERE id = :id")
                .param("id", id)
                .param("status", status.name())
                .update();
    }

    public void updateName(long id, String fullName) {
        jdbc.sql("UPDATE accounts SET full_name = :name WHERE id = :id")
                .param("id", id)
                .param("name", fullName.trim())
                .update();
    }

    public void updatePasswordHash(long id, String passwordHash) {
        jdbc.sql("UPDATE accounts SET password_hash = :hash WHERE id = :id")
                .param("id", id)
                .param("hash", passwordHash)
                .update();
    }

    /** Throws DuplicateKeyException when another account already uses the address. */
    public void updateEmail(long id, String email) {
        jdbc.sql("UPDATE accounts SET email = :email WHERE id = :id")
                .param("id", id)
                .param("email", normalizeEmail(email))
                .update();
    }

    /**
     * Next unused permit number. Sequence values are unique even under concurrency; numbers that
     * were assigned by hand (seeded demo accounts) are skipped.
     *
     * @return empty when all four-digit numbers are used up
     */
    public Optional<String> nextFreePermitNumber() {
        while (true) {
            long number;
            try {
                number = jdbc.sql("SELECT nextval('permit_number_seq')").query(Long.class).single();
            } catch (DataAccessException exhausted) {
                return Optional.empty();
            }
            String candidate = PERMIT_PREFIX + number;
            boolean taken = jdbc.sql("SELECT EXISTS (SELECT 1 FROM accounts WHERE permit_number = :permit)")
                    .param("permit", candidate)
                    .query(Boolean.class)
                    .single();
            if (!taken) {
                return Optional.of(candidate);
            }
        }
    }

    private Account mapAccount(ResultSet rs, int rowNumber) throws SQLException {
        return new Account(
                rs.getLong("id"),
                rs.getString("full_name"),
                rs.getString("permit_number"),
                rs.getString("email"),
                rs.getString("password_hash"),
                Account.Role.valueOf(rs.getString("role")),
                Account.Status.valueOf(rs.getString("status")),
                rs.getObject("created_at", java.time.OffsetDateTime.class));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizePermit(String permitNumber) {
        return permitNumber.trim().toUpperCase(Locale.ROOT);
    }
}
