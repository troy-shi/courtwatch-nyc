package nyu.cs6103.courtwatch.schedule;

import java.time.LocalDate;
import java.time.OffsetDateTime;

/** One venue's published sheet for one day. */
public record Schedule(long id, long venueId, LocalDate date, long publishedBy, OffsetDateTime publishedAt) {
}
