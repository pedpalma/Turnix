package noc.schedule.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import noc.schedule.account.Account;
import noc.schedule.account.AccountRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SessionService {

	static final Duration IDLE_LIMIT = Duration.ofHours(1);

	/** Evita uma escrita no banco a cada pedido. */
	private static final Duration EXTEND_INTERVAL = Duration.ofMinutes(1);

	private static final SecureRandom RANDOM = new SecureRandom();

	private final SessionRepository sessions;

	private final AccountRepository accounts;

	private final Clock clock;

	SessionService(SessionRepository sessions, AccountRepository accounts, Clock clock) {
		this.sessions = sessions;
		this.accounts = accounts;
		this.clock = clock;
	}

	/**
	 * Abre uma sessão para quem acabou de provar a senha. Se a senha mudou ou a conta foi desativada depois da
	 * conferência, não abre.
	 */
	@Transactional
	public Optional<OpenedSession> open(Long accountId, String verifiedPasswordHash) {
		Instant now = clock.instant();
		return accounts.findByIdForUpdate(accountId)
			.filter(Account::isActive)
			.filter(account -> account.getPasswordHash().equals(verifiedPasswordHash))
			.map(account -> {
				sessions.deleteExpired(accountId, now);
				String token = newToken();
				Session session = sessions.save(new Session(account, hash(token), now, now.plus(IDLE_LIMIT)));
				return new OpenedSession(token, CurrentAccount.of(session));
			});
	}

	/**
	 * @param activity se o pedido veio de alguém usando o site; os automáticos, como a consulta periódica do sininho,
	 * não renovam o prazo, e a sessão termina depois de uma hora sem uso mesmo com o site aberto
	 */
	@Transactional
	public Optional<ActiveSession> authenticate(String token, boolean activity) {
		Instant now = clock.instant();
		return sessions.findValid(hash(token), now).map(session -> {
			boolean extended = activity && !session.getLastUsedAt().plus(EXTEND_INTERVAL).isAfter(now);
			if (extended) {
				sessions.extend(session.getId(), now, now.plus(IDLE_LIMIT));
			}
			return new ActiveSession(CurrentAccount.of(session), extended);
		});
	}

	@Transactional
	public void close(Long sessionId) {
		sessions.deleteSession(sessionId);
	}

	private static String newToken() {
		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	private static byte[] hash(String token) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	record OpenedSession(String token, CurrentAccount account) {
	}

	/** @param extended se o prazo foi renovado e o cookie precisa acompanhar */
	record ActiveSession(CurrentAccount account, boolean extended) {
	}

}
