package noc.schedule.holiday;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.schedule.ScheduleDays;
import noc.schedule.web.ApiException;
import noc.schedule.web.DisplayNames;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class HolidayService {

	private static final int FIRST_YEAR = 2000;

	private static final int LAST_YEAR = 2100;

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d 'de' MMMM",
			Locale.forLanguageTag("pt-BR"));

	private final HolidayRepository holidays;

	private final HolidayCalendar calendar;

	private final ScheduleDays scheduleDays;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final Clock clock;

	HolidayService(HolidayRepository holidays, HolidayCalendar calendar, ScheduleDays scheduleDays,
			ChangeLock changeLock, ChangeLog changeLog, Clock clock) {
		this.holidays = holidays;
		this.calendar = calendar;
		this.scheduleDays = scheduleDays;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.clock = clock;
	}

	/** Nacionais e manuais, em ordem de data. */
	@Transactional(readOnly = true)
	public List<HolidayResponse> list(Integer requestedYear) {
		LocalDate today = LocalDate.now(clock);
		int year = requestedYear == null ? today.getYear() : requestedYear;
		if (!isSupported(year)) {
			throw ApiException.invalidField("year", "Escolha um ano entre " + FIRST_YEAR + " e " + LAST_YEAR + ".");
		}
		Stream<HolidayResponse> national = NationalHolidays.of(year)
			.entrySet()
			.stream()
			.map(entry -> new HolidayResponse(entry.getKey(), entry.getValue(), HolidaySource.NATIONAL, false));
		Stream<HolidayResponse> manual = holidays
			.findByDateBetween(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31))
			.stream()
			.map(holiday -> manual(holiday, today));
		return Stream.concat(national, manual).sorted(Comparator.comparing(HolidayResponse::date)).toList();
	}

	@Transactional
	public HolidayResponse add(CurrentAccount current, String rawDate, String rawName) {
		changeLock.acquire(current);
		LocalDate today = LocalDate.now(clock);
		LocalDate date = parse(rawDate);
		String name = DisplayNames.normalize(rawName);

		Map<String, String> errors = new LinkedHashMap<>();
		String nameProblem = DisplayNames.problemWith(name);
		if (nameProblem != null) {
			errors.put("name", nameProblem);
		}
		String dateProblem = problemWith(date, today);
		if (dateProblem != null) {
			errors.put("date", dateProblem);
		}
		if (!errors.isEmpty()) {
			throw ApiException.invalidFields(errors);
		}
		record(current, ChangeAction.HOLIDAY_ADDED, Change.onDate(date, ChangeField.HOLIDAY, null, name),
				scheduleDays.startHoliday(date));
		return manual(holidays.save(new Holiday(date, name)), today);
	}

	@Transactional
	public void remove(CurrentAccount current, LocalDate date) {
		changeLock.acquire(current);
		if (!isSupported(date.getYear())) {
			throw notFound();
		}
		if (NationalHolidays.of(date.getYear()).containsKey(date)) {
			throw new ApiException(HttpStatus.CONFLICT, "NATIONAL_HOLIDAY",
					"Os feriados nacionais não podem ser removidos.");
		}
		Holiday holiday = holidays.findById(date).orElseThrow(HolidayService::notFound);
		if (!date.isAfter(LocalDate.now(clock))) {
			throw new ApiException(HttpStatus.CONFLICT, "PAST_HOLIDAY",
					"Só é possível remover feriados a partir de amanhã.");
		}
		record(current, ChangeAction.HOLIDAY_REMOVED,
				Change.onDate(date, ChangeField.HOLIDAY, holiday.getName(), null), scheduleDays.endHoliday(date));
		holidays.delete(holiday);
	}

	private void record(CurrentAccount current, ChangeAction action, Change holiday, List<Change> schedule) {
		List<Change> changes = new ArrayList<>(schedule);
		changes.add(holiday);
		changeLog.record(current.accountId(), action, changes);
	}

	private String problemWith(LocalDate date, LocalDate today) {
		if (date == null) {
			return "Informe a data.";
		}
		int lastYear = today.getYear() + 1;
		if (!date.isAfter(today) || date.getYear() > lastYear) {
			return "Escolha uma data entre amanhã e o fim de " + lastYear + ".";
		}
		String existing = calendar.between(date, date).get(date);
		return existing == null ? null : DAY.format(date) + " já é feriado: " + existing + ".";
	}

	private static boolean isSupported(int year) {
		return year >= FIRST_YEAR && year <= LAST_YEAR;
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Feriado não encontrado.");
	}

	private static LocalDate parse(String date) {
		try {
			return date == null ? null : LocalDate.parse(date);
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

	private static HolidayResponse manual(Holiday holiday, LocalDate today) {
		return new HolidayResponse(holiday.getDate(), holiday.getName(), HolidaySource.MANUAL,
				holiday.getDate().isAfter(today));
	}

	enum HolidaySource {

		NATIONAL, MANUAL

	}

	/** @param removable só os manuais, e só enquanto não chegam */
	record HolidayResponse(LocalDate date, String name, HolidaySource source, boolean removable) {
	}

}
