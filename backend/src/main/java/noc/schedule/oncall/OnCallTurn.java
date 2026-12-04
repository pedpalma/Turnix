package noc.schedule.oncall;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import noc.schedule.account.Employee;

/** Vez de uma pessoa no plantão, que se repete a cada volta da equipe. */
@Entity
class OnCallTurn {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "employee_id")
	private Employee employee;

	/** Segunda-feira em que começa a primeira semana da pessoa. */
	private LocalDate firstWeek;

	protected OnCallTurn() {
	}

	OnCallTurn(Employee employee, LocalDate firstWeek) {
		this.employee = employee;
		this.firstWeek = firstWeek;
	}

	/** Primeira semana da pessoa a partir de uma segunda-feira, em uma volta com o número de semanas informado. */
	LocalDate nextWeekFrom(LocalDate monday, int weeksInRound) {
		long weeksAhead = ChronoUnit.WEEKS.between(monday, firstWeek);
		return monday.plusWeeks(Math.floorMod(weeksAhead, weeksInRound));
	}

	Employee getEmployee() {
		return employee;
	}

}
