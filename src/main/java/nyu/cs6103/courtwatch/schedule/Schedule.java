package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.time.OffsetDateTime;

public record Schedule(long id, String venueName, LocalDate date, long publishedBy, OffsetDateTime publishedAt) {
}
