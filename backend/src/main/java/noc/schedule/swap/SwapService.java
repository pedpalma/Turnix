package noc.schedule.swap;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import noc.schedule.account.Role;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.holiday.HolidayCalendar;
import noc.schedule.schedule.AssignmentStatus;
import noc.schedule.schedule.ScheduleDays;
import noc.schedule.swap.OpenSwaps.PersonDay;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Trocas de dias entre duas pessoas. Quem pede escolhe um dia em que trabalha e um em que o colega trabalha, e cada um
 * precisa estar de folga no dia do outro. Os dois dias são fins de semana ou feriados, ou são dias úteis da mesma
 * semana, como na troca da folga fixa. O colega aceita, e a gerência aprova.
 */
@Service
class SwapService {

	private static final int PAGE_SIZE = 20;

	private static final String OFFER_MESSAGE = "Escolha um dia de um mês publicado, a partir de amanhã, em que você "
			+ "trabalha, que tenha com quem trocar e que não esteja em outra troca aberta.";

	static final String SELECT = "select s.id, s.status, s.requester_id, r.name as requester_name, "
			+ "s.colleague_id, c.name as colleague_name, s.requester_date, s.colleague_date, s.created_at, "
			+ "s.answered_at, s.decided_at from swap_request s join employee r on r.id = s.requester_id "
			+ "join employee c on c.id = s.colleague_id ";

	/** Aberta e com os dois dias ainda por vir. */
	private static final String STILL_OPEN = "(s." + OpenSwaps.OPEN
			+ " and least(s.requester_date, s.colleague_date) > :today)";

	static final RowMapper<SwapRow> ROW = (row, number) -> new SwapRow(row.getLong("id"),
			SwapStatus.valueOf(row.getString("status")), row.getLong("requester_id"), row.getString("requester_name"),
			row.getLong("colleague_id"), row.getString("colleague_name"),
			row.getObject("requester_date", LocalDate.class), row.getObject("colleague_date", LocalDate.class),
			instant(row.getObject("created_at", OffsetDateTime.class)),
			instant(row.getObject("answered_at", OffsetDateTime.class)),
			instant(row.getObject("decided_at", OffsetDateTime.class)));

	private final JdbcClient jdbc;

	private final ScheduleDays days;

	private final HolidayCalendar holidays;

	private final OpenSwaps openSwaps;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final SwapNotices notices;

	private final Clock clock;

	SwapService(JdbcClient jdbc, ScheduleDays days, HolidayCalendar holidays, OpenSwaps openSwaps,
			ChangeLock changeLock, ChangeLog changeLog, SwapNotices notices, Clock clock) {
		this.jdbc = jdbc;
		this.days = days;
		this.holidays = holidays;
		this.openSwaps = openSwaps;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.notices = notices;
		this.clock = clock;
	}

	/**
	 * Trocas abertas, das mais próximas às mais distantes, ou concluídas, das mais recentes às mais antigas. O admin vê
	 * todas; o funcionário, só as dele.
	 *
	 * A página seguinte começa depois da última troca da anterior, e não em uma posição: uma troca que sai da lista
	 * entre as duas não faz outra ser pulada.
	 *
	 * @param state open ou closed
	 * @param after o next da página anterior; nulo para a primeira
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public SwapsResponse list(CurrentAccount current, String state, String after) {
		boolean open = switch (state) {
			case "open" -> true;
			case "closed" -> false;
			default -> throw ApiException.invalidField("state", "Escolha entre trocas abertas e concluídas.");
		};
		Cursor cursor = Cursor.parse(after, open);
		// A ordem de cada lista e a posição de cada troca nela.
		String key = open ? "least(s.requester_date, s.colleague_date)"
				: "coalesce(s.decided_at, s.answered_at, s.created_at)";
		LocalDate today = today();
		List<SwapRow> rows = jdbc.sql(SELECT + "where (cast(:employee as bigint) is null "
				+ "or s.requester_id = cast(:employee as bigint) or s.colleague_id = cast(:employee as bigint)) and "
				+ (open ? "" : "not ") + STILL_OPEN
				+ (cursor == null ? "" : " and (" + key + ", s.id) " + (open ? ">" : "<") + " (:afterKey, :afterId)")
				+ " order by " + (open ? key + ", s.id" : key + " desc, s.id desc") + " limit :limit")
			.param("employee", current.employeeId())
			.param("today", today)
			.param("afterKey", cursor == null ? null : cursor.key())
			.param("afterId", cursor == null ? null : cursor.id())
			.param("limit", PAGE_SIZE + 1)
			.query(ROW)
			.list();
		List<SwapRow> shown = rows.stream().limit(PAGE_SIZE).toList();
		String next = rows.size() > PAGE_SIZE ? Cursor.of(shown.getLast(), open) : null;
		return new SwapsResponse(shown.stream().map(row -> SwapResponse.of(row, current, today)).toList(),
				next != null, next);
	}

	/** Onde a página seguinte começa: o dia mais próximo da troca aberta, ou quando a concluída terminou, e o id. */
	private record Cursor(Object key, long id) {

