package noc.schedule.account;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface AccountRepository extends JpaRepository<Account, Long> {

	Optional<Account> findByUsername(String username);

	boolean existsByUsername(String username);

	boolean existsByUsernameAndIdNot(String username, Long id);

	@Query("""
			select a from Account a
			left join fetch a.employee e
			order by a.active desc, lower(coalesce(e.name, a.username)), a.id
			""")
	List<Account> findAllForListing();

	/**
	 * Faz as mudanças de contas acontecerem uma por vez, até o fim da transação. Sem isso, dois pedidos
	 * simultâneos poderiam repetir um nome ou desativar os últimos admins. Deve vir antes de qualquer leitura.
	 */
	@Query(value = "select 1 from pg_advisory_xact_lock(7001)", nativeQuery = true)
	int lockAccountChanges();

	/** Trava a conta até o fim da transação, para senha e sessões não mudarem ao mesmo tempo. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select a from Account a where a.id = :id")
	Optional<Account> findByIdForUpdate(Long id);

}
