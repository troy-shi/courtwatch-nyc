package nyu.cs6103.courtwatch.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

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
