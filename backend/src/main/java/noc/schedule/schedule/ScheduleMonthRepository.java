package noc.schedule.schedule;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface ScheduleMonthRepository extends JpaRepository<ScheduleMonth, LocalDate> {

	List<ScheduleMonth> findAllByOrderByFirstDay();

}
