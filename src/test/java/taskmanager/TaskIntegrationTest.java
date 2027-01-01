package taskmanager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import taskmanager.model.Responsible;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;
import taskmanager.repository.ResponsibleRepository;
import taskmanager.repository.TaskRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class TaskIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private ResponsibleRepository responsibleRepository;

    @BeforeEach
    void setUp() {
        taskRepository.deleteAll();
        responsibleRepository.deleteAll();
    }

    @Test
    void createEditAndDeleteTaskEndToEnd() throws Exception {
        // Create
        mockMvc.perform(post("/tasks")
                        .param("title", "Integration task")
                        .param("description", "Created via MockMvc")
                        .param("status", "TODO"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        List<Task> tasks = taskRepository.findAllByOrderByIdAsc();
        assertThat(tasks).hasSize(1);
        Task created = tasks.getFirst();
        assertThat(created.getTitle()).isEqualTo("Integration task");
        assertThat(created.getDescription()).isEqualTo("Created via MockMvc");
        assertThat(created.getStatus()).isEqualTo(TaskStatus.TODO);

        // Verify list renders created task
        mockMvc.perform(get("/tasks"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Integration task")))
                .andExpect(content().string(containsString("Created via MockMvc")));

        // Load edit form
        mockMvc.perform(get("/tasks/{id}/edit", created.getId()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Integration task")))
                .andExpect(content().string(containsString("Created via MockMvc")));

        // Update
        mockMvc.perform(post("/tasks/{id}", created.getId())
                        .param("title", "Updated integration task")
                        .param("description", "   ")
                        .param("status", "DONE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        Task updated = taskRepository.findById(created.getId()).orElseThrow();
        assertThat(updated.getTitle()).isEqualTo("Updated integration task");
        assertThat(updated.getDescription()).isNull();
        assertThat(updated.getStatus()).isEqualTo(TaskStatus.DONE);

        // Verify list renders updated task under DONE filter
        mockMvc.perform(get("/tasks").param("status", "DONE"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Updated integration task")))
                .andExpect(content().string(containsString("DONE")));

        // Delete
        mockMvc.perform(post("/tasks/{id}/delete", created.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(taskRepository.findAll()).isEmpty();

        // Verify list renders empty state
        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No tasks yet.")));
    }

    @Test
    void createSubtaskAndCascadeDeleteWithParent() throws Exception {
        mockMvc.perform(post("/tasks")
                        .param("title", "Parent task")
                        .param("status", "TODO"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        Task parent = taskRepository.findAllByOrderByIdAsc().getFirst();

        mockMvc.perform(post("/tasks")
                        .param("title", "Child subtask")
                        .param("status", "DOING")
                        .param("parentId", String.valueOf(parent.getId())))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        List<Task> subtasks = taskRepository.findByParentIdOrderByIdAsc(parent.getId());
        assertThat(subtasks).hasSize(1);
        assertThat(subtasks.getFirst().getTitle()).isEqualTo("Child subtask");

        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Parent task")))
                .andExpect(content().string(containsString("Child subtask")));

        mockMvc.perform(post("/tasks/{id}/delete", parent.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(taskRepository.findAll()).isEmpty();
    }

    @Test
    void advanceStatusEndToEndFromTodoToDoingToDone() throws Exception {
        Task task = taskRepository.saveAndFlush(new Task("Advance me", null, TaskStatus.TODO));

        mockMvc.perform(get("/tasks"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mark Doing")));

        mockMvc.perform(post("/tasks/{id}/advance", task.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(taskRepository.findById(task.getId()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.DOING);

        mockMvc.perform(get("/tasks").param("status", "DOING"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Mark Done")));

        mockMvc.perform(post("/tasks/{id}/advance", task.getId()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(taskRepository.findById(task.getId()).orElseThrow().getStatus())
                .isEqualTo(TaskStatus.DONE);
    }

    @Test
    void filterTasksByStatusEndToEnd() throws Exception {
        taskRepository.save(new Task("Todo alpha", null, TaskStatus.TODO));
        taskRepository.save(new Task("Doing beta", null, TaskStatus.DOING));
        taskRepository.save(new Task("Done gamma", null, TaskStatus.DONE));
        taskRepository.flush();

        // Default /tasks filters to TODO
        mockMvc.perform(get("/tasks"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Todo alpha")))
                .andExpect(content().string(not(containsString("Doing beta"))))
                .andExpect(content().string(not(containsString("Done gamma"))));

        mockMvc.perform(get("/tasks").param("status", "DOING"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Doing beta")))
                .andExpect(content().string(not(containsString("Todo alpha"))))
                .andExpect(content().string(not(containsString("Done gamma"))));

        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Todo alpha")))
                .andExpect(content().string(containsString("Doing beta")))
                .andExpect(content().string(containsString("Done gamma")));
    }

    @Test
    void searchTasksByTitleAndStatusEndToEnd() throws Exception {
        taskRepository.save(new Task("Build Docker image", null, TaskStatus.TODO));
        taskRepository.save(new Task("Build Podman pod", null, TaskStatus.DOING));
        taskRepository.save(new Task("Write docs", null, TaskStatus.DOING));
        taskRepository.flush();

        // Default status is TODO
        mockMvc.perform(get("/tasks").param("q", "build"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Build Docker image")))
                .andExpect(content().string(not(containsString("Build Podman pod"))))
                .andExpect(content().string(not(containsString("Write docs"))));

        mockMvc.perform(get("/tasks").param("status", "ALL").param("q", "build"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Build Docker image")))
                .andExpect(content().string(containsString("Build Podman pod")))
                .andExpect(content().string(not(containsString("Write docs"))));

        mockMvc.perform(get("/tasks").param("status", "DOING").param("q", "BUILD"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Build Podman pod")))
                .andExpect(content().string(not(containsString("Build Docker image"))))
                .andExpect(content().string(not(containsString("Write docs"))));

        mockMvc.perform(get("/tasks").param("q", "nonexistent"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("No TODO tasks matching")));
    }

    @Test
    void createAndAssignNewResponsibleEndToEnd() throws Exception {
        mockMvc.perform(post("/tasks")
                        .param("title", "Design schema")
                        .param("status", "TODO")
                        .param("responsibleId", "__new__")
                        .param("newResponsibleName", "Alice"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        List<Responsible> people = responsibleRepository.findAllByOrderByNameAsc();
        assertThat(people).extracting(Responsible::getName).containsExactly("Alice");

        Task first = taskRepository.findAllByOrderByIdAsc().getFirst();
        assertThat(first.getResponsible()).isNotNull();
        assertThat(first.getResponsible().getName()).isEqualTo("Alice");

        mockMvc.perform(get("/tasks"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Design schema")))
                .andExpect(content().string(containsString("Alice")));

        // Selecting "alice" as new again reuses existing DB row without duplicating
        mockMvc.perform(post("/tasks")
                        .param("title", "Second task")
                        .param("status", "DOING")
                        .param("responsibleId", "__new__")
                        .param("newResponsibleName", "alice"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(responsibleRepository.findAll()).hasSize(1);

        // Clearing responsible on edit leaves the responsible record in DB and unassigns the task
        mockMvc.perform(post("/tasks/{id}", first.getId())
                        .param("title", "Design schema")
                        .param("status", "DONE")
                        .param("responsibleId", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(taskRepository.findById(first.getId()).orElseThrow().getResponsible()).isNull();
        assertThat(responsibleRepository.findAll()).hasSize(1);
    }

    @Test
    void buttonsPreserveSelectedStatusFilterAcrossActions() throws Exception {
        Task doingTask = taskRepository.saveAndFlush(new Task("Working on it", null, TaskStatus.DOING));

        mockMvc.perform(get("/tasks").param("status", "DOING"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("href=\"/tasks/new?returnStatus=DOING\"")))
                .andExpect(content().string(containsString("href=\"/tasks/" + doingTask.getId() + "/edit?returnStatus=DOING\"")))
                .andExpect(content().string(containsString("name=\"returnStatus\" value=\"DOING\"")));

        mockMvc.perform(post("/tasks/{id}/advance", doingTask.getId())
                        .param("returnStatus", "DOING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=DOING"));

        mockMvc.perform(post("/tasks/{id}/delete", doingTask.getId())
                        .param("returnStatus", "ALL"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=ALL"));
    }

    @Test
    void rootRedirectsToTasks() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));
    }
}
