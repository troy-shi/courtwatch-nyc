package nyu.cs6103.courtwatch;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import nyu.cs6103.courtwatch.support.PostgresIntegrationTest;

class CourtWatchNycApplicationTests extends PostgresIntegrationTest {

	@Test
	void contextLoadsAndMigrationsApply() {
		assertThat(count("SELECT COUNT(*) FROM flyway_schema_history WHERE success")).isEqualTo(2);
	}

}
