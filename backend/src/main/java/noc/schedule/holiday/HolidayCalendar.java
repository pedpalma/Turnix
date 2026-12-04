package noc.schedule.holiday;

import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/** Consulta dos feriados, com os nacionais e os adicionados à mão. */
@Component
public class HolidayCalendar {

	private final HolidayRepository holidays;

	HolidayCalendar(HolidayRepository holidays) {
		this.holidays = holidays;
	}

	/** Nomes por data, em ordem, com as duas pontas incluídas. */
	public Map<LocalDate, String> between(LocalDate first, LocalDate last) {
		Map<LocalDate, String> names = new TreeMap<>();
		for (int year = first.getYear(); year <= last.getYear(); year++) {
			names.putAll(NationalHolidays.of(year));
		}
		names.keySet().removeIf(date -> date.isBefore(first) || date.isAfter(last));
		holidays.findByDateBetween(first, last).forEach(holiday -> names.put(holiday.getDate(), holiday.getName()));
		return names;
	}

}
