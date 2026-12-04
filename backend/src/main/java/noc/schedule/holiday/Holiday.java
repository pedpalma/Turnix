package noc.schedule.holiday;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.LocalDate;

/** Feriado adicionado à mão, como os estaduais, os municipais e os pontos facultativos. */
@Entity
class Holiday {

	@Id
	private LocalDate date;

	private String name;

	protected Holiday() {
	}

	Holiday(LocalDate date, String name) {
		this.date = date;
		this.name = name;
	}

	LocalDate getDate() {
		return date;
	}

	String getName() {
		return name;
	}

}
