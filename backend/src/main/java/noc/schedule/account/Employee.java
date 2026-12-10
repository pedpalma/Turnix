package noc.schedule.account;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.DayOfWeek;
import java.time.LocalDate;

@Entity
public class Employee {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private LocalDate startDate;

	private LocalDate endDate;

	/** De 1 (segunda) a 5 (sexta). */
	private Short fixedDayOff;

	protected Employee() {
	}

	public Employee(String name, LocalDate startDate) {
		this.name = name;
		this.startDate = startDate;
	}

	void rename(String name) {
		this.name = name;
	}

	/** @param lastDay último dia em que a pessoa faz parte da equipe */
	void leave(LocalDate lastDay) {
		this.endDate = lastDay;
	}

	void comeBack() {
		this.endDate = null;
	}

	void changeFixedDayOff(DayOfWeek day) {
		this.fixedDayOff = day == null ? null : (short) day.getValue();
	}

	/** Dia útil de folga fixa, que só vale com a folga fixa ligada; nulo se a pessoa não tem. */
	public DayOfWeek getFixedDayOff() {
		return fixedDayOff == null ? null : DayOfWeek.of(fixedDayOff);
	}

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

}