		private static final String INVALID = "Peça a lista de novo, do começo.";

		static String of(SwapRow row, boolean open) {
			Object key = open ? Collections.min(List.of(row.requesterDate(), row.colleagueDate()))
					: Stream.of(row.decidedAt(), row.answeredAt(), row.createdAt())
						.filter(Objects::nonNull)
						.findFirst()
						.orElseThrow();
			return key + "_" + row.id();
		}

		static Cursor parse(String value, boolean open) {
			if (value == null || value.isEmpty()) {
				return null;
			}
			int separator = value.lastIndexOf('_');
			try {
				String key = value.substring(0, Math.max(separator, 0));
				long id = Long.parseLong(value.substring(separator + 1));
				Object parsed = open ? LocalDate.parse(key) : Instant.parse(key).atOffset(ZoneOffset.UTC);
				// Um ano que o banco não aceita daria erro na consulta.
				int year = parsed instanceof LocalDate date ? date.getYear() : ((OffsetDateTime) parsed).getYear();
				if (year < 1 || year > 9999) {
					throw ApiException.invalidField("after", INVALID);
				}
				return new Cursor(parsed, id);
			}
			catch (RuntimeException ex) {
				throw ApiException.invalidField("after", INVALID);
			}
		}

	}

	/**
	 * Os dias que a pessoa pode oferecer e, para um deles, os colegas de folga nele e os dias que cada um pode dar em
	 * troca.
	 *
	 * @param date nulo para ver só os dias que a pessoa pode oferecer
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public SwapOptions options(CurrentAccount current, LocalDate date) {
		Board board = board(today());
		List<LocalDate> offers = board.offers(current.employeeId());
		if (date == null) {
			return new SwapOptions(offers, List.of());
		}
		if (!offers.contains(date)) {
			throw ApiException.invalidField("date", OFFER_MESSAGE);
		}
		List<ColleagueOption> colleagues = new ArrayList<>();
		board.colleagues(current.employeeId(), date)
			.forEach((id, dates) -> colleagues.add(new ColleagueOption(id, board.names().get(id), dates)));
		return new SwapOptions(offers, colleagues);
	}

	@Transactional
	public SwapResponse create(CurrentAccount current, NewSwap request) {
		changeLock.acquire(current);
		LocalDate today = today();
		openSwaps.expire(today);
		Board board = board(today);
		Long requester = current.employeeId();
		if (request.requesterDate() == null || !board.offers(requester).contains(request.requesterDate())) {
			throw ApiException.invalidField("requesterDate", OFFER_MESSAGE);
		}
		Map<Long, List<LocalDate>> colleagues = board.colleagues(requester, request.requesterDate());
		if (request.colleagueId() == null || !colleagues.containsKey(request.colleagueId())) {
			throw ApiException.invalidField("colleagueId",
					"Escolha um colega de folga no seu dia, que tenha um dia para trocar com você.");
		}
		if (request.colleagueDate() == null
				|| !colleagues.get(request.colleagueId()).contains(request.colleagueDate())) {
			throw ApiException.invalidField("colleagueDate", "Escolha um dia em que o colega trabalha e você folga, "
					+ "do mesmo tipo do seu, e que não esteja em outra troca aberta.");
		}
		Long id = jdbc.sql("insert into swap_request (requester_id, colleague_id, requester_date, colleague_date, "
				+ "status, created_at) values (:requester, :colleague, :requesterDate, :colleagueDate, "
				+ "'PENDING_COLLEAGUE', :now) returning id")
			.param("requester", requester)
			.param("colleague", request.colleagueId())
			.param("requesterDate", request.requesterDate())
			.param("colleagueDate", request.colleagueDate())
			.param("now", now())
			.query(Long.class)
			.single();
		SwapRow created = find(id).orElseThrow();
		notices.requested(created);
		return SwapResponse.of(created, current, today);
	}

	/** O colega aceita, e a troca segue para a gerência, se a escala ainda permitir. */
	@Transactional(noRollbackFor = SwapInvalidatedException.class)
	public SwapResponse accept(CurrentAccount current, Long id) {
		SwapRow swap = forChange(current, id, SwapAction.ACCEPT);
		checkSchedule(current, swap);
		jdbc.sql("update swap_request set status = 'PENDING_ADMIN', answered_at = :now where id = :id")
			.param("now", now())
			.param("id", id)
			.update();
		notices.accepted(swap);
		return reload(current, id);
	}

