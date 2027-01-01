package taskmanager.repository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import taskmanager.model.Responsible;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
class TaskRepositoryTest {

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private ResponsibleRepository responsibleRepository;

    @Autowired
    private TestEntityManager entityManager;

    @Test
    void saveAndFindByIdPersistsTask() {
        Task saved = taskRepository.saveAndFlush(new Task("Buy milk", "2% organic", TaskStatus.TODO));

        assertThat(saved.getId()).isNotNull();

        Optional<Task> found = taskRepository.findById(saved.getId());
        assertThat(found).isPresent();
        assertThat(found.get().getTitle()).isEqualTo("Buy milk");
        assertThat(found.get().getDescription()).isEqualTo("2% organic");
        assertThat(found.get().getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void saveAllowsNullDescription() {
        Task saved = taskRepository.saveAndFlush(new Task("Quick task", null, TaskStatus.TODO));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getDescription()).isNull();
    }

    @Test
    void saveRejectsNullTitle() {
        Task task = new Task(null, "Missing title", TaskStatus.TODO);

        assertThatThrownBy(() -> taskRepository.saveAndFlush(task))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void saveWithDefaultConstructorPersistsTodoStatus() {
        Task task = new Task();
        task.setTitle("Default status task");

        Task saved = taskRepository.saveAndFlush(task);

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void findByStatusReturnsMatchingTasksOnly() {
        taskRepository.save(new Task("Task 1", "First", TaskStatus.TODO));
        taskRepository.save(new Task("Task 2", "Second", TaskStatus.DOING));
        taskRepository.save(new Task("Task 3", "Third", TaskStatus.TODO));
        taskRepository.flush();

        List<Task> todoTasks = taskRepository.findByStatus(TaskStatus.TODO);
        List<Task> doneTasks = taskRepository.findByStatus(TaskStatus.DONE);

        assertThat(todoTasks)
                .extracting(Task::getTitle)
                .containsExactlyInAnyOrder("Task 1", "Task 3");
        assertThat(doneTasks).isEmpty();
    }

    @Test
    void findByStatusOrderByIdAscReturnsMatchingTasksInOrder() {
        Task first = taskRepository.save(new Task("First TODO", null, TaskStatus.TODO));
        taskRepository.save(new Task("Middle DOING", null, TaskStatus.DOING));
        Task second = taskRepository.save(new Task("Second TODO", null, TaskStatus.TODO));
        taskRepository.flush();

        List<Task> orderedTodo = taskRepository.findByStatusOrderByIdAsc(TaskStatus.TODO);

        assertThat(orderedTodo)
                .extracting(Task::getId)
                .containsExactly(first.getId(), second.getId());
    }

    @Test
    void findAllByOrderByIdAscReturnsTasksSortedById() {
        Task first = taskRepository.save(new Task("First", null, TaskStatus.TODO));
        Task second = taskRepository.save(new Task("Second", null, TaskStatus.DOING));
        Task third = taskRepository.save(new Task("Third", null, TaskStatus.DONE));
        taskRepository.flush();

        List<Task> ordered = taskRepository.findAllByOrderByIdAsc();

        assertThat(ordered)
                .extracting(Task::getId)
                .containsExactly(first.getId(), second.getId(), third.getId());
    }

    @Test
    void findByTitleContainingIgnoreCaseMatchesSubstringsCaseInsensitively() {
        taskRepository.save(new Task("Spring Boot Setup", null, TaskStatus.DONE));
        taskRepository.save(new Task("Write spring tests", null, TaskStatus.DOING));
        taskRepository.save(new Task("Update documentation", null, TaskStatus.TODO));
        taskRepository.flush();

        List<Task> matches = taskRepository.findByTitleContainingIgnoreCase("SPRING");
        List<Task> noMatches = taskRepository.findByTitleContainingIgnoreCase("nonexistent");

        assertThat(matches)
                .extracting(Task::getTitle)
                .containsExactlyInAnyOrder("Spring Boot Setup", "Write spring tests");
        assertThat(noMatches).isEmpty();
    }

    @Test
    void findByTitleAndStatusOrderedByIdAsc() {
        Task first = taskRepository.save(new Task("Spring Boot Setup", null, TaskStatus.DONE));
        Task second = taskRepository.save(new Task("Write spring tests", null, TaskStatus.DOING));
        Task third = taskRepository.save(new Task("Spring security review", null, TaskStatus.DOING));
        taskRepository.flush();

        List<Task> byTitle = taskRepository.findByTitleContainingIgnoreCaseOrderByIdAsc("spring");
        List<Task> byStatusAndTitle = taskRepository
                .findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus.DOING, "SPRING");

        assertThat(byTitle)
                .extracting(Task::getId)
                .containsExactly(first.getId(), second.getId(), third.getId());
        assertThat(byStatusAndTitle)
                .extracting(Task::getId)
                .containsExactly(second.getId(), third.getId());
    }

    @Test
    void deleteByIdRemovesTask() {
        Task saved = taskRepository.saveAndFlush(new Task("Temporary", null, TaskStatus.TODO));

        taskRepository.deleteById(saved.getId());
        taskRepository.flush();

        assertThat(taskRepository.findById(saved.getId())).isEmpty();
    }

    @Test
    void saveAndQuerySubtasksByParent() {
        Task parent = taskRepository.saveAndFlush(new Task("Parent", null, TaskStatus.TODO));
        Task otherTopLevel = taskRepository.saveAndFlush(new Task("Other top-level", null, TaskStatus.TODO));

        Task child1 = new Task("Child 1", null, TaskStatus.DOING);
        child1.setParent(parent);
        child1 = taskRepository.saveAndFlush(child1);

        Task child2 = new Task("Child 2", null, TaskStatus.DONE);
        child2.setParent(parent);
        child2 = taskRepository.saveAndFlush(child2);

        entityManager.clear();

        List<Task> topLevel = taskRepository.findByParentIsNullOrderByIdAsc();
        List<Task> subtasks = taskRepository.findByParentIdOrderByIdAsc(parent.getId());

        assertThat(topLevel)
                .extracting(Task::getId)
                .containsExactly(parent.getId(), otherTopLevel.getId());
        assertThat(subtasks)
                .extracting(Task::getId)
                .containsExactly(child1.getId(), child2.getId());
    }

    @Test
    void deletingParentTaskCascadesToSubtasks() {
        Task parent = taskRepository.saveAndFlush(new Task("Parent", null, TaskStatus.TODO));
        Task child = new Task("Child", null, TaskStatus.TODO);
        child.setParent(parent);
        child = taskRepository.saveAndFlush(child);

        entityManager.clear();

        taskRepository.deleteById(parent.getId());
        taskRepository.flush();

        assertThat(taskRepository.findById(parent.getId())).isEmpty();
        assertThat(taskRepository.findById(child.getId())).isEmpty();
    }

    @Test
    void saveTaskWithResponsiblePersistsRelation() {
        Responsible alice = responsibleRepository.saveAndFlush(new Responsible("Alice"));
        Task task = new Task("Prepare demo", null, TaskStatus.DOING);
        task.setResponsible(alice);

        Task saved = taskRepository.saveAndFlush(task);
        entityManager.clear();

        Task reloaded = taskRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getResponsible()).isNotNull();
        assertThat(reloaded.getResponsible().getId()).isEqualTo(alice.getId());
        assertThat(reloaded.getResponsible().getName()).isEqualTo("Alice");
    }
}
