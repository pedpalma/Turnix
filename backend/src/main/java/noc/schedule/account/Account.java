package noc.schedule.account;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;

@Entity
public class Account {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	private String username;

	private String passwordHash;

	@Enumerated(EnumType.STRING)
	private Role role;

	@OneToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "employee_id")
	private Employee employee;

	private boolean active;

	private boolean mustChangePassword;

	protected Account() {
	}

	private Account(String username, String provisionalPasswordHash, Role role, Employee employee) {
		this.username = username;
		this.passwordHash = provisionalPasswordHash;
		this.role = role;
		this.employee = employee;
		this.active = true;
		this.mustChangePassword = true;
	}

	public static Account admin(String username, String provisionalPasswordHash) {
		return new Account(username, provisionalPasswordHash, Role.ADMIN, null);
	}

	public static Account employee(String username, String provisionalPasswordHash, Employee employee) {
		return new Account(username, provisionalPasswordHash, Role.EMPLOYEE, employee);
	}

	/** Senha escolhida pela própria pessoa. */
	public void changePassword(String passwordHash) {
		this.passwordHash = passwordHash;
		this.mustChangePassword = false;
	}

	/** Senha sorteada pelo sistema, que a pessoa precisa trocar ao entrar. */
	public void resetPassword(String provisionalPasswordHash) {
		this.passwordHash = provisionalPasswordHash;
		this.mustChangePassword = true;
	}

	public Long getId() {
		return id;
	}

	public String getUsername() {
		return username;
	}

	public String getPasswordHash() {
		return passwordHash;
	}

	public Role getRole() {
		return role;
	}

	public Employee getEmployee() {
		return employee;
	}

	public boolean isActive() {
		return active;
	}

	public boolean isMustChangePassword() {
		return mustChangePassword;
	}

}
