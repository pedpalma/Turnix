package noc.schedule.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import noc.schedule.web.TooManyAttemptsException;
import org.springframework.stereotype.Component;

/**
 * Limita senhas erradas por chave, como usuário e IP. Fica em memória, porque há uma só instância da API.
 * <p>
 * A tentativa é contada antes de conferir a senha e devolvida se ela estiver certa. Assim, vários pedidos
 * simultâneos não passam do limite.
 */
@Component
class AttemptLimiter {

	static final Duration WINDOW = Duration.ofMinutes(15);

	private static final int CLEANUP_THRESHOLD = 1_000;

	private final Map<String, Attempts> attemptsByKey = new HashMap<>();

	private final Clock clock;

	AttemptLimiter(Clock clock) {
		this.clock = clock;
	}

	/** Conta uma tentativa em todas as chaves, ou em nenhuma se alguma estiver bloqueada. */
	synchronized Attempt begin(Limit... limits) {
		Instant now = clock.instant();
		if (attemptsByKey.size() > CLEANUP_THRESHOLD) {
			attemptsByKey.values().removeIf(attempts -> attempts.isIdle(now));
		}
		for (Limit limit : limits) {
			Attempts attempts = attemptsByKey.get(limit.key());
			if (attempts != null && attempts.isBlocked(now)) {
				throw new TooManyAttemptsException(Duration.between(now, attempts.blockedUntil));
			}
		}
		boolean blocks = false;
		for (Limit limit : limits) {
			Attempts attempts = attemptsByKey.computeIfAbsent(limit.key(), key -> new Attempts());
			attempts.add(now, limit.max());
			blocks |= attempts.isBlocked(now);
		}
		return new Attempt(now, List.of(limits), blocks);
	}

	synchronized void clear() {
		attemptsByKey.clear();
	}

	record Limit(String key, int max) {
	}

	class Attempt {

		private final Instant startedAt;

		private final List<Limit> limits;

		private final boolean blocks;

		private Attempt(Instant startedAt, List<Limit> limits, boolean blocks) {
			this.startedAt = startedAt;
			this.limits = limits;
			this.blocks = blocks;
		}

		/**
		 * Se esta tentativa, caso a senha esteja errada, atingiu o limite e começou um bloqueio. Uma tentativa
		 * simultânea com a senha certa ainda pode desfazer esse bloqueio.
		 */
		boolean blocks() {
			return blocks;
		}

		/** A senha não chegou a ser recusada: a tentativa deixa de contar. */
		void undo() {
			synchronized (AttemptLimiter.this) {
				for (Limit limit : limits) {
					Attempts attempts = attemptsByKey.get(limit.key());
					if (attempts != null) {
						attempts.remove(startedAt, limit.max());
					}
				}
			}
		}

		/** A senha estava certa: além de devolver a tentativa, esquece os erros anteriores da chave. */
		void succeed(String key) {
			synchronized (AttemptLimiter.this) {
				undo();
				attemptsByKey.remove(key);
			}
		}

	}

	private static class Attempts {

		private final List<Instant> instants = new ArrayList<>();

		private Instant blockedUntil;

		boolean isBlocked(Instant now) {
			return blockedUntil != null && now.isBefore(blockedUntil);
		}

		void add(Instant now, int max) {
			if (blockedUntil != null) {
				// O bloqueio terminou: a contagem recomeça.
				blockedUntil = null;
				instants.clear();
			}
			instants.removeIf(instant -> isOld(instant, now));
			instants.add(now);
			if (instants.size() >= max) {
				blockedUntil = now.plus(WINDOW);
			}
		}

		void remove(Instant instant, int max) {
			instants.remove(instant);
			if (instants.size() < max) {
				blockedUntil = null;
			}
		}

		boolean isIdle(Instant now) {
			return !isBlocked(now) && instants.stream().allMatch(instant -> isOld(instant, now));
		}

		private static boolean isOld(Instant instant, Instant now) {
			return !instant.plus(WINDOW).isAfter(now);
		}

	}

}
