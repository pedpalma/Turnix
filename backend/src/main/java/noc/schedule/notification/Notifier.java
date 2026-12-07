package noc.schedule.notification;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import noc.schedule.changelog.Change;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Grava os avisos na mesma transação da mudança que os causou. Só contas ativas recebem avisos. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class Notifier {

	/** Depois disso, o aviso some do sininho e é apagado. */
	static final Duration KEPT_FOR = Duration.ofDays(90);

	public static final String SWAPS_LINK = "/swaps";

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

	private static final DateTimeFormatter DAY_OF_WEEK = DateTimeFormatter.ofPattern("EEEE",
			Locale.forLanguageTag("pt-BR"));

	private final JdbcClient jdbc;

	private final Clock clock;

	Notifier(JdbcClient jdbc, Clock clock) {
		this.jdbc = jdbc;
		this.clock = clock;
	}

	/** Para a conta ativa de uma pessoa da escala. */
	public void toEmployee(Long employeeId, NotificationType type, String text, String link) {
		insert("select id from account where active and employee_id = :employee",
				Map.of("employee", employeeId), type, text, link);
	}

	/**
	 * Para todos os admins ativos.
	 *
	 * @param exceptAccountId admin que fez a mudança, ou nulo
	 */
	public void toAdmins(Long exceptAccountId, NotificationType type, String text, String link) {
		insert("select id from account where active and role = 'ADMIN' and id is distinct from cast(:except as bigint)",
				Collections.singletonMap("except", exceptAccountId), type, text, link);
	}

	/** Para todas as contas ativas, menos a de quem fez a mudança. */
	public void toEveryone(Long exceptAccountId, NotificationType type, String text, String link) {
		insert("select id from account where active and id is distinct from cast(:except as bigint)",
				Collections.singletonMap("except", exceptAccountId), type, text, link);
	}

	/**
	 * Avisa cada pessoa que teve a situação ou o plantão mudados, com um aviso só para todos os dias dela.
	 *
	 * @param changes mudanças em meses publicados
	 */
	public void scheduleChanged(Collection<Change> changes) {
		Map<Long, SortedSet<LocalDate>> datesByPerson = new TreeMap<>();
		for (Change change : changes) {
			Stream<Long> people = switch (change.field()) {
				case STATUS -> Stream.of(change.employeeId());
				case ON_CALL -> Stream.of(change.oldValue(), change.newValue())
					.filter(Objects::nonNull)
					.map(Long::valueOf);
				default -> Stream.empty();
			};
			people.forEach(person -> datesByPerson.computeIfAbsent(person, key -> new TreeSet<>()).add(change.date()));
		}
		datesByPerson.forEach((person, dates) -> {
			String text = dates.size() == 1 ? "A gerência mudou sua escala no dia " + day(dates.first()) + "."
					: "A gerência mudou sua escala em " + dates.size() + " dias, de " + DAY.format(dates.first())
							+ " a " + DAY.format(dates.last()) + ".";
			toEmployee(person, NotificationType.SCHEDULE_CHANGED, text, dayLink(dates.first()));
		});
	}

	/** Como o dia aparece nos avisos: 19/12 (sábado). */
	public static String day(LocalDate date) {
		return DAY.format(date) + " (" + DAY_OF_WEEK.format(date) + ")";
	}

	/** O dia aberto na Escala. */
	public static String dayLink(LocalDate date) {
		return "/schedule?month=" + date.toString().substring(0, 7) + "&day=" + date;
	}

	/** @param accounts consulta que dá o id de cada conta que recebe o aviso */
	private void insert(String accounts, Map<String, ?> params, NotificationType type, String text, String link) {
		OffsetDateTime now = clock.instant().atOffset(ZoneOffset.UTC);
		jdbc.sql("delete from notification where created_at < :limit").param("limit", now.minus(KEPT_FOR)).update();
		jdbc.sql("insert into notification (account_id, type, text, link, created_at) select id, :type, :text, :link, "
				+ ":now from (" + accounts + ") recipients")
			.params(params)
			.param("type", type.name())
			.param("text", text)
			.param("link", link)
			.param("now", now)
			.update();
	}

}
