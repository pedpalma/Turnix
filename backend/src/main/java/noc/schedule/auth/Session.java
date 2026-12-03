package noc.schedule.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import java.time.Instant;
import noc.schedule.account.Account;

@Entity
public class Session {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "account_id")
	private Account account;

	private byte[] tokenHash;

	private Instant lastUsedAt;

	private Instant expiresAt;

	protected Session() {
	}

	Session(Account account, byte[] tokenHash, Instant lastUsedAt, Instant expiresAt) {
		this.account = account;
		this.tokenHash = tokenHash;
		this.lastUsedAt = lastUsedAt;
		this.expiresAt = expiresAt;
	}

	Long getId() {
		return id;
	}

	Account getAccount() {
		return account;
	}

	Instant getLastUsedAt() {
		return lastUsedAt;
	}

}
