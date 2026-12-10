package noc.schedule.account;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import noc.schedule.auth.ChangeLock;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.auth.SessionRepository;
import noc.schedule.calendar.CalendarService;
import noc.schedule.changelog.Change;
import noc.schedule.changelog.ChangeAction;
import noc.schedule.changelog.ChangeField;
import noc.schedule.changelog.ChangeLog;
import noc.schedule.oncall.OnCallService;
import noc.schedule.schedule.ScheduleDays;
import noc.schedule.schedule.ScheduleRules;
import noc.schedule.web.ApiException;
import noc.schedule.web.DisplayNames;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gestão de contas feita por um admin. */
@Service
class AccountService {

	/** Para conferir se um valor está em uso quando o registro ainda não existe. */
	private static final long NO_ID = 0;

	private final AccountRepository accounts;

	private final EmployeeRepository employees;

	private final SessionRepository sessions;

	private final ChangeLock changeLock;

	private final ChangeLog changeLog;

	private final OnCallService onCall;

	private final ScheduleDays scheduleDays;

	private final CalendarService calendar;

	private final ScheduleRules rules;

	private final PasswordEncoder passwordEncoder;

	private final Clock clock;

	AccountService(AccountRepository accounts, EmployeeRepository employees, SessionRepository sessions,
			ChangeLock changeLock, ChangeLog changeLog, OnCallService onCall, ScheduleDays scheduleDays,
			CalendarService calendar, ScheduleRules rules, PasswordEncoder passwordEncoder, Clock clock) {
		this.accounts = accounts;
		this.employees = employees;
		this.sessions = sessions;
		this.changeLock = changeLock;
		this.changeLog = changeLog;
		this.onCall = onCall;
		this.scheduleDays = scheduleDays;
		this.calendar = calendar;
		this.rules = rules;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<AccountResponse> list() {
		return accounts.findAllForListing().stream().map(AccountResponse::of).toList();
	}

	/**
	 * @param rawFixedDayOff dia útil de folga fixa, como MONDAY; nulo para nenhum
	 * @param rawPassword senha provisória escolhida pelo admin; vazia para o sistema sortear
	 */
	@Transactional
	public AccountAccess create(CurrentAccount current, String rawRole, String rawUsername, String rawName,
			String rawFixedDayOff, String rawPassword) {
		changeLock.acquire(current);
		Role role = parseRole(rawRole);
		String username = normalizeUsername(rawUsername);
		String name = DisplayNames.normalize(rawName);
		String password = provisionalPassword(rawPassword);

		Map<String, String> errors = new LinkedHashMap<>();
		if (role == null) {
			errors.put("role", "Escolha o tipo da conta.");
		}
		else {
			checkName(role, name, NO_ID, errors);
		}
		DayOfWeek fixedDayOff = fixedDayOff(role, rawFixedDayOff, errors);
		checkUsername(username, NO_ID, errors);
		checkPassword(password, errors);
		failIfAny(errors);

		String hash = passwordEncoder.encode(password);
		List<Change> changes = new ArrayList<>();
		changes.add(Change.of(ChangeField.USERNAME, null, username));
		Account account;
		if (role == Role.ADMIN) {
			account = Account.admin(username, hash);
		}
		else if (role == Role.HR) {
			account = Account.hr(username, hash);
		}
		else {
			Employee employee = new Employee(name, LocalDate.now(clock));
			employee.changeFixedDayOff(fixedDayOff);
			changes.add(Change.of(ChangeField.NAME, null, name));
			if (fixedDayOff != null) {
				changes.add(Change.of(ChangeField.FIXED_DAY_OFF, null, fixedDayOff.name()));
			}
			changes.addAll(join(employee));
			account = Account.employee(username, hash, employee);
		}
		accounts.save(account);
		changeLog.recordAccount(current.accountId(), ChangeAction.ACCOUNT_CREATED, account.getId(), changes);
		return new AccountAccess(AccountResponse.of(account), password);
	}

	/**
	 * Uma folga fixa nova muda os rascunhos a partir de hoje, se a folga fixa está ligada. Os meses publicados não
	 * mudam.
	 *
	 * @param rawFixedDayOff dia útil de folga fixa, como MONDAY; nulo para nenhum
	 */
	@Transactional
	public AccountResponse update(CurrentAccount current, Long id, String rawUsername, String rawName,
			String rawFixedDayOff) {
		Account account = findForChange(current, id);
		String username = normalizeUsername(rawUsername);
		String name = DisplayNames.normalize(rawName);

		Map<String, String> errors = new LinkedHashMap<>();
		checkName(account.getRole(), name,
				account.getRole() != Role.EMPLOYEE ? NO_ID : account.getEmployee().getId(), errors);
		DayOfWeek fixedDayOff = fixedDayOff(account.getRole(), rawFixedDayOff, errors);
		checkUsername(username, id, errors);
		failIfAny(errors);

		List<Change> changes = new ArrayList<>();
		if (!username.equals(account.getUsername())) {
			changes.add(Change.of(ChangeField.USERNAME, account.getUsername(), username));
			account.rename(username);
		}
		if (account.getRole() == Role.EMPLOYEE && !name.equals(account.getEmployee().getName())) {
			changes.add(Change.of(ChangeField.NAME, account.getEmployee().getName(), name));
			account.getEmployee().rename(name);
		}
		if (account.getRole() == Role.EMPLOYEE && fixedDayOff != account.getEmployee().getFixedDayOff()) {
			changes.addAll(changeFixedDayOff(account.getEmployee(), fixedDayOff));
		}
		if (!changes.isEmpty()) {
			changeLog.recordAccount(current.accountId(), ChangeAction.ACCOUNT_UPDATED, id, changes);
		}
		return AccountResponse.of(account);
	}

	/** Cria outra senha provisória e encerra todas as sessões da conta. */
	@Transactional
	public AccountAccess resetPassword(CurrentAccount current, Long id, String rawPassword) {
		Account account = findForChange(current, id);
		if (id.equals(current.accountId())) {
			throw conflict("OWN_ACCOUNT", "Para mudar a sua própria senha, use a troca de senha da sua conta.");
		}
		if (!account.isActive()) {
			throw conflict("ACCOUNT_INACTIVE", "Reative a conta antes de criar outra senha.");
		}
		String password = provisionalPassword(rawPassword);
		Map<String, String> errors = new LinkedHashMap<>();
		checkPassword(password, errors);
		failIfAny(errors);

		account.resetPassword(passwordEncoder.encode(password));
		sessions.deleteByAccountId(id);
		changeLog.recordAccount(current.accountId(), ChangeAction.PASSWORD_RESET, id, List.of());
		return new AccountAccess(AccountResponse.of(account), password);
	}

	/**
	 * A pessoa deixa de entrar na hora e faz parte da equipe até o fim do dia. Depois, sai da escala e da ordem do
	 * plantão. Como ninguém desativa a própria conta, sempre resta um admin ativo: o que fez o pedido.
	 */
	@Transactional
	public AccountResponse deactivate(CurrentAccount current, Long id) {
		Account account = findForChange(current, id);
		if (id.equals(current.accountId())) {
			throw conflict("OWN_ACCOUNT", "Você não pode desativar a sua própria conta.");
		}
		if (!account.isActive()) {
			return AccountResponse.of(account);
		}
		List<Change> changes = new ArrayList<>();
		if (account.getRole() == Role.EMPLOYEE) {
			LocalDate lastDay = LocalDate.now(clock);
			changes.addAll(scheduleDays.removeEmployee(account.getEmployee().getId(), lastDay));
			changes.addAll(onCall.remove(account.getEmployee()));
			account.getEmployee().leave(lastDay);
			calendar.forget(account.getEmployee().getId());
		}
		account.deactivate();
		// Os avisos consultam no banco quem está ativo, e quem sai não recebe o do próprio plantão.
		accounts.flush();
		sessions.deleteByAccountId(id);
		changeLog.recordAccount(current.accountId(), ChangeAction.ACCOUNT_DEACTIVATED, id, changes);
		return AccountResponse.of(account);
	}

	/** A conta volta com a mesma senha, e a pessoa volta à escala a partir de hoje. */
	@Transactional
	public AccountResponse reactivate(CurrentAccount current, Long id) {
		Account account = findForChange(current, id);
		if (!account.isActive()) {
			account.reactivate();
			List<Change> changes = List.of();
			if (account.getRole() == Role.EMPLOYEE) {
				account.getEmployee().comeBack();
				changes = join(account.getEmployee());
			}
			changeLog.recordAccount(current.accountId(), ChangeAction.ACCOUNT_REACTIVATED, id, changes);
		}
		return AccountResponse.of(account);
	}

	private List<Change> changeFixedDayOff(Employee employee, DayOfWeek day) {
		DayOfWeek old = employee.getFixedDayOff();
		List<Change> changes = new ArrayList<>();
		changes.add(Change.of(ChangeField.FIXED_DAY_OFF, old == null ? null : old.name(),
				day == null ? null : day.name()));
		employee.changeFixedDayOff(day);
		// A escala lê o dia no banco.
		employees.saveAndFlush(employee);
		if (rules.fixedDaysOff()) {
			changes.addAll(scheduleDays.moveFixedDayOff(employee.getId(), old, day, LocalDate.now(clock)));
		}
		return changes;
	}

	/** Coloca a pessoa nos meses já criados, a partir de hoje. */
	private List<Change> join(Employee employee) {
		employees.saveAndFlush(employee);
		return scheduleDays.fillMissing(LocalDate.now(clock));
	}

	private Account findForChange(CurrentAccount current, Long id) {
		changeLock.acquire(current);
		return accounts.findByIdForUpdate(id)
			.orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Conta não encontrada."));
	}

	private void checkUsername(String username, long ownId, Map<String, String> errors) {
		if (username.isEmpty()) {
			errors.put("username", "Informe o usuário.");
		}
		else if (username.length() > Usernames.MAX_LENGTH) {
			errors.put("username", "O usuário é longo demais.");
		}
		else if (!Usernames.isValid(username)) {
			errors.put("username", Usernames.INVALID_MESSAGE);
		}
		else if (accounts.existsByUsernameAndIdNot(username, ownId)) {
			errors.put("username", "O usuário " + username + " já existe.");
		}
	}

	private void checkName(Role role, String name, long ownEmployeeId, Map<String, String> errors) {
		if (role != Role.EMPLOYEE) {
			if (!name.isEmpty()) {
				errors.put("name", "Esta conta não aparece na escala e não tem nome.");
			}
		}
		else if (DisplayNames.problemWith(name) != null) {
			errors.put("name", DisplayNames.problemWith(name));
		}
		else {
			employees.findFirstByNameIgnoreCaseAndIdNot(name, ownEmployeeId)
				.ifPresent(existing -> errors.put("name", "Já existe " + existing.getName()
						+ ". Inclua algo para diferenciar, como uma inicial."));
		}
	}

	/** Só funcionário tem folga fixa, e só de segunda a sexta. */
	private static DayOfWeek fixedDayOff(Role role, String rawDay, Map<String, String> errors) {
		if (rawDay == null || rawDay.isBlank()) {
			return null;
		}
		if (role != Role.EMPLOYEE) {
			errors.put("fixedDayOff", "Esta conta não aparece na escala e não tem folga fixa.");
			return null;
		}
		DayOfWeek day = Arrays.stream(DayOfWeek.values())
			.filter(value -> value.name().equals(rawDay))
			.findFirst()
			.orElse(null);
		if (day == null || day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY) {
			errors.put("fixedDayOff", "Escolha um dia de segunda a sexta.");
			return null;
		}
		return day;
	}

	private static void checkPassword(String password, Map<String, String> errors) {
		if (password.length() < PasswordPolicy.MIN_LENGTH) {
			errors.put("provisionalPassword", "Use pelo menos " + PasswordPolicy.MIN_LENGTH + " caracteres.");
		}
		else if (!PasswordPolicy.fitsBcrypt(password)) {
			errors.put("provisionalPassword", "A senha é longa demais.");
		}
	}

	private static void failIfAny(Map<String, String> errors) {
		if (!errors.isEmpty()) {
			throw ApiException.invalidFields(errors);
		}
	}

	private static Role parseRole(String role) {
		return Arrays.stream(Role.values()).filter(value -> value.name().equals(role)).findFirst().orElse(null);
	}

	private static String normalizeUsername(String username) {
		return username == null ? "" : Usernames.normalize(username);
	}

	/** Espaços nas pontas não aparecem para quem recebe a senha, então não fazem parte dela. */
	private static String provisionalPassword(String password) {
		return password == null || password.isBlank() ? ProvisionalPasswords.generate() : password.strip();
	}

	private static ApiException conflict(String code, String message) {
		return new ApiException(HttpStatus.CONFLICT, code, message);
	}

	/** @param provisionalPassword só existe aqui: o banco guarda apenas o hash */
	record AccountAccess(AccountResponse account, String provisionalPassword) {
	}

}
