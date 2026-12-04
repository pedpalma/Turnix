package noc.schedule.schedule;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;

@Entity
class ScheduleMonth {

	@Id
	private LocalDate firstDay;

	@Enumerated(EnumType.STRING)
	private MonthStatus status;

	private Instant publishedAt;

	protected ScheduleMonth() {
	}

	ScheduleMonth(YearMonth month) {
		this.firstDay = month.atDay(1);
		this.status = MonthStatus.DRAFT;
	}

	/** Não tem volta: depois de publicado, as mudanças aparecem na hora para a equipe. */
	void publish(Instant now) {
		this.status = MonthStatus.PUBLISHED;
		this.publishedAt = now;
	}

	YearMonth getMonth() {
		return YearMonth.from(firstDay);
	}

	MonthStatus getStatus() {
		return status;
	}

}
