package taskmanager.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TaskTest {

    @Test
    void defaultConstructorDefaultsStatusToTodo() {
        Task task = new Task();

        assertThat(task.getId()).isNull();
        assertThat(task.getTitle()).isNull();
        assertThat(task.getDescription()).isNull();
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void parameterizedConstructorSetsAllFields() {
        Task task = new Task("Write tests", "Add JUnit tests for all layers", TaskStatus.DOING);

        assertThat(task.getId()).isNull();
        assertThat(task.getTitle()).isEqualTo("Write tests");
        assertThat(task.getDescription()).isEqualTo("Add JUnit tests for all layers");
        assertThat(task.getStatus()).isEqualTo(TaskStatus.DOING);
    }

    @Test
    void parameterizedConstructorDefaultsNullStatusToTodo() {
        Task task = new Task("Write tests", null, null);

        assertThat(task.getTitle()).isEqualTo("Write tests");
        assertThat(task.getDescription()).isNull();
        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void settersUpdateFields() {
        Task task = new Task();

        task.setId(42L);
        task.setTitle("Deploy app");
        task.setDescription("Deploy to staging");
        task.setStatus(TaskStatus.DONE);

        assertThat(task.getId()).isEqualTo(42L);
        assertThat(task.getTitle()).isEqualTo("Deploy app");
        assertThat(task.getDescription()).isEqualTo("Deploy to staging");
        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
    }

    @Test
    void setStatusDefaultsNullToTodo() {
        Task task = new Task("Refactor", "Clean up code", TaskStatus.DONE);

        task.setStatus(null);

        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void taskStatusContainsExpectedValuesInOrder() {
        assertThat(TaskStatus.values())
                .containsExactly(TaskStatus.TODO, TaskStatus.DOING, TaskStatus.DONE);
    }

    @Test
    void parentAndSubtasksCanBeAssigned() {
        Task parent = new Task("Parent task", null, TaskStatus.TODO);
        Task child = new Task("Child task", null, TaskStatus.DOING);

        child.setParent(parent);
        parent.getSubtasks().add(child);

        assertThat(parent.getParent()).isNull();
        assertThat(child.getParent()).isSameAs(parent);
        assertThat(parent.getSubtasks()).containsExactly(child);
    }

    @Test
    void responsibleCanBeAssignedToTask() {
        Responsible alice = new Responsible("Alice");
        alice.setId(3L);
        Task task = new Task("Review PR", null, TaskStatus.TODO);

        task.setResponsible(alice);

        assertThat(task.getResponsible()).isSameAs(alice);
        assertThat(task.getResponsible().getId()).isEqualTo(3L);
        assertThat(task.getResponsible().getName()).isEqualTo("Alice");
    }
}
