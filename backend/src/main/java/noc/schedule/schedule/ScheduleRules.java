package noc.schedule.schedule;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Regras usadas para montar a escala. */
@Component
public class ScheduleRules {

	private final JdbcClient jdbc;

	ScheduleRules(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/** Se o dia de folga fixa de cada pessoa entra na escala. */
	public boolean fixedDaysOff() {
		return jdbc.sql("select fixed_days_off from schedule_rules").query(Boolean.class).single();
	}

	void setFixedDaysOff(boolean enabled) {
		jdbc.sql("update schedule_rules set fixed_days_off = :enabled").param("enabled", enabled).update();
	}

}