	/** A gerência aprova, e a escala muda nos dois dias, para as duas pessoas, de uma vez. */
	@Transactional(noRollbackFor = SwapInvalidatedException.class)
	public SwapResponse approve(CurrentAccount current, Long id) {
		SwapRow swap = forChange(current, id, SwapAction.APPROVE);
		checkSchedule(current, swap);
		// Antes da escala: a troca já aprovada não é encerrada pela mudança que ela mesma faz.
		decide(id, SwapStatus.APPROVED, current);
		List<Change> changes = new ArrayList<>();
		changes.addAll(days.setStatus(swap.requesterId(), List.of(swap.requesterDate()), AssignmentStatus.OFF));
		changes.addAll(days.setStatus(swap.colleagueId(), List.of(swap.requesterDate()), AssignmentStatus.WORK));
		changes.addAll(days.setStatus(swap.colleagueId(), List.of(swap.colleagueDate()), AssignmentStatus.OFF));
		changes.addAll(days.setStatus(swap.requesterId(), List.of(swap.colleagueDate()), AssignmentStatus.WORK));
		changeLog.record(current.accountId(), ChangeAction.SWAP_APPROVED, changes);
		notices.approved(swap);
		return reload(current, id);
	}

	/** O colega recusa enquanto a troca espera por ele; depois, só a gerência. */
	@Transactional(noRollbackFor = SwapInvalidatedException.class)
	public SwapResponse reject(CurrentAccount current, Long id) {
		SwapRow swap = forChange(current, id, SwapAction.REJECT);
		if (swap.status() == SwapStatus.PENDING_COLLEAGUE) {
			jdbc.sql("update swap_request set status = 'REJECTED_BY_COLLEAGUE', answered_at = :now where id = :id")
				.param("now", now())
				.param("id", id)
				.update();
			notices.rejectedByColleague(swap);
		}
		else {
			decide(id, SwapStatus.REJECTED_BY_ADMIN, current);
			notices.rejectedByAdmin(swap);
		}
		return reload(current, id);
	}

	@Transactional(noRollbackFor = SwapInvalidatedException.class)
	public SwapResponse cancel(CurrentAccount current, Long id) {
		SwapRow swap = forChange(current, id, SwapAction.CANCEL);
		jdbc.sql("update swap_request set status = 'CANCELLED', decided_at = :now where id = :id")
			.param("now", now())
			.param("id", id)
			.update();
		notices.cancelled(swap);
		return reload(current, id);
	}

	/**
	 * A troca, se a conta pode fazer a ação agora. Uma troca que deixou de valer fica encerrada, mesmo com o erro.
	 */
	private SwapRow forChange(CurrentAccount current, Long id, SwapAction action) {
		changeLock.acquire(current);
		LocalDate today = today();
		openSwaps.expire(today);
		SwapRow swap = find(id).filter(row -> row.isVisibleTo(current)).orElseThrow(SwapService::notFound);
		if (swap.status() == SwapStatus.INVALIDATED) {
			throw new SwapInvalidatedException();
		}
		if (!SwapResponse.actions(swap, current, today).contains(action)) {
			throw new ApiException(HttpStatus.CONFLICT, "SWAP_CHANGED",
					"Esta troca mudou enquanto a tela estava aberta. Confira como ela está agora.");
		}
		return swap;
	}

