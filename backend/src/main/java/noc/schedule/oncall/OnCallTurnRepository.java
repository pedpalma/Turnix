package noc.schedule.oncall;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface OnCallTurnRepository extends JpaRepository<OnCallTurn, Long> {

	@Query("select t from OnCallTurn t join fetch t.employee")
	List<OnCallTurn> findAllWithEmployee();

	/** Na hora, e não no fim da transação, para a ordem nova não repetir as semanas da antiga. */
	@Modifying
	@Query("delete from OnCallTurn")
	void clear();

}
