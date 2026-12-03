package noc.schedule.account;

import java.text.Normalizer;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import noc.schedule.auth.CurrentAccount;
import noc.schedule.auth.SessionRepository;
import noc.schedule.auth.UnauthenticatedException;
import noc.schedule.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gestão de contas feita por um admin. */
@Service
class AccountService {

	static final int MAX_NAME_LENGTH = 60;

	private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

	/** Caracteres de controle e invisíveis, que fariam dois nomes diferentes parecerem iguais. */
	private static final Pattern INVISIBLE = Pattern.compile("\\p{C}");

	/** Para conferir se um valor está em uso quando o registro ainda não existe. */
	private static final long NO_ID = 0;

	private final AccountRepository accounts;

	private final EmployeeRepository employees;

	private final SessionRepository sessions;

	private final PasswordEncoder passwordEncoder;

	private final Clock clock;

	AccountService(AccountRepository accounts, EmployeeRepository employees, SessionRepository sessions,
			PasswordEncoder passwordEncoder, Clock clock) {
		this.accounts = accounts;
		this.employees = employees;
		this.sessions = sessions;
		this.passwordEncoder = passwordEncoder;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<AccountResponse> list() {
		return accounts.findAllForListing().stream().map(AccountResponse::of).toList();
	}

	/** @param rawPassword senha provisória escolhida pelo admin; vazia para o sistema sortear */
	@Transactional
	public AccountAccess create(CurrentAccount current, String rawRole, String rawUsername, String rawName,
			String rawPassword) {
		lockChanges(current);
		Role role = parseRole(rawRole);
		String username = normalizeUsername(rawUsername);
		String name = normalizeName(rawName);
		String password = provisionalPassword(rawPassword);

		Map<String, String> errors = new LinkedHashMap<>();
		if (role == null) {
			errors.put("role", "Escolha o tipo da conta.");
		}
		else {
			checkName(role, name, NO_ID, errors);
		}
		checkUsername(username, NO_ID, errors);
		checkPassword(password, errors);
		failIfAny(errors);

		String hash = passwordEncoder.encode(password);
		Account account = role == Role.ADMIN ? Account.admin(username, hash)
				: Account.employee(username, hash, employees.save(new Employee(name, LocalDate.now(clock))));
		return new AccountAccess(AccountResponse.of(accounts.save(account)), password);
	}

	@Transactional
	public AccountResponse update(CurrentAccount current, Long id, String rawUsername, String rawName) {
		Account account = findForChange(current, id);
		String username = normalizeUsername(rawUsername);
		String name = normalizeName(rawName);

		Map<String, String> errors = new LinkedHashMap<>();
		checkName(account.getRole(), name, account.getRole() == Role.ADMIN ? NO_ID : account.getEmployee().getId(),
				errors);
		checkUsername(username, id, errors);
		failIfAny(errors);

		account.rename(username);
		if (account.getRole() == Role.EMPLOYEE) {
			account.getEmployee().rename(name);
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
		return new AccountAccess(AccountResponse.of(account), password);
	}

	/**
	 * A pessoa deixa de entrar na hora e faz parte da equipe até o fim do dia. Como ninguém desativa a própria
	 * conta, sempre resta um admin ativo: o que fez o pedido.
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
		account.deactivate();
		if (account.getRole() == Role.EMPLOYEE) {
			account.getEmployee().leave(LocalDate.now(clock));
		}
		sessions.deleteByAccountId(id);
		return AccountResponse.of(account);
	}

	/** A conta volta com a mesma senha. */
	@Transactional
	public AccountResponse reactivate(CurrentAccount current, Long id) {
		Account account = findForChange(current, id);
		if (!account.isActive()) {
			account.reactivate();
			if (account.getRole() == Role.EMPLOYEE) {
				account.getEmployee().comeBack();
			}
		}
		return AccountResponse.of(account);
	}

	/** Confere a sessão depois de esperar a vez: a mudança anterior pode ter tirado o acesso de quem pediu esta. */
	private void lockChanges(CurrentAccount current) {
		accounts.lockAccountChanges();
		if (!sessions.existsById(current.sessionId())) {
			throw new UnauthenticatedException();
		}
	}

	private Account findForChange(CurrentAccount current, Long id) {
		lockChanges(current);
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
		if (role == Role.ADMIN) {
			if (!name.isEmpty()) {
				errors.put("name", "A conta de admin não aparece na escala e não tem nome.");
			}
		}
		else if (name.isEmpty()) {
			errors.put("name", "Informe o nome.");
		}
		else if (name.length() > MAX_NAME_LENGTH) {
			errors.put("name", "O nome é longo demais.");
		}
		else if (INVISIBLE.matcher(name).find()) {
			errors.put("name", "O nome tem caracteres que não podem ser usados.");
		}
		else {
			employees.findFirstByNameIgnoreCaseAndIdNot(name, ownEmployeeId)
				.ifPresent(existing -> errors.put("name", "Já existe " + existing.getName()
						+ ". Inclua algo para diferenciar, como uma inicial."));
		}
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

	private static String normalizeName(String name) {
		if (name == null) {
			return "";
		}
		// O mesmo acento pode vir de duas formas, conforme o aparelho.
		return Normalizer.normalize(SPACES.matcher(name).replaceAll(" "), Normalizer.Form.NFC).strip();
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