	/**
	 * Confere de novo a escala dos dois dias. Se ela mudou, a troca deixa de valer, e a outra pessoa é avisada; quem
	 * tentou dar o passo vê o erro.
	 */
	private void checkSchedule(CurrentAccount current, SwapRow swap) {
		Map<LocalDate, String> holidayNames = holidays.between(
				Collections.min(List.of(swap.requesterDate(), swap.colleagueDate())),
				Collections.max(List.of(swap.requesterDate(), swap.colleagueDate())));
		Map<PersonDay, AssignmentStatus> statuses = new HashMap<>();
		jdbc.sql("select employee_id, date, status from assignment where employee_id in (:people) "
				+ "and date in (:dates)")
			.param("people", List.of(swap.requesterId(), swap.colleagueId()))
			.param("dates", List.of(swap.requesterDate(), swap.colleagueDate()))
			.query((row, number) -> statuses.put(
					new PersonDay(row.getLong("employee_id"), row.getObject("date", LocalDate.class)),
					AssignmentStatus.valueOf(row.getString("status"))))
			.list();
		boolean valid = Board.pairable(swap.requesterDate(), swap.colleagueDate(), holidayNames.keySet())
				&& statuses.get(new PersonDay(swap.requesterId(), swap.requesterDate())) == AssignmentStatus.WORK
				&& statuses.get(new PersonDay(swap.colleagueId(), swap.requesterDate())) == AssignmentStatus.OFF
				&& statuses.get(new PersonDay(swap.colleagueId(), swap.colleagueDate())) == AssignmentStatus.WORK
				&& statuses.get(new PersonDay(swap.requesterId(), swap.colleagueDate())) == AssignmentStatus.OFF;
		if (!valid) {
			jdbc.sql("update swap_request set status = 'INVALIDATED', decided_at = :now where id = :id")
				.param("now", now())
				.param("id", swap.id())
				.update();
			notices.invalidated(List.of(swap.id()), current);
			throw new SwapInvalidatedException();
		}
	}

	private void decide(Long id, SwapStatus status, CurrentAccount current) {
		jdbc.sql("update swap_request set status = :status, decided_at = :now, decided_by = :admin where id = :id")
			.param("status", status.name())
			.param("now", now())
			.param("admin", current.accountId())
			.param("id", id)
			.update();
	}

	private SwapResponse reload(CurrentAccount current, Long id) {
		return SwapResponse.of(find(id).orElseThrow(), current, today());
	}

	private Optional<SwapRow> find(Long id) {
		return jdbc.sql(SELECT + "where s.id = :id").param("id", id).query(ROW).optional();
	}

