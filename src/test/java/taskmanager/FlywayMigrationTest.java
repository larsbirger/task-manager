package taskmanager;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import taskmanager.model.Responsible;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;
import taskmanager.repository.ResponsibleRepository;
import taskmanager.repository.TaskRepository;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:flywaydb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
class FlywayMigrationTest {

    @Autowired
    private Flyway flyway;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private ResponsibleRepository responsibleRepository;

    @Test
    void flywayAppliesMigrationsAndMatchesJpaSchema() {
        assertThat(flyway.info().applied()).hasSize(3);
        assertThat(flyway.info().applied()[0].getVersion().getVersion()).isEqualTo("1");
        assertThat(flyway.info().applied()[1].getVersion().getVersion()).isEqualTo("2");
        assertThat(flyway.info().applied()[2].getVersion().getVersion()).isEqualTo("3");

        Responsible alice = responsibleRepository.saveAndFlush(new Responsible("Alice"));
        Task parent = new Task("Flyway parent", "Schema matches entity", TaskStatus.TODO);
        parent.setResponsible(alice);
        parent = taskRepository.saveAndFlush(parent);

        Task subtask = new Task("Flyway subtask", null, TaskStatus.DOING);
        subtask.setParent(parent);
        subtask = taskRepository.saveAndFlush(subtask);

        assertThat(parent.getId()).isNotNull();
        assertThat(parent.getResponsible().getName()).isEqualTo("Alice");
        assertThat(subtask.getId()).isNotNull();
        assertThat(taskRepository.findByParentIdOrderByIdAsc(parent.getId()))
                .extracting(Task::getId)
                .containsExactly(subtask.getId());
    }
}
