package noc.schedule.account;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Usernames {

	public static final int MAX_LENGTH = 60;

	private static final Pattern FORMAT = Pattern.compile("[a-z0-9]+([._-][a-z0-9]+)*");

	private Usernames() {
	}

	public static String normalize(String username) {
		return username.strip().toLowerCase(Locale.ROOT);
	}

	public static boolean isValid(String username) {
		return username.length() <= MAX_LENGTH && FORMAT.matcher(username).matches();
	}

}
