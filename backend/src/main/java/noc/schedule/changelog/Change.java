package noc.schedule.changelog;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Um valor que mudou, com o antes e o depois.
 *
 * @param employeeId pessoa da escala, nas mudanças de situação
 * @param date dia da escala ou, para um mês, o primeiro dia; nula no que não tem data
 * @param oldValue nulo se não havia valor
 * @param newValue nulo se deixou de haver valor
 */
public record Change(Long employeeId, LocalDate date, ChangeField field, String oldValue, String newValue) {

	/** Para o que não é de um dia nem de uma pessoa da escala. */
	public static Change of(ChangeField field, String oldValue, String newValue) {
		return new Change(null, null, field, oldValue, newValue);
	}

	public static Change onDate(LocalDate date, ChangeField field, String oldValue, String newValue) {
		return new Change(null, date, field, oldValue, newValue);
	}

	public static Change onCall(LocalDate date, Long oldEmployeeId, Long newEmployeeId) {
		return onDate(date, ChangeField.ON_CALL, oldEmployeeId == null ? null : oldEmployeeId.toString(),
				newEmployeeId == null ? null : newEmployeeId.toString());
	}

	public static Change rotation(List<Long> oldOrder, List<Long> newOrder) {
		return of(ChangeField.ROTATION, join(oldOrder), join(newOrder));
	}

	private static String join(List<Long> employeeIds) {
		return employeeIds.isEmpty() ? null
				: employeeIds.stream().map(String::valueOf).collect(Collectors.joining(","));
	}

}
