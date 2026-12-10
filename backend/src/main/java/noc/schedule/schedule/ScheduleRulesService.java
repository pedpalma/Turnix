package noc.schedule.schedule;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class ScheduleRulesService {

	private final ScheduleRules rules;

	private final ScheduleDays days;

	private final JdbcClient jdbc;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final Clock clock;

	ScheduleRulesService(ScheduleRules rules, ScheduleDays days, JdbcClient jdbc, ChangeLock changeLock,
			ChangeLog changeLog, Clock clock) {
		this.rules = rules;
		this.days = days;
		this.jdbc = jdbc;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public RulesResponse show() {
		return new RulesResponse(rules.fixedDaysOff());
	}

	/**
	 * Liga ou desliga a folga fixa. Os rascunhos mudam a partir de hoje, e os meses criados depois já saem com a regra
	 * nova. Os meses publicados não mudam.
	 */
	@Transactional
	public RulesResponse update(CurrentAccount current, boolean fixedDaysOff) {
		changeLock.acquire(current);
		boolean old = rules.fixedDaysOff();
		if (old == fixedDaysOff) {
			return new RulesResponse(old);
		}
		rules.setFixedDaysOff(fixedDaysOff);
		LocalDate today = LocalDate.now(clock);
		List<Change> changes = new ArrayList<>();
		changes.add(Change.of(ChangeField.FIXED_DAYS_OFF, Boolean.toString(old), Boolean.toString(fixedDaysOff)));
		jdbc.sql("select id, fixed_day_off from employee where fixed_day_off is not null "
				+ "and (end_date is null or end_date >= :today) order by id")
			.param("today", today)
			.query((row, number) -> new FixedDay(row.getLong("id"), DayOfWeek.of(row.getInt("fixed_day_off"))))
			.list()
			.forEach(person -> changes.addAll(days.moveFixedDayOff(person.employeeId(),
					fixedDaysOff ? null : person.day(), fixedDaysOff ? person.day() : null, today)));
		changeLog.record(current.accountId(), ChangeAction.FIXED_DAYS_OFF_CHANGED, changes);
		return new RulesResponse(fixedDaysOff);
	}

	private record FixedDay(Long employeeId, DayOfWeek day) {
	}

	/** @param fixedDaysOff se o dia de folga fixa de cada pessoa entra na escala */
	record RulesResponse(boolean fixedDaysOff) {
	}

}
