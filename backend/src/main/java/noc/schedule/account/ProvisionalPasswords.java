package noc.schedule.account;

import java.security.SecureRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Sorteia senhas como {@code k7mp-x3qd-9vhr}, fáceis de ditar. */
final class ProvisionalPasswords {

	// Sem 0, 1, i, l e o, que se confundem.
	private static final String ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";

	private static final SecureRandom RANDOM = new SecureRandom();

	private ProvisionalPasswords() {
	}

	static String generate() {
		return IntStream.range(0, 3).mapToObj(group -> randomGroup()).collect(Collectors.joining("-"));
	}

	private static String randomGroup() {
		return RANDOM.ints(4, 0, ALPHABET.length())
			.mapToObj(index -> String.valueOf(ALPHABET.charAt(index)))
			.collect(Collectors.joining());
	}

}
