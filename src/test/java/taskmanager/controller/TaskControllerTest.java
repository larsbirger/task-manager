package taskmanager.controller;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import taskmanager.model.Responsible;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;
import taskmanager.repository.ResponsibleRepository;
import taskmanager.repository.TaskRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasProperty;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

@WebMvcTest(TaskController.class)
class TaskControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TaskRepository taskRepository;

    @MockitoBean
    private ResponsibleRepository responsibleRepository;

    @Test
    void listDefaultsToTodoFilterWhenNoStatusProvided() throws Exception {
        Task todoTask = new Task("Write tests", "Cover all layers", TaskStatus.TODO);
        todoTask.setId(1L);
        Responsible alice = new Responsible("Alice");
        alice.setId(10L);
        todoTask.setResponsible(alice);
        when(taskRepository.findByStatusOrderByIdAsc(TaskStatus.TODO)).thenReturn(List.of(todoTask));

        mockMvc.perform(get("/tasks"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(todoTask)))
                .andExpect(model().attribute("taskDepths", Map.of(1L, 0)))
                .andExpect(model().attribute("statuses", TaskStatus.values()))
                .andExpect(model().attribute("selectedStatus", TaskStatus.TODO))
                .andExpect(content().string(containsString("Write tests")))
                .andExpect(content().string(containsString("Cover all layers")))
                .andExpect(content().string(containsString("Alice")))
                .andExpect(content().string(containsString("/tasks?status=ALL")))
                .andExpect(content().string(containsString("/tasks?status=TODO")))
                .andExpect(content().string(containsString("/tasks?status=DOING")))
                .andExpect(content().string(containsString("/tasks?status=DONE")))
                .andExpect(content().string(containsString("action=\"/tasks/1/advance\"")))
                .andExpect(content().string(containsString("Mark Doing")))
                .andExpect(content().string(containsString("/tasks/new?parentId=1&amp;returnStatus=TODO")))
                .andExpect(content().string(containsString("/tasks/1/edit?returnStatus=TODO")))
                .andExpect(content().string(containsString("/tasks/new?returnStatus=TODO")))
                .andExpect(content().string(containsString("id=\"deleteTaskModal\"")))
                .andExpect(content().string(containsString("data-delete-url=\"/tasks/1/delete\"")));

        verify(taskRepository).findByStatusOrderByIdAsc(TaskStatus.TODO);
        verify(taskRepository, never()).findAllByOrderByIdAsc();
    }

    @Test
    void listReturnsAllTasksWhenStatusIsAll() throws Exception {
        Task first = new Task("Write tests", "Cover all layers", TaskStatus.DOING);
        first.setId(1L);
        Task second = new Task("Ship release", null, TaskStatus.DONE);
        second.setId(2L);
        List<Task> tasks = List.of(first, second);
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(tasks);

        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", tasks))
                .andExpect(model().attribute("taskDepths", Map.of(1L, 0, 2L, 0)))
                .andExpect(model().attribute("selectedStatus", nullValue()))
                .andExpect(content().string(containsString("Write tests")))
                .andExpect(content().string(containsString("Ship release")))
                .andExpect(content().string(containsString("Mark Done")))
                .andExpect(content().string(not(containsString("action=\"/tasks/2/advance\""))));

        verify(taskRepository).findAllByOrderByIdAsc();
    }

    @Test
    void listFiltersByStatusWhenQueryParamProvided() throws Exception {
        Task doingTask = new Task("In progress task", null, TaskStatus.DOING);
        doingTask.setId(4L);
        when(taskRepository.findByStatusOrderByIdAsc(TaskStatus.DOING)).thenReturn(List.of(doingTask));

        mockMvc.perform(get("/tasks").param("status", "DOING"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(doingTask)))
                .andExpect(model().attribute("selectedStatus", TaskStatus.DOING))
                .andExpect(content().string(containsString("In progress task")));

        verify(taskRepository).findByStatusOrderByIdAsc(TaskStatus.DOING);
        verify(taskRepository, never()).findAllByOrderByIdAsc();
    }

    @Test
    void listRendersStatusSpecificEmptyStateWhenFilterHasNoMatches() throws Exception {
        when(taskRepository.findByStatusOrderByIdAsc(TaskStatus.DONE)).thenReturn(List.of());

        mockMvc.perform(get("/tasks").param("status", "DONE"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of()))
                .andExpect(model().attribute("selectedStatus", TaskStatus.DONE))
                .andExpect(model().attribute("query", nullValue()))
                .andExpect(content().string(containsString("No DONE tasks.")));
    }

    @Test
    void listSearchesByTitleWithDefaultTodoStatusWhenStatusOmitted() throws Exception {
        Task match = new Task("Spring Boot task", null, TaskStatus.TODO);
        match.setId(9L);
        when(taskRepository.findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus.TODO, "spring"))
                .thenReturn(List.of(match));

        mockMvc.perform(get("/tasks").param("q", "  spring  "))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(match)))
                .andExpect(model().attribute("selectedStatus", TaskStatus.TODO))
                .andExpect(model().attribute("query", "spring"))
                .andExpect(content().string(containsString("Spring Boot task")))
                .andExpect(content().string(containsString("Clear")));

        verify(taskRepository).findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus.TODO, "spring");
    }

    @Test
    void listSearchesAllStatusesWhenStatusIsAll() throws Exception {
        Task match = new Task("Spring Boot task", null, TaskStatus.DONE);
        match.setId(9L);
        when(taskRepository.findByTitleContainingIgnoreCaseOrderByIdAsc("spring")).thenReturn(List.of(match));

        mockMvc.perform(get("/tasks").param("status", "ALL").param("q", "spring"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(match)))
                .andExpect(model().attribute("selectedStatus", nullValue()))
                .andExpect(model().attribute("query", "spring"));

        verify(taskRepository).findByTitleContainingIgnoreCaseOrderByIdAsc("spring");
    }

    @Test
    void listCombinesStatusFilterAndTitleSearch() throws Exception {
        Task match = new Task("Spring Boot task", null, TaskStatus.DOING);
        match.setId(10L);
        when(taskRepository.findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus.DOING, "spring"))
                .thenReturn(List.of(match));

        mockMvc.perform(get("/tasks").param("status", "DOING").param("q", "spring"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(match)))
                .andExpect(model().attribute("selectedStatus", TaskStatus.DOING))
                .andExpect(model().attribute("query", "spring"))
                .andExpect(content().string(containsString("Spring Boot task")));

        verify(taskRepository).findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(TaskStatus.DOING, "spring");
    }

    @Test
    void listTreatsBlankSearchQueryAsNoSearchTerm() throws Exception {
        when(taskRepository.findByStatusOrderByIdAsc(TaskStatus.TODO)).thenReturn(List.of());

        mockMvc.perform(get("/tasks").param("q", "   "))
                .andExpect(status().isOk())
                .andExpect(model().attribute("selectedStatus", TaskStatus.TODO))
                .andExpect(model().attribute("query", nullValue()));

        verify(taskRepository).findByStatusOrderByIdAsc(TaskStatus.TODO);
    }

    @Test
    void listOrdersSubtasksUnderTheirParentWithDepths() throws Exception {
        Task parent = new Task("Parent", null, TaskStatus.TODO);
        parent.setId(1L);
        Task secondRoot = new Task("Second root", null, TaskStatus.TODO);
        secondRoot.setId(2L);
        Task child = new Task("Child", null, TaskStatus.DOING);
        child.setId(3L);
        child.setParent(parent);
        Task grandchild = new Task("Grandchild", null, TaskStatus.DONE);
        grandchild.setId(4L);
        grandchild.setParent(child);

        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of(parent, secondRoot, child, grandchild));

        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of(parent, child, grandchild, secondRoot)))
                .andExpect(model().attribute("taskDepths", Map.of(1L, 0, 3L, 1, 4L, 2, 2L, 0)));
    }

    @Test
    void listRendersEmptyStateWhenNoTasksExist() throws Exception {
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of());

        mockMvc.perform(get("/tasks").param("status", "ALL"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/list"))
                .andExpect(model().attribute("tasks", List.of()))
                .andExpect(content().string(containsString("No tasks yet.")));
    }

    @Test
    void newFormReturnsFormViewWithEmptyTaskAndStatuses() throws Exception {
        Task existing = new Task("Existing parent", null, TaskStatus.TODO);
        existing.setId(1L);
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of(existing));

        mockMvc.perform(get("/tasks/new"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/form"))
                .andExpect(model().attribute("task", hasProperty("id", nullValue())))
                .andExpect(model().attribute("statuses", TaskStatus.values()))
                .andExpect(model().attribute("parentOptions", List.of(existing)))
                .andExpect(model().attribute("selectedParentId", nullValue()))
                .andExpect(content().string(containsString("New Task")))
                .andExpect(content().string(containsString("autofocus")))
                .andExpect(content().string(containsString("Existing parent")))
                .andExpect(content().string(not(containsString("id=\"deleteTaskModal\""))));
    }

    @Test
    void newFormPreselectsParentWhenParentIdProvided() throws Exception {
        Task parent = new Task("Parent task", null, TaskStatus.TODO);
        parent.setId(3L);
        when(taskRepository.findById(3L)).thenReturn(Optional.of(parent));
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of(parent));

        mockMvc.perform(get("/tasks/new").param("parentId", "3"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/form"))
                .andExpect(model().attribute("selectedParentId", 3L))
                .andExpect(model().attribute("parentOptions", List.of(parent)));
    }

    @Test
    void createWithParentIdLinksTaskToParent() throws Exception {
        Task parent = new Task("Parent", null, TaskStatus.TODO);
        parent.setId(10L);
        when(taskRepository.findById(10L)).thenReturn(Optional.of(parent));

        mockMvc.perform(post("/tasks")
                        .param("title", "Subtask")
                        .param("status", "TODO")
                        .param("parentId", "10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());

        Task saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("Subtask");
        assertThat(saved.getParent()).isSameAs(parent);
    }

    @Test
    void createWithUnknownParentIdThrows() {
        when(taskRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mockMvc.perform(post("/tasks")
                        .param("title", "Orphan")
                        .param("parentId", "999")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Parent task not found: 999");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void createSavesTaskAndRedirectsToList() throws Exception {
        mockMvc.perform(post("/tasks")
                        .param("title", "Implement feature")
                        .param("description", "Add unit tests")
                        .param("status", "DOING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());

        Task saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("Implement feature");
        assertThat(saved.getDescription()).isEqualTo("Add unit tests");
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.DOING);
    }

    @Test
    void createNormalizesBlankDescriptionToNull() throws Exception {
        mockMvc.perform(post("/tasks")
                        .param("title", "No description task")
                        .param("description", "   ")
                        .param("status", "TODO"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());

        Task saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("No description task");
        assertThat(saved.getDescription()).isNull();
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void createDefaultsStatusToTodoWhenOmitted() throws Exception {
        mockMvc.perform(post("/tasks")
                        .param("title", "Task without explicit status"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());

        Task saved = captor.getValue();
        assertThat(saved.getTitle()).isEqualTo("Task without explicit status");
        assertThat(saved.getDescription()).isNull();
        assertThat(saved.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void editFormReturnsPopulatedFormViewWhenTaskExists() throws Exception {
        Task existing = new Task("Existing title", "Existing description", TaskStatus.DOING);
        existing.setId(5L);
        Task child = new Task("Child of existing", null, TaskStatus.TODO);
        child.setId(6L);
        child.setParent(existing);
        Task unrelated = new Task("Unrelated task", null, TaskStatus.TODO);
        unrelated.setId(7L);

        when(taskRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of(existing, child, unrelated));

        mockMvc.perform(get("/tasks/5/edit"))
                .andExpect(status().isOk())
                .andExpect(view().name("tasks/form"))
                .andExpect(model().attribute("task", existing))
                .andExpect(model().attribute("statuses", TaskStatus.values()))
                .andExpect(model().attribute("parentOptions", List.of(unrelated)))
                .andExpect(model().attribute("selectedParentId", nullValue()))
                .andExpect(content().string(containsString("Edit Task")))
                .andExpect(content().string(containsString("Existing title")))
                .andExpect(content().string(containsString("id=\"deleteTaskModal\"")))
                .andExpect(content().string(containsString("action=\"/tasks/5/delete\"")));
    }

    @Test
    void editFormThrowsWhenTaskNotFound() {
        when(taskRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mockMvc.perform(get("/tasks/99/edit")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Task not found: 99");
    }

    @Test
    void updateModifiesExistingTaskAndRedirectsToList() throws Exception {
        Task existing = new Task("Old title", "Old description", TaskStatus.TODO);
        existing.setId(7L);
        when(taskRepository.findById(7L)).thenReturn(Optional.of(existing));

        mockMvc.perform(post("/tasks/7")
                        .param("title", "Updated title")
                        .param("description", "Updated description")
                        .param("status", "DONE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        verify(taskRepository).save(existing);
        assertThat(existing.getTitle()).isEqualTo("Updated title");
        assertThat(existing.getDescription()).isEqualTo("Updated description");
        assertThat(existing.getStatus()).isEqualTo(TaskStatus.DONE);
    }

    @Test
    void updateNormalizesBlankDescriptionToNullAndDefaultsNullStatusToTodo() throws Exception {
        Task existing = new Task("Old title", "Old description", TaskStatus.DONE);
        existing.setId(8L);
        when(taskRepository.findById(8L)).thenReturn(Optional.of(existing));

        mockMvc.perform(post("/tasks/8")
                        .param("title", "Updated title")
                        .param("description", "   "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        verify(taskRepository).save(existing);
        assertThat(existing.getTitle()).isEqualTo("Updated title");
        assertThat(existing.getDescription()).isNull();
        assertThat(existing.getStatus()).isEqualTo(TaskStatus.TODO);
    }

    @Test
    void updateThrowsAndDoesNotSaveWhenTaskNotFound() {
        when(taskRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mockMvc.perform(post("/tasks/404")
                        .param("title", "Missing")
                        .param("status", "TODO")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Task not found: 404");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void updateCanAssignAndClearParentTask() throws Exception {
        Task parent = new Task("Parent", null, TaskStatus.TODO);
        parent.setId(1L);
        Task task = new Task("Child", null, TaskStatus.TODO);
        task.setId(2L);
        when(taskRepository.findById(2L)).thenReturn(Optional.of(task));
        when(taskRepository.findById(1L)).thenReturn(Optional.of(parent));

        mockMvc.perform(post("/tasks/2")
                        .param("title", "Child")
                        .param("status", "DOING")
                        .param("parentId", "1"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(task.getParent()).isSameAs(parent);

        mockMvc.perform(post("/tasks/2")
                        .param("title", "Child")
                        .param("status", "DONE")
                        .param("parentId", ""))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(task.getParent()).isNull();
    }

    @Test
    void updateRejectsSelfOrDescendantAsParent() {
        Task root = new Task("Root", null, TaskStatus.TODO);
        root.setId(1L);
        Task child = new Task("Child", null, TaskStatus.TODO);
        child.setId(2L);
        child.setParent(root);

        when(taskRepository.findById(1L)).thenReturn(Optional.of(root));
        when(taskRepository.findById(2L)).thenReturn(Optional.of(child));

        assertThatThrownBy(() -> mockMvc.perform(post("/tasks/1")
                        .param("title", "Root")
                        .param("status", "TODO")
                        .param("parentId", "1")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be a subtask of itself");

        assertThatThrownBy(() -> mockMvc.perform(post("/tasks/1")
                        .param("title", "Root")
                        .param("status", "TODO")
                        .param("parentId", "2")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be a subtask of itself");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void advanceStatusMovesTodoToDoing() throws Exception {
        Task task = new Task("Todo task", null, TaskStatus.TODO);
        task.setId(10L);
        when(taskRepository.findById(10L)).thenReturn(Optional.of(task));

        mockMvc.perform(post("/tasks/10/advance"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DOING);
        verify(taskRepository).save(task);
    }

    @Test
    void advanceStatusMovesDoingToDone() throws Exception {
        Task task = new Task("Doing task", null, TaskStatus.DOING);
        task.setId(11L);
        when(taskRepository.findById(11L)).thenReturn(Optional.of(task));

        mockMvc.perform(post("/tasks/11/advance"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        verify(taskRepository).save(task);
    }

    @Test
    void advanceStatusKeepsDoneUnchanged() throws Exception {
        Task task = new Task("Done task", null, TaskStatus.DONE);
        task.setId(12L);
        when(taskRepository.findById(12L)).thenReturn(Optional.of(task));

        mockMvc.perform(post("/tasks/12/advance"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        assertThat(task.getStatus()).isEqualTo(TaskStatus.DONE);
        verify(taskRepository, never()).save(any());
    }

    @Test
    void advanceStatusThrowsWhenTaskNotFound() {
        when(taskRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> mockMvc.perform(post("/tasks/404/advance")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Task not found: 404");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void createWithExistingResponsibleAssignsResponsible() throws Exception {
        Responsible bob = new Responsible("Bob");
        bob.setId(7L);
        when(responsibleRepository.findById(7L)).thenReturn(Optional.of(bob));

        mockMvc.perform(post("/tasks")
                        .param("title", "Assigned task")
                        .param("status", "TODO")
                        .param("responsibleId", "7"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        assertThat(captor.getValue().getResponsible()).isSameAs(bob);
    }

    @Test
    void createWithNewResponsibleSavesNewPersonAndAssigns() throws Exception {
        Responsible created = new Responsible("Dana");
        created.setId(15L);
        when(responsibleRepository.findByNameIgnoreCase("Dana")).thenReturn(Optional.empty());
        when(responsibleRepository.save(any(Responsible.class))).thenReturn(created);

        mockMvc.perform(post("/tasks")
                        .param("title", "New owner task")
                        .param("status", "TODO")
                        .param("responsibleId", "__new__")
                        .param("newResponsibleName", "  Dana  "))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        ArgumentCaptor<Responsible> personCaptor = ArgumentCaptor.forClass(Responsible.class);
        verify(responsibleRepository).save(personCaptor.capture());
        assertThat(personCaptor.getValue().getName()).isEqualTo("Dana");

        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(taskCaptor.capture());
        assertThat(taskCaptor.getValue().getResponsible()).isSameAs(created);
    }

    @Test
    void createWithNewResponsibleReusesExistingPersonCaseInsensitively() throws Exception {
        Responsible existing = new Responsible("Alice");
        existing.setId(2L);
        when(responsibleRepository.findByNameIgnoreCase("alice")).thenReturn(Optional.of(existing));

        mockMvc.perform(post("/tasks")
                        .param("title", "Reuse owner")
                        .param("status", "TODO")
                        .param("responsibleId", "__new__")
                        .param("newResponsibleName", "alice"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        verify(responsibleRepository, never()).save(any());
        ArgumentCaptor<Task> taskCaptor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(taskCaptor.capture());
        assertThat(taskCaptor.getValue().getResponsible()).isSameAs(existing);
    }

    @Test
    void createWithNewResponsibleOptionAndBlankNameThrows() {
        assertThatThrownBy(() -> mockMvc.perform(post("/tasks")
                        .param("title", "Invalid owner")
                        .param("status", "TODO")
                        .param("responsibleId", "__new__")
                        .param("newResponsibleName", "   ")))
                .rootCause()
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("New responsible name must not be blank");

        verify(taskRepository, never()).save(any());
    }

    @Test
    void deleteRemovesTaskByIdAndRedirectsToList() throws Exception {
        mockMvc.perform(post("/tasks/12/delete"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks"));

        verify(taskRepository).deleteById(12L);
    }

    @Test
    void actionsPreserveReturnStatusAndQueryOnRedirect() throws Exception {
        Task task = new Task("Active task", null, TaskStatus.DOING);
        task.setId(20L);
        when(taskRepository.findById(20L)).thenReturn(Optional.of(task));

        mockMvc.perform(post("/tasks")
                        .param("title", "New task")
                        .param("status", "DOING")
                        .param("returnStatus", "DOING")
                        .param("returnQuery", "active"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=DOING&q=active"));

        mockMvc.perform(post("/tasks/20")
                        .param("title", "Updated task")
                        .param("status", "DOING")
                        .param("returnStatus", "ALL"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=ALL"));

        mockMvc.perform(post("/tasks/20/advance")
                        .param("returnStatus", "DOING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=DOING"));

        mockMvc.perform(post("/tasks/20/delete")
                        .param("returnStatus", "DONE")
                        .param("returnQuery", "release"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/tasks?status=DONE&q=release"));
    }

    @Test
    void formCancelLinkAndHiddenInputsPreserveReturnStatus() throws Exception {
        Task existing = new Task("Existing", null, TaskStatus.DOING);
        existing.setId(30L);
        when(taskRepository.findById(30L)).thenReturn(Optional.of(existing));
        when(taskRepository.findAllByOrderByIdAsc()).thenReturn(List.of(existing));

        mockMvc.perform(get("/tasks/30/edit")
                        .param("returnStatus", "DOING")
                        .param("returnQuery", "bug"))
                .andExpect(status().isOk())
                .andExpect(model().attribute("returnStatus", "DOING"))
                .andExpect(model().attribute("returnQuery", "bug"))
                .andExpect(content().string(containsString("href=\"/tasks?status=DOING&amp;q=bug\"")))
                .andExpect(content().string(containsString("name=\"returnStatus\" value=\"DOING\"")))
                .andExpect(content().string(containsString("name=\"returnQuery\" value=\"bug\"")));
    }
}
