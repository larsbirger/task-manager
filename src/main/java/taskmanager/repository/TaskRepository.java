package taskmanager.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;

import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {

    List<Task> findByStatus(TaskStatus status);

    List<Task> findByStatusOrderByIdAsc(TaskStatus status);

    List<Task> findAllByOrderByIdAsc();

    List<Task> findByParentIsNullOrderByIdAsc();

    List<Task> findByParentIdOrderByIdAsc(Long parentId);

    List<Task> findByTitleContainingIgnoreCase(String query);

    List<Task> findByTitleContainingIgnoreCaseOrderByIdAsc(String query);

    List<Task> findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus status, String query);
}
