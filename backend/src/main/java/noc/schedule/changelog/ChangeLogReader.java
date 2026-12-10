package noc.schedule.changelog;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.web.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Consulta do histórico, com o que cada papel pode ver. */
@Service
class ChangeLogReader {

	private static final int PAGE_SIZE = 20;

	private static final String VISIBLE = "(:everything or c.visibility = 'TEAM')";

	private final JdbcClient jdbc;

	ChangeLogReader(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * @param accountId só o que esta conta fez; nulo para todas
	 * @param page a começar por 1, com o mais recente
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public ChangeLogResponse find(CurrentAccount current, Long accountId, int page) {
		if (page < 1) {
			throw ApiException.invalidField("page", "As páginas começam em 1.");
		}
		boolean everything = current.role().seesEverything();
		List<EntryRow> rows = jdbc
			.sql("select c.id, c.account_id, coalesce(e.name, a.username) as account_name, c.action, "
					+ "coalesce(te.name, ta.username) as target_name, c.created_at from change_log c "
					+ "left join account a on a.id = c.account_id left join employee e on e.id = a.employee_id "
					+ "left join account ta on ta.id = c.target_account_id "
					+ "left join employee te on te.id = ta.employee_id where " + VISIBLE
					+ " and (cast(:account as bigint) is null or c.account_id = :account) "
					+ "order by c.id desc limit :limit offset :offset")
			.param("everything", everything)
			.param("account", accountId)
			.param("limit", PAGE_SIZE + 1)
			.param("offset", (page - 1L) * PAGE_SIZE)
			.query((row, number) -> new EntryRow(row.getLong("id"), row.getObject("account_id", Long.class),
					row.getString("account_name"), ChangeAction.valueOf(row.getString("action")),
					row.getString("target_name"), row.getObject("created_at", OffsetDateTime.class).toInstant()))
			.list();
		List<EntryRow> shown = rows.stream().limit(PAGE_SIZE).toList();
		Map<Long, List<Item>> items = items(shown.stream().map(EntryRow::id).toList());
		return new ChangeLogResponse(
				shown.stream()
					.map(row -> new Entry(row.id(), row.createdAt(),
							row.accountId() == null ? null : new Author(row.accountId(), row.accountName()),
							row.action(), row.targetName(), items.getOrDefault(row.id(), List.of())))
					.toList(),
				rows.size() > PAGE_SIZE, authors(everything));
	}

	private List<Author> authors(boolean everything) {
		return jdbc
			.sql("select a.id, coalesce(e.name, a.username) as name from account a "
					+ "left join employee e on e.id = a.employee_id where exists "
					+ "(select 1 from change_log c where c.account_id = a.id and " + VISIBLE + ") "
					+ "order by lower(coalesce(e.name, a.username)), a.id")
			.param("everything", everything)
			.query(Author.class)
			.list();
	}

	private Map<Long, List<Item>> items(List<Long> entryIds) {
		if (entryIds.isEmpty()) {
			return Map.of();
		}
		Map<String, String> names = jdbc.sql("select id, name from employee")
			.query((row, number) -> Map.entry(row.getString("id"), row.getString("name")))
			.list()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		Map<Long, List<ItemRow>> rows = jdbc
			.sql("select i.change_log_id, i.date, i.field, e.name, i.old_value, i.new_value from change_log_item i "
					+ "left join employee e on e.id = i.employee_id where i.change_log_id in (:ids) "
					+ "order by lower(e.name), e.id, i.date, i.id")
			.param("ids", entryIds)
			.query((row, number) -> {
				ChangeField field = ChangeField.valueOf(row.getString("field"));
				return new ItemRow(row.getLong("change_log_id"), row.getObject("date", LocalDate.class), field,
						row.getString("name"), describe(field, row.getString("old_value"), names),
						describe(field, row.getString("new_value"), names));
			})
			.list()
			.stream()
			.collect(Collectors.groupingBy(ItemRow::entryId));
		return rows.entrySet()
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, entry -> joinDays(entry.getValue())));
	}

	private static String describe(ChangeField field, String value, Map<String, String> names) {
		if (value == null) {
			return null;
		}
		return switch (field) {
			case ON_CALL, ROTATION -> Arrays.stream(value.split(",")).map(names::get).collect(Collectors.joining(", "));
			// Na entrada e na saída, o que interessa é o período, e não a situação de cada dia.
			case JOINED, LEFT -> null;
			default -> value;
		};
	}

	/** Junta os dias seguidos com a mesma mudança. Os de uma pessoa chegam juntos e em ordem. */
	private static List<Item> joinDays(List<ItemRow> rows) {
		List<Item> items = new ArrayList<>();
		for (ChangeField field : ChangeField.values()) {
			Item last = null;
			for (ItemRow row : rows) {
				if (row.field() != field) {
					continue;
				}
				if (last != null && last.isContinuedBy(row)) {
					items.removeLast();
					last = last.until(row.date());
				}
				else {
					last = new Item(field, row.person(), row.date(), row.date(), row.oldValue(), row.newValue());
				}
				items.add(last);
			}
		}
		return items;
	}

	private record EntryRow(Long id, Long accountId, String accountName, ChangeAction action, String targetName,
			Instant createdAt) {
	}

	private record ItemRow(Long entryId, LocalDate date, ChangeField field, String person, String oldValue,
			String newValue) {
	}

	/**
	 * @param entries do mais recente para o mais antigo
	 * @param hasMore se há outra página
	 * @param authors contas com mudanças visíveis para quem consulta, em ordem alfabética
	 */
	record ChangeLogResponse(List<Entry> entries, boolean hasMore, List<Author> authors) {
	}

	/**
	 * @param author quem fez a mudança; nulo para os comandos do servidor
	 * @param target nome ou usuário da conta mudada, nas ações de gestão de contas
	 */
	record Entry(Long id, Instant createdAt, Author author, ChangeAction action, String target, List<Item> items) {
	}

	record Author(Long id, String name) {
	}

	/**
	 * Mudança igual em dias seguidos.
	 *
	 * @param person nome na escala, nas mudanças de situação
	 * @param firstDate nula no que não tem data
	 * @param oldValue nulo se não havia valor. No plantão e na ordem dele, são os nomes
	 */
	record Item(ChangeField field, String person, LocalDate firstDate, LocalDate lastDate, String oldValue,
			String newValue) {

		private boolean isContinuedBy(ItemRow row) {
			return lastDate != null && lastDate.plusDays(1).equals(row.date()) && Objects.equals(person, row.person())
					&& Objects.equals(oldValue, row.oldValue()) && Objects.equals(newValue, row.newValue());
		}

		private Item until(LocalDate date) {
			return new Item(field, person, firstDate, date, oldValue, newValue);
		}

	}

}
