package noc.schedule.account;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.LocalDate;

@Entity
public class Employee {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String name;

	private LocalDate startDate;

	private LocalDate endDate;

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

	public Long getId() {
		return id;
	}

	public String getName() {
		return name;
	}

}
