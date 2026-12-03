package noc.schedule.auth;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SessionRepository extends JpaRepository<Session, Long> {

	@Query("""
			select s from Session s
			join fetch s.account a
			left join fetch a.employee
			where s.tokenHash = :tokenHash and s.expiresAt > :now and a.active
			""")
	Optional<Session> findValid(byte[] tokenHash, Instant now);

	@Modifying
	@Query("update Session s set s.lastUsedAt = :now, s.expiresAt = :expiresAt where s.id = :id")
	void extend(Long id, Instant now, Instant expiresAt);

	@Modifying
	@Query("delete from Session s where s.id = :id")
	void deleteSession(Long id);

	@Modifying
	@Query("delete from Session s where s.account.id = :accountId")
	void deleteByAccountId(Long accountId);

	@Modifying
	@Query("delete from Session s where s.account.id = :accountId and s.id <> :keptId")
	void deleteOthers(Long accountId, Long keptId);

	@Modifying
	@Query("delete from Session s where s.account.id = :accountId and s.expiresAt <= :now")
	void deleteExpired(Long accountId, Instant now);

}
