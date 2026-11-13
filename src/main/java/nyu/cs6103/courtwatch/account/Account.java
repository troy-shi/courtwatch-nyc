package nyu.cs6103.courtwatch.account;

import java.time.OffsetDateTime;

public record Account(
        long id,
        String fullName,
        String permitNumber,
        String email,
        String passwordHash,
        Role role,
        Status status,
        OffsetDateTime createdAt) {

    public enum Role { PLAYER, ADMIN }

    public enum Status { ACTIVE, DISABLED }
}
