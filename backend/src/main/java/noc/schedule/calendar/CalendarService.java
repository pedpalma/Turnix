package noc.schedule.calendar;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.holiday.HolidayCalendar;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * O link do calendário de cada pessoa, para assinar no Google Agenda ou no iPhone. O calendário traz só os dias dela
 * em meses publicados, e só o que foge do padrão: trabalho em fim de semana ou feriado, folga em dia de semana,
 * férias, ausência e plantão.
 */
@Service
public class CalendarService {

	static final String PATH = "/api/v1/calendar/";

	private static final SecureRandom RANDOM = new SecureRandom();

	private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;

	private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
		.withZone(ZoneOffset.UTC);

	private final JdbcClient jdbc;

	private final HolidayCalendar holidays;

	private final Clock clock;

	CalendarService(JdbcClient jdbc, HolidayCalendar holidays, Clock clock) {
		this.jdbc = jdbc;
		this.holidays = holidays;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public LinkResponse link(CurrentAccount current) {
		String token = jdbc.sql("select calendar_token from employee where id = :id")
			.param("id", current.employeeId())
			.query(String.class)
			.optional()
			.orElse(null);
		return LinkResponse.of(token);
	}

	/** Gera outro link. O anterior deixa de funcionar na hora. */
	@Transactional
	public LinkResponse renew(CurrentAccount current) {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		jdbc.sql("update employee set calendar_token = :token where id = :id")
			.param("token", token)
			.param("id", current.employeeId())
			.update();
		return LinkResponse.of(token);
	}

	/**
	 * Apaga o link de quem sai da equipe. Se a conta voltar, um link antigo, que pode ter ficado com outras pessoas,
	 * não volta a funcionar.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void forget(Long employeeId) {
		jdbc.sql("update employee set calendar_token = null where id = :id").param("id", employeeId).update();
	}

	/** O calendário de quem tem o link, se a conta da pessoa estiver ativa. */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public String feed(String token) {
		Owner owner = jdbc
			.sql("select e.id, e.name from employee e join account a on a.employee_id = e.id "
					+ "where a.active and e.calendar_token = :token")
			.param("token", token)
			.query(Owner.class)
			.optional()
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Calendário não encontrado."));
		List<PersonDay> days = jdbc
			.sql("select d.date, a.status, d.on_call_employee_id = :id as on_call from schedule_day d "
					+ "join schedule_month m on d.date >= m.first_day and d.date < m.first_day + interval '1 month' "
					+ "left join assignment a on a.date = d.date and a.employee_id = :id "
					+ "where m.status = 'PUBLISHED' and (a.status is not null or d.on_call_employee_id = :id) "
					+ "order by d.date")
			.param("id", owner.id())
			.query((row, number) -> new PersonDay(row.getObject("date", LocalDate.class), row.getString("status"),
					row.getBoolean("on_call")))
			.list();
		Map<LocalDate, String> holidayNames = days.isEmpty() ? Map.of()
				: holidays.between(days.getFirst().date(), days.getLast().date());
		List<Event> events = new ArrayList<>();
		events.addAll(merge(days, day -> unusual(day, holidayNames.containsKey(day.date()))));
		events.addAll(merge(days, day -> day.onCall() ? "Plantão" : null));
		return write(owner, events);
	}

	/** O que a pessoa faz no dia, se fugir do padrão: trabalhar de segunda a sexta e folgar no resto. */
	private static String unusual(PersonDay day, boolean holiday) {
		boolean special = holiday || day.date().getDayOfWeek() == DayOfWeek.SATURDAY
				|| day.date().getDayOfWeek() == DayOfWeek.SUNDAY;
		return switch (Objects.requireNonNullElse(day.status(), "")) {
			case "WORK" -> special ? "Trabalho" : null;
			case "OFF" -> special ? null : "Folga";
			case "VACATION" -> "Férias";
			case "ABSENCE" -> "Ausência";
			default -> null;
		};
	}

	/** Junta em um evento só os dias seguidos com o mesmo título. */
	private static List<Event> merge(List<PersonDay> days, Function<PersonDay, String> title) {
		List<Event> events = new ArrayList<>();
		Event open = null;
		for (PersonDay day : days) {
			String summary = title.apply(day);
			if (open != null && summary != null && summary.equals(open.summary())
					&& open.end().equals(day.date())) {
				open = new Event(open.summary(), open.start(), day.date().plusDays(1));
				events.set(events.size() - 1, open);
				continue;
			}
			open = summary == null ? null : new Event(summary, day.date(), day.date().plusDays(1));
			if (open != null) {
				events.add(open);
			}
		}
		return events;
	}

	private String write(Owner owner, List<Event> events) {
		String stamp = STAMP.format(clock.instant());
		StringBuilder ics = new StringBuilder();
		line(ics, "BEGIN:VCALENDAR");
		line(ics, "VERSION:2.0");
		line(ics, "PRODID:-//Escala NOC//Escala//PT");
		line(ics, "CALSCALE:GREGORIAN");
		line(ics, "METHOD:PUBLISH");
		line(ics, "X-WR-CALNAME:" + text("Escala de " + owner.name()));
		for (Event event : events) {
			line(ics, "BEGIN:VEVENT");
			line(ics, "UID:" + DATE.format(event.start()) + "-" + uidPart(event.summary()) + "-" + owner.id()
					+ "@escala");
			line(ics, "DTSTAMP:" + stamp);
			line(ics, "DTSTART;VALUE=DATE:" + DATE.format(event.start()));
			line(ics, "DTEND;VALUE=DATE:" + DATE.format(event.end()));
			line(ics, "SUMMARY:" + text(event.summary()));
			line(ics, "TRANSP:TRANSPARENT");
			line(ics, "END:VEVENT");
		}
		line(ics, "END:VCALENDAR");
		return ics.toString();
	}

	private static String uidPart(String summary) {
		return switch (summary) {
			case "Trabalho" -> "work";
			case "Folga" -> "off";
			case "Férias" -> "vacation";
			case "Ausência" -> "absence";
			default -> "on-call";
		};
	}

	/** Linhas terminam em CRLF e são dobradas em 75 bytes, como pede o formato. */
	private static void line(StringBuilder ics, String content) {
		byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
		int start = 0;
		boolean first = true;
		while (start < bytes.length) {
			int limit = first ? 75 : 74;
			int end = Math.min(bytes.length, start + limit);
			// Não corta um caractere de mais de um byte ao meio.
			while (end < bytes.length && (bytes[end] & 0xC0) == 0x80) {
				end--;
			}
			ics.append(first ? "" : " ")
				.append(new String(bytes, start, end - start, StandardCharsets.UTF_8))
				.append("\r\n");
			start = end;
			first = false;
		}
	}

	private static String text(String value) {
		return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n");
	}

	/** @param path caminho do calendário no site; nulo se a pessoa ainda não gerou o link */
	record LinkResponse(String path) {

		static LinkResponse of(String token) {
			return new LinkResponse(Optional.ofNullable(token).map(value -> PATH + value + ".ics").orElse(null));
		}

	}

	private record Owner(Long id, String name) {
	}

	/** @param status nulo se a pessoa não faz parte da equipe no dia, mas está de plantão */
	private record PersonDay(LocalDate date, String status, boolean onCall) {
	}

	/** @param end dia seguinte ao último, como o formato pede */
	private record Event(String summary, LocalDate start, LocalDate end) {
	}

}
