package taskmanager.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import taskmanager.model.Responsible;

import java.util.List;
import java.util.Optional;

public interface ResponsibleRepository extends JpaRepository<Responsible, Long> {

    List<Responsible> findAllByOrderByNameAsc();

    Optional<Responsible> findByNameIgnoreCase(String name);
}