	/**
	 * A escala dos dias que ainda podem entrar em uma troca: a partir de amanhã, até o fim do último mês publicado. Os
	 * meses são publicados em ordem, então todos esses dias são de meses publicados.
	 */
	private Board board(LocalDate today) {
		LocalDate first = today.plusDays(1);
		LocalDate last = jdbc
			.sql("select first_day from schedule_month where status = 'PUBLISHED' order by first_day desc limit 1")
			.query(LocalDate.class)
			.optional()
			.map(month -> month.plusMonths(1).minusDays(1))
			.orElse(today);
		if (last.isBefore(first)) {
			return new Board(List.of(), Set.of(), Map.of(), Map.of(), Set.of());
		}
		Set<LocalDate> holidayDates = holidays.between(first, last).keySet();
		List<LocalDate> dates = first.datesUntil(last.plusDays(1)).toList();
		Map<PersonDay, AssignmentStatus> statuses = new HashMap<>();
		jdbc.sql("select employee_id, date, status from assignment where date between :first and :last")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> statuses.put(
					new PersonDay(row.getLong("employee_id"), row.getObject("date", LocalDate.class)),
					AssignmentStatus.valueOf(row.getString("status"))))
			.list();
		Map<Long, String> names = new LinkedHashMap<>();
		jdbc.sql("select distinct e.id, e.name from employee e join assignment a on a.employee_id = e.id "
				+ "where a.date between :first and :last order by e.name, e.id")
			.param("first", first)
			.param("last", last)
			.query((row, number) -> names.put(row.getLong("id"), row.getString("name")))
			.list();
		return new Board(dates, holidayDates, statuses, names, openSwaps.busy(today));
	}

	private LocalDate today() {
		return LocalDate.now(clock);
	}

	private OffsetDateTime now() {
		return clock.instant().atOffset(ZoneOffset.UTC);
	}

	private static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}

	private static ApiException notFound() {
		return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Troca não encontrada.");
	}

	/**
	 * @param dates todos os dias que podem entrar em uma troca, em ordem
	 * @param holidays os feriados entre eles
	 * @param names quem está na escala desses dias, em ordem alfabética
	 * @param busy dias de cada pessoa que já estão em trocas abertas
	 */
	private record Board(List<LocalDate> dates, Set<LocalDate> holidays, Map<PersonDay, AssignmentStatus> statuses,
			Map<Long, String> names, Set<PersonDay> busy) {

		/**
		 * Dois dias entram juntos em uma troca se os dois são fins de semana ou feriados, ou se os dois são dias úteis da
		 * mesma semana. Assim, a troca de um fim de semana não tira a folga útil de ninguém, e a da folga útil não muda a
		 * semana.
		 */
		static boolean pairable(LocalDate first, LocalDate second, Set<LocalDate> holidays) {
			boolean firstSpecial = ScheduleDays.isWeekend(first) || holidays.contains(first);
			boolean secondSpecial = ScheduleDays.isWeekend(second) || holidays.contains(second);
			if (firstSpecial || secondSpecial) {
				return firstSpecial && secondSpecial;
			}
			return first.with(DayOfWeek.MONDAY).equals(second.with(DayOfWeek.MONDAY));
		}

		/**
		 * Os dias que a pessoa pode oferecer: ela trabalha e eles não estão em outra troca. Todo fim de semana e feriado
		 * de trabalho entra; um dia útil, só se algum colega tiver com o que trocar na mesma semana, senão quase todos
		 * entrariam.
		 */
		List<LocalDate> offers(Long employeeId) {
			return dates.stream()
				.filter(date -> is(employeeId, date, AssignmentStatus.WORK))
				.filter(date -> isSpecial(date) || hasColleague(employeeId, date))
				.toList();
		}

		private boolean hasColleague(Long employeeId, LocalDate offered) {
			return names.keySet()
				.stream()
				.anyMatch(colleague -> !colleague.equals(employeeId) && is(colleague, offered, AssignmentStatus.OFF)
						&& candidates(offered).stream().anyMatch(date -> fits(employeeId, colleague, offered, date)));
		}

		/** Os dias que podem formar par com o oferecido: os da mesma semana, para um dia útil, sem olhar o resto. */
		private List<LocalDate> candidates(LocalDate offered) {
			if (isSpecial(offered)) {
				return dates;
			}
			LocalDate monday = offered.with(DayOfWeek.MONDAY);
			return monday.datesUntil(monday.plusDays(5))
				.filter(date -> !date.isBefore(dates.getFirst()) && !date.isAfter(dates.getLast()))
				.toList();
		}

		/** O colega trabalha no dia, a pessoa folga, e o dia forma par com o oferecido. */
		private boolean fits(Long employeeId, Long colleague, LocalDate offered, LocalDate date) {
			return !date.equals(offered) && pairable(offered, date, holidays)
					&& is(colleague, date, AssignmentStatus.WORK) && is(employeeId, date, AssignmentStatus.OFF);
		}

		private boolean isSpecial(LocalDate date) {
			return ScheduleDays.isWeekend(date) || holidays.contains(date);
		}

		/** Os colegas de folga no dia oferecido e, para cada um, os dias em que ele trabalha e a pessoa folga. */
		Map<Long, List<LocalDate>> colleagues(Long employeeId, LocalDate offered) {
			Map<Long, List<LocalDate>> colleagues = new LinkedHashMap<>();
			for (Long colleague : names.keySet()) {
				if (colleague.equals(employeeId) || !is(colleague, offered, AssignmentStatus.OFF)) {
					continue;
				}
				List<LocalDate> options = candidates(offered).stream()
					.filter(date -> fits(employeeId, colleague, offered, date))
					.toList();
				if (!options.isEmpty()) {
					colleagues.put(colleague, options);
				}
			}
			return colleagues;
		}

		/** A pessoa está na situação no dia, e o dia dela não está em outra troca. */
		private boolean is(Long employeeId, LocalDate date, AssignmentStatus status) {
			PersonDay day = new PersonDay(employeeId, date);
			return statuses.get(day) == status && !busy.contains(day);
		}

	}

	record SwapRow(Long id, SwapStatus status, Long requesterId, String requesterName, Long colleagueId,
			String colleagueName, LocalDate requesterDate, LocalDate colleagueDate, Instant createdAt,
			Instant answeredAt, Instant decidedAt) {

		boolean isVisibleTo(CurrentAccount current) {
			return current.employeeId() == null || current.employeeId().equals(requesterId)
					|| current.employeeId().equals(colleagueId);
		}

		/** A situação como ela vale hoje: uma troca aberta com um dia que já chegou não vale mais. */
		SwapStatus statusOn(LocalDate today) {
			boolean expired = !Collections.min(List.of(requesterDate, colleagueDate)).isAfter(today);
			return status.isOpen() && expired ? SwapStatus.INVALIDATED : status;
		}

	}

	/**
	 * @param requesterDate dia em que quem pede trabalha e passa a folgar
	 * @param colleagueDate dia em que o colega trabalha e passa a folgar
	 */
	record NewSwap(Long colleagueId, LocalDate requesterDate, LocalDate colleagueDate) {
	}

	/**
	 * @param hasMore se há outra página
	 * @param next o after da página seguinte; nulo na última
	 */
	record SwapsResponse(List<SwapResponse> swaps, boolean hasMore, String next) {
	}

	/**
	 * @param requesterDate dia em que quem pede trabalha e passa a folgar
	 * @param colleagueDate dia em que o colega trabalha e passa a folgar
	 * @param answeredAt quando o colega respondeu
	 * @param decidedAt quando a gerência decidiu, quem pediu cancelou ou a troca deixou de valer
	 * @param actions o que a conta pode fazer com ela agora
	 */
	record SwapResponse(Long id, SwapStatus status, Person requester, Person colleague, LocalDate requesterDate,
			LocalDate colleagueDate, Instant createdAt, Instant answeredAt, Instant decidedAt,
			List<SwapAction> actions) {

		static SwapResponse of(SwapRow row, CurrentAccount current, LocalDate today) {
			return new SwapResponse(row.id(), row.statusOn(today), new Person(row.requesterId(), row.requesterName()),
					new Person(row.colleagueId(), row.colleagueName()), row.requesterDate(), row.colleagueDate(),
					row.createdAt(), row.answeredAt(), row.decidedAt(), actions(row, current, today));
		}

		static List<SwapAction> actions(SwapRow row, CurrentAccount current, LocalDate today) {
			SwapStatus status = row.statusOn(today);
			if (current.employeeId() == null) {
				// O RH acompanha as trocas, sem decidir.
				return status == SwapStatus.PENDING_ADMIN && current.role() == Role.ADMIN
						? List.of(SwapAction.APPROVE, SwapAction.REJECT) : List.of();
			}
			List<SwapAction> actions = new ArrayList<>();
			if (status == SwapStatus.PENDING_COLLEAGUE && current.employeeId().equals(row.colleagueId())) {
				actions.addAll(List.of(SwapAction.ACCEPT, SwapAction.REJECT));
			}
			if (status.isOpen() && current.employeeId().equals(row.requesterId())) {
				actions.add(SwapAction.CANCEL);
			}
			return actions;
		}

	}

	record Person(Long employeeId, String name) {
	}

	/** @param colleagues vazio se nenhum dia foi escolhido */
	record SwapOptions(List<LocalDate> dates, List<ColleagueOption> colleagues) {
	}

	record ColleagueOption(Long employeeId, String name, List<LocalDate> dates) {
	}

	enum SwapAction {

		ACCEPT, REJECT, APPROVE, CANCEL

	}

	static class SwapInvalidatedException extends ApiException {

		SwapInvalidatedException() {
			super(HttpStatus.CONFLICT, "SWAP_INVALIDATED",
					"Esta troca deixou de valer, porque a escala mudou ou o dia já chegou.");
		}

	}

}
