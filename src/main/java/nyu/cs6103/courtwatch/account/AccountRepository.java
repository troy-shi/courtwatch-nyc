package nyu.cs6103.courtwatch.account;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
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

    /** The oldest active administrator, whatever its email was changed to. */
    public Optional<Long> findFirstAdminId() {
        return jdbc.sql("SELECT id FROM accounts WHERE role = 'ADMIN' AND status = 'ACTIVE' ORDER BY id LIMIT 1")
                .query(Long.class)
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
            String status, OffsetDateTime createdAt) {
    }

    public record AccountPage(List<AccountSummary> items, int page, int pageSize, long total) {
    }

    public static final int PAGE_SIZE = 20;

    /** Administrator search by name, email, or permit: an exact match first, then newest first, one page at a time. */
    public AccountPage search(String query, int page) {
        return search(query, page, null);
    }

    public AccountPage search(String query, int page, Account.Status status) {
        String pattern = "%" + (query == null ? "" : query.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")) + "%";
        String state = status == null ? "" : status.name();
        long total = jdbc.sql("""
                SELECT count(*) FROM accounts
                WHERE (lower(full_name) LIKE :pattern OR email LIKE :pattern OR lower(permit_number) LIKE :pattern)
                AND (:state = '' OR status = :state)
                """).param("pattern", pattern).param("state", state).query(Long.class).single();
        List<AccountSummary> items = jdbc.sql("""
                SELECT id, full_name, permit_number, email, role, status, created_at
                FROM accounts
                WHERE (lower(full_name) LIKE :pattern OR email LIKE :pattern OR lower(permit_number) LIKE :pattern)
                AND (:state = '' OR status = :state)
                ORDER BY (:exact IN (lower(full_name), email, lower(permit_number))) DESC, created_at DESC, id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("pattern", pattern)
                .param("state", state)
                .param("exact", query == null ? "" : query.trim().toLowerCase(Locale.ROOT))
                .param("limit", PAGE_SIZE)
                .param("offset", (long) page * PAGE_SIZE)
                .query((rs, row) -> {
                    return new AccountSummary(rs.getLong("id"), rs.getString("full_name"),
                            rs.getString("permit_number"), rs.getString("email"), rs.getString("role"),
                            rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class));
                })
                .list();
        return new AccountPage(items, page, PAGE_SIZE, total);
    }

    /** Throws DuplicateKeyException when another account already uses the permit number or the email. */
    /**
     * Also moves the account's live bookings to the new permit number: the one-session-per-day index counts permit
     * numbers, so a booking left under the old number would let the player book again today under the new one.
     */
    public void updateDetails(long id, String fullName, String permitNumber, String email) {
        jdbc.sql("UPDATE accounts SET full_name = :name, permit_number = :permit, email = :email WHERE id = :id")
                .param("id", id)
                .param("name", fullName.trim())
                .param("permit", normalizePermit(permitNumber))
                .param("email", normalizeEmail(email))
                .update();
        jdbc.sql("UPDATE session_participants SET permit_number = :permit WHERE account_id = :id AND released_at IS NULL")
                .param("id", id)
                .param("permit", normalizePermit(permitNumber))
                .update();
    }

    /** Throws DataIntegrityViolationException when any record still points at the account. */
    public void delete(long id) {
        jdbc.sql("DELETE FROM accounts WHERE id = :id").param("id", id).update();
    }

    /**
     * Erases the personal details of an account whose records must stay: its name, permit number, email,
     * password, and profile, here and where reports and sessions copied the permit number and the name.
     * The freed permit number and email can be used by a new account.
     */
    public void erase(long id, String permitNumber, String unusablePasswordHash) {
        String placeholder = "DELETED-" + id;
        jdbc.sql("""
                UPDATE accounts SET full_name = :name, permit_number = :placeholder, email = :email,
                       password_hash = :hash, display_name = NULL, avatar_name = NULL, bio = '', status = 'DELETED'
                WHERE id = :id
                """)
                .param("id", id)
                .param("name", DELETED_NAME)
                .param("placeholder", placeholder)
                .param("email", "deleted-" + id + "@deleted.invalid")
                .param("hash", unusablePasswordHash)
                .update();
        jdbc.sql("UPDATE session_participants SET permit_number = :placeholder WHERE account_id = :id")
                .param("id", id)
                .param("placeholder", placeholder)
                .update();
        jdbc.sql("UPDATE warnings SET comment = NULL WHERE account_id = :id AND comment IS NOT NULL").param("id", id).update();
        jdbc.sql("UPDATE reports SET note = NULL WHERE reporter_id = :id AND note IS NOT NULL").param("id", id).update();
        jdbc.sql("UPDATE report_participants SET full_name = :name, permit_number = :placeholder WHERE permit_number = :permit")
                .param("name", DELETED_NAME)
                .param("placeholder", placeholder)
                .param("permit", permitNumber)
                .update();
    }

    public static final String DELETED_NAME = "Deleted player";

    /**
     * Stores a new link and replaces any earlier one, so only the newest link works. With a cooldown edge, an
     * earlier link is replaced only if it expires before that moment; the check and the write are one statement,
     * so two requests at the same moment cannot both pass.
     *
     * @return false when the cooldown kept the earlier link
     */
    public boolean storePasswordLink(long accountId, String tokenHash, OffsetDateTime expiresAt,
            OffsetDateTime cooldownEdge) {
        JdbcClient.StatementSpec statement = jdbc.sql("""
                INSERT INTO password_links (account_id, token_hash, expires_at) VALUES (:id, :hash, :expires)
                ON CONFLICT (account_id) DO UPDATE SET token_hash = EXCLUDED.token_hash, expires_at = EXCLUDED.expires_at
                """ + (cooldownEdge == null ? "" : "WHERE password_links.expires_at <= :edge\n") + "RETURNING account_id")
                .param("id", accountId)
                .param("hash", tokenHash)
                .param("expires", expiresAt);
        if (cooldownEdge != null) {
            statement = statement.param("edge", cooldownEdge);
        }
        return statement.query(Long.class).optional().isPresent();
    }

    public record PasswordLink(long accountId, OffsetDateTime expiresAt) {
    }

    /** Locks the link for the rest of the transaction, so it can be used only once. */
    public Optional<PasswordLink> lockPasswordLink(String tokenHash) {
        return jdbc.sql("SELECT account_id, expires_at FROM password_links WHERE token_hash = :hash FOR UPDATE")
                .param("hash", tokenHash)
                .query((rs, row) -> new PasswordLink(rs.getLong("account_id"),
                        rs.getObject("expires_at", OffsetDateTime.class)))
                .optional();
    }

    public void deletePasswordLink(long accountId) {
        jdbc.sql("DELETE FROM password_links WHERE account_id = :id").param("id", accountId).update();
    }

    public void setStatus(long id, Account.Status status) {
        jdbc.sql("UPDATE accounts SET status = :status WHERE id = :id")
                .param("id", id)
                .param("status", status.name())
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

    /** Players sign in with their email or their permit number; both are unique. */
    public Optional<Account> findByLogin(String login) {
        String value = login == null ? "" : login.trim();
        return value.contains("@") ? findByEmail(value) : jdbc.sql(
                        "SELECT id, full_name, permit_number, email, password_hash, role, status, created_at "
                                + "FROM accounts WHERE permit_number = :permit")
                .param("permit", normalizePermit(value))
                .query(this::mapAccount)
                .optional();
    }

    /** Public profile: what anyone may see about a player. */
    public record Profile(String displayName, String avatarName, String bio) {
    }

    public Profile profile(long id) {
        return jdbc.sql("SELECT display_name, avatar_name, bio FROM accounts WHERE id = :id")
                .param("id", id)
                .query((rs, row) -> new Profile(rs.getString("display_name"), rs.getString("avatar_name"),
                        rs.getString("bio")))
                .single();
    }

    /** @return false when another account already uses that display name (case-insensitive) */
    public boolean updateProfile(long id, String displayName, String bio) {
        try {
            jdbc.sql("UPDATE accounts SET display_name = :displayName, bio = :bio WHERE id = :id")
                    .param("id", id)
                    .param("displayName", displayName)
                    .param("bio", bio)
                    .update();
            return true;
        } catch (DuplicateKeyException taken) {
            return false;
        }
    }

    public void updateAvatar(long id, String avatarName) {
        jdbc.sql("UPDATE accounts SET avatar_name = :avatar WHERE id = :id")
                .param("id", id)
                .param("avatar", avatarName)
                .update();
    }

    public void setDisplayNameIfMissing(long id, String displayName) {
        jdbc.sql("UPDATE accounts SET display_name = :displayName WHERE id = :id AND display_name IS NULL")
                .param("id", id)
                .param("displayName", displayName)
                .update();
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
                rs.getObject("created_at", OffsetDateTime.class));
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizePermit(String permitNumber) {
        return permitNumber.trim().toUpperCase(Locale.ROOT);
    }
}
