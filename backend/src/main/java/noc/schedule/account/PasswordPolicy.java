package noc.schedule.account;

import java.nio.charset.StandardCharsets;

public final class PasswordPolicy {

	public static final int MIN_LENGTH = 8;

	/** O bcrypt ignora o que passa disso. */
	private static final int MAX_BYTES = 72;

	private PasswordPolicy() {
	}

	public static boolean fitsBcrypt(String password) {
		return password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
	}

}
