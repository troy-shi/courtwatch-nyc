package nyu.cs6103.courtwatch.schedule;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import nyu.cs6103.courtwatch.web.ApiException;
import nyu.cs6103.courtwatch.web.ConflictException;

@Repository
public class VenueRepository {

    private static final String SELECT = """
            SELECT id, slug, name, address, description, latitude, longitude, radius_meters, court_count,
                   opens_at, closes_at, cover_image, hidden
            FROM venues
            """;

    /** What an administrator enters when adding or editing a venue. */
    public record VenueInput(String slug, String name, String address, String description, double latitude,
            double longitude, int radiusMeters, int courtCount, LocalTime opens, LocalTime closes, String coverImage) {
    }

    private final JdbcClient jdbc;

    public VenueRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every venue, hidden ones included: for administrators. */
    public List<Venue> findAll() {
        return jdbc.sql(SELECT + " ORDER BY name").query(this::map).list();
    }

    /** The venues players see and report at. */
    public List<Venue> findVisible() {
        return jdbc.sql(SELECT + " WHERE NOT hidden ORDER BY name").query(this::map).list();
    }

    public void setHidden(long id, boolean hidden) {
        jdbc.sql("UPDATE venues SET hidden = :hidden WHERE id = :id").param("id", id).param("hidden", hidden).update();
    }

    public Optional<Venue> findById(long id) {
        return jdbc.sql(SELECT + " WHERE id = :id").param("id", id).query(this::map).optional();
    }

    public Optional<Venue> findBySlug(String slug) {
        return jdbc.sql(SELECT + " WHERE slug = :slug").param("slug", slug).query(this::map).optional();
    }

    public Venue require(long id) {
        return findById(id).orElseThrow(() -> ApiException.notFound("Venue not found."));
    }

    /** A venue players can open and report at by its link; a hidden one is not found. */
    public Venue requireSlug(String slug) {
        return findBySlug(slug).filter(venue -> !venue.hidden()).orElseThrow(() -> ApiException.notFound("Venue not found."));
    }

    public long insert(VenueInput input) {
        try {
            return params(jdbc.sql("""
                    INSERT INTO venues (slug, name, address, description, latitude, longitude, radius_meters,
                                        court_count, opens_at, closes_at, cover_image)
                    VALUES (:slug, :name, :address, :description, :latitude, :longitude, :radius, :courts,
                            :opens, :closes, :cover)
                    RETURNING id
                    """), input).query(Long.class).single();
        } catch (DuplicateKeyException duplicate) {
            throw new ConflictException("Another venue already uses that name or short name.");
        }
    }

    public void update(long id, VenueInput input) {
        try {
            params(jdbc.sql("""
                    UPDATE venues SET slug = :slug, name = :name, address = :address, description = :description,
                        latitude = :latitude, longitude = :longitude, radius_meters = :radius, court_count = :courts,
                        opens_at = :opens, closes_at = :closes, cover_image = :cover
                    WHERE id = :id
                    """), input).param("id", id).update();
        } catch (DuplicateKeyException duplicate) {
            throw new ConflictException("Another venue already uses that name or short name.");
        }
    }

    private static JdbcClient.StatementSpec params(JdbcClient.StatementSpec spec, VenueInput input) {
        return spec.param("slug", input.slug())
                .param("name", input.name())
                .param("address", input.address())
                .param("description", input.description())
                .param("latitude", input.latitude())
                .param("longitude", input.longitude())
                .param("radius", input.radiusMeters())
                .param("courts", input.courtCount())
                .param("opens", input.opens())
                .param("closes", input.closes())
                .param("cover", input.coverImage());
    }

    private Venue map(ResultSet rs, int row) throws SQLException {
        return new Venue(
                rs.getLong("id"),
                rs.getString("slug"),
                rs.getString("name"),
                rs.getString("address"),
                rs.getString("description"),
                rs.getDouble("latitude"),
                rs.getDouble("longitude"),
                rs.getInt("radius_meters"),
                rs.getInt("court_count"),
                rs.getObject("opens_at", LocalTime.class),
                rs.getObject("closes_at", LocalTime.class),
                rs.getString("cover_image"),
                rs.getBoolean("hidden"));
    }
}
