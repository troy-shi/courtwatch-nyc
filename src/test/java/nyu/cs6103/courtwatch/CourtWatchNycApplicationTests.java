package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;

class CourtWatchNycApplicationTests extends PostgresIntegrationTest {

	@Test
	void contextLoadsAndMigrationsApply() {
		assertThat(count("SELECT COUNT(*) FROM flyway_schema_history WHERE success")).isEqualTo(14);
	}

	@Test
	void fortGreeneIsAtItsCourtsCorner() {
		assertThat(count("SELECT COUNT(*) FROM venues WHERE slug = 'fort-greene-park'"
				+ " AND address = 'DeKalb Ave & S. Portland Ave, Brooklyn, NY' AND latitude = 40.690554 AND longitude = -73.975459"))
				.isEqualTo(1);
	}

}
