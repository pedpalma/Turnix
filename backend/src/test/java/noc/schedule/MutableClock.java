package noc.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Relógio que os testes adiantam. */
public class MutableClock extends Clock {

	private Instant now;

	public MutableClock() {
		reset();
	}

	public void reset() {
		now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
	}

	public void set(Instant instant) {
		now = instant;
	}

	public void advance(Duration duration) {
		now = now.plus(duration);
	}

	@Override
	public Instant instant() {
		return now;
	}

	@Override
	public ZoneId getZone() {
		return ZoneId.of("America/Sao_Paulo");
	}

	@Override
	public Clock withZone(ZoneId zone) {
		throw new UnsupportedOperationException();
	}

}
