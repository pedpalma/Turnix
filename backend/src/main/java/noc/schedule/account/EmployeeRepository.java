package noc.schedule.account;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {

	Optional<Employee> findFirstByNameIgnoreCaseAndIdNot(String name, Long id);

}
