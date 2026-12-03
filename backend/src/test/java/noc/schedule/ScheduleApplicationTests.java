package noc.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ScheduleApplicationTests {

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	void startsWithAllMigrationsApplied() {
		assertThat(flyway.info().pending()).isEmpty();
		assertThat(jdbcTemplate.queryForObject("select to_regclass('flyway_schema_history') is not null",
				Boolean.class))
			.isTrue();
	}

}
