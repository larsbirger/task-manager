package taskmanager.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;
import taskmanager.model.Responsible;
import taskmanager.model.Task;
import taskmanager.model.TaskStatus;
import taskmanager.repository.ResponsibleRepository;
import taskmanager.repository.TaskRepository;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Controller
@RequestMapping("/tasks")
public class TaskController {

    static final String NEW_RESPONSIBLE_OPTION = "__new__";

    private final TaskRepository taskRepository;
    private final ResponsibleRepository responsibleRepository;

    public TaskController(TaskRepository taskRepository, ResponsibleRepository responsibleRepository) {
        this.taskRepository = taskRepository;
        this.responsibleRepository = responsibleRepository;
    }

    @GetMapping
    public String list(@RequestParam(required = false) String status,
                       @RequestParam(required = false) String q,
                       Model model) {
        TaskStatus selectedStatus = resolveStatusFilter(status);
        String searchQuery = (q != null && !q.isBlank()) ? q.trim() : null;

        List<Task> matchingTasks;
        if (selectedStatus != null && searchQuery != null) {
            matchingTasks = taskRepository.findByStatusAndTitleContainingIgnoreCaseOrderByIdAsc(selectedStatus, searchQuery);
        } else if (selectedStatus != null) {
            matchingTasks = taskRepository.findByStatusOrderByIdAsc(selectedStatus);
        } else if (searchQuery != null) {
            matchingTasks = taskRepository.findByTitleContainingIgnoreCaseOrderByIdAsc(searchQuery);
        } else {
            matchingTasks = taskRepository.findAllByOrderByIdAsc();
        }
        List<Task> orderedTasks = new ArrayList<>();
        Map<Long, Integer> taskDepths = new HashMap<>();

        Map<Long, List<Task>> childrenByParentId = groupByParentId(matchingTasks);
        Set<Long> visited = new HashSet<>();

        for (Task root : childrenByParentId.getOrDefault(null, List.of())) {
            appendHierarchy(root, 0, childrenByParentId, orderedTasks, taskDepths, visited);
        }
        for (Task task : matchingTasks) {
            if (!visited.contains(task.getId())) {
                appendHierarchy(task, 0, childrenByParentId, orderedTasks, taskDepths, visited);
            }
        }

        model.addAttribute("tasks", orderedTasks);
        model.addAttribute("taskDepths", taskDepths);
        model.addAttribute("statuses", TaskStatus.values());
        model.addAttribute("selectedStatus", selectedStatus);
        model.addAttribute("currentStatusParam", selectedStatus != null ? selectedStatus.name() : "ALL");
        model.addAttribute("query", searchQuery);
        return "tasks/list";
    }

    @GetMapping("/new")
    public String newForm(@RequestParam(required = false) Long parentId,
                          @RequestParam(required = false) String returnStatus,
                          @RequestParam(required = false) String returnQuery,
                          Model model) {
        if (parentId != null) {
            taskRepository.findById(parentId)
                    .orElseThrow(() -> new IllegalArgumentException("Parent task not found: " + parentId));
        }
        model.addAttribute("task", new Task());
        model.addAttribute("statuses", TaskStatus.values());
        model.addAttribute("parentOptions", taskRepository.findAllByOrderByIdAsc());
        model.addAttribute("selectedParentId", parentId);
        model.addAttribute("responsibles", responsibleRepository.findAllByOrderByNameAsc());
        model.addAttribute("selectedResponsibleId", null);
        model.addAttribute("returnStatus", normalizeReturnStatus(returnStatus));
        model.addAttribute("returnQuery", normalizeQuery(returnQuery));
        return "tasks/form";
    }

    @PostMapping
    public String create(@ModelAttribute Task task,
                         @RequestParam(required = false) Long parentId,
                         @RequestParam(required = false) String responsibleId,
                         @RequestParam(required = false) String newResponsibleName,
                         @RequestParam(required = false) String returnStatus,
                         @RequestParam(required = false) String returnQuery) {
        if (task.getDescription() != null && task.getDescription().isBlank()) {
            task.setDescription(null);
        }
        if (parentId != null) {
            Task parent = taskRepository.findById(parentId)
                    .orElseThrow(() -> new IllegalArgumentException("Parent task not found: " + parentId));
            task.setParent(parent);
        }
        task.setResponsible(resolveResponsible(responsibleId, newResponsibleName));
        taskRepository.save(task);
        return buildTasksRedirect(returnStatus, returnQuery);
    }

    @GetMapping("/{id}/edit")
    public String editForm(@PathVariable Long id,
                           @RequestParam(required = false) String returnStatus,
                           @RequestParam(required = false) String returnQuery,
                           Model model) {
        Task task = taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + id));

        List<Task> allTasks = taskRepository.findAllByOrderByIdAsc();
        Set<Long> excludedIds = collectSelfAndDescendantIds(id, groupByParentId(allTasks));
        List<Task> parentOptions = allTasks.stream()
                .filter(candidate -> !excludedIds.contains(candidate.getId()))
                .toList();

        model.addAttribute("task", task);
        model.addAttribute("statuses", TaskStatus.values());
        model.addAttribute("parentOptions", parentOptions);
        model.addAttribute("selectedParentId", task.getParent() != null ? task.getParent().getId() : null);
        model.addAttribute("responsibles", responsibleRepository.findAllByOrderByNameAsc());
        model.addAttribute("selectedResponsibleId", task.getResponsible() != null ? task.getResponsible().getId() : null);
        model.addAttribute("returnStatus", normalizeReturnStatus(returnStatus));
        model.addAttribute("returnQuery", normalizeQuery(returnQuery));
        return "tasks/form";
    }

    @PostMapping("/{id}")
    public String update(@PathVariable Long id,
                         @ModelAttribute Task formTask,
                         @RequestParam(required = false) Long parentId,
                         @RequestParam(required = false) String responsibleId,
                         @RequestParam(required = false) String newResponsibleName,
                         @RequestParam(required = false) String returnStatus,
                         @RequestParam(required = false) String returnQuery) {
        Task task = taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + id));

        task.setTitle(formTask.getTitle());

        String desc = formTask.getDescription();
        task.setDescription((desc == null || desc.isBlank()) ? null : desc);

        task.setStatus(formTask.getStatus());

        if (parentId == null) {
            task.setParent(null);
        } else {
            if (id.equals(parentId)) {
                throw new IllegalArgumentException("A task cannot be a subtask of itself or its own descendant");
            }
            Task parent = taskRepository.findById(parentId)
                    .orElseThrow(() -> new IllegalArgumentException("Parent task not found: " + parentId));
            if (createsCycle(id, parent)) {
                throw new IllegalArgumentException("A task cannot be a subtask of itself or its own descendant");
            }
            task.setParent(parent);
        }

        task.setResponsible(resolveResponsible(responsibleId, newResponsibleName));

        taskRepository.save(task);
        return buildTasksRedirect(returnStatus, returnQuery);
    }

    @PostMapping("/{id}/advance")
    public String advanceStatus(@PathVariable Long id,
                                @RequestParam(required = false) String returnStatus,
                                @RequestParam(required = false) String returnQuery) {
        Task task = taskRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Task not found: " + id));

        if (task.getStatus() == TaskStatus.TODO) {
            task.setStatus(TaskStatus.DOING);
            taskRepository.save(task);
        } else if (task.getStatus() == TaskStatus.DOING) {
            task.setStatus(TaskStatus.DONE);
            taskRepository.save(task);
        }

        return buildTasksRedirect(returnStatus, returnQuery);
    }

    @PostMapping("/{id}/delete")
    public String delete(@PathVariable Long id,
                         @RequestParam(required = false) String returnStatus,
                         @RequestParam(required = false) String returnQuery) {
        taskRepository.deleteById(id);
        return buildTasksRedirect(returnStatus, returnQuery);
    }

    private TaskStatus resolveStatusFilter(String status) {
        if (status == null || status.isBlank()) {
            return TaskStatus.TODO;
        }
        if ("ALL".equalsIgnoreCase(status.trim())) {
            return null;
        }
        return TaskStatus.valueOf(status.trim().toUpperCase());
    }

    private String normalizeReturnStatus(String returnStatus) {
        if (returnStatus == null || returnStatus.isBlank()) {
            return null;
        }
        String normalized = returnStatus.trim().toUpperCase();
        if ("ALL".equals(normalized)) {
            return "ALL";
        }
        return TaskStatus.valueOf(normalized).name();
    }

    private String normalizeQuery(String query) {
        return (query != null && !query.isBlank()) ? query.trim() : null;
    }

    private String buildTasksRedirect(String returnStatus, String returnQuery) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromPath("/tasks");
        String normalizedStatus = normalizeReturnStatus(returnStatus);
        String normalizedQuery = normalizeQuery(returnQuery);
        if (normalizedStatus != null) {
            builder.queryParam("status", normalizedStatus);
        }
        if (normalizedQuery != null) {
            builder.queryParam("q", normalizedQuery);
        }
        return "redirect:" + builder.build().encode().toUriString();
    }

    private Responsible resolveResponsible(String responsibleId, String newResponsibleName) {
        String trimmedNewName = (newResponsibleName != null && !newResponsibleName.isBlank())
                ? newResponsibleName.trim()
                : null;

        if (NEW_RESPONSIBLE_OPTION.equals(responsibleId)) {
            if (trimmedNewName == null) {
                throw new IllegalArgumentException("New responsible name must not be blank");
            }
            return findOrCreateResponsible(trimmedNewName);
        }

        if (responsibleId == null || responsibleId.isBlank()) {
            return trimmedNewName != null ? findOrCreateResponsible(trimmedNewName) : null;
        }

        Long id = Long.valueOf(responsibleId);
        return responsibleRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Responsible not found: " + id));
    }

    private Responsible findOrCreateResponsible(String name) {
        return responsibleRepository.findByNameIgnoreCase(name)
                .orElseGet(() -> responsibleRepository.save(new Responsible(name)));
    }

    private Map<Long, List<Task>> groupByParentId(List<Task> tasks) {
        Map<Long, List<Task>> grouped = new LinkedHashMap<>();
        for (Task task : tasks) {
            Long parentId = task.getParent() != null ? task.getParent().getId() : null;
            grouped.computeIfAbsent(parentId, ignored -> new ArrayList<>()).add(task);
        }
        return grouped;
    }

    private void appendHierarchy(Task task,
                                 int depth,
                                 Map<Long, List<Task>> childrenByParentId,
                                 List<Task> orderedTasks,
                                 Map<Long, Integer> taskDepths,
                                 Set<Long> visited) {
        if (!visited.add(task.getId())) {
            return;
        }
        orderedTasks.add(task);
        taskDepths.put(task.getId(), depth);
        for (Task child : childrenByParentId.getOrDefault(task.getId(), List.of())) {
            appendHierarchy(child, depth + 1, childrenByParentId, orderedTasks, taskDepths, visited);
        }
    }

    private Set<Long> collectSelfAndDescendantIds(Long rootId, Map<Long, List<Task>> childrenByParentId) {
        Set<Long> excluded = new HashSet<>();
        Deque<Long> stack = new ArrayDeque<>();
        stack.push(rootId);
        while (!stack.isEmpty()) {
            Long currentId = stack.pop();
            if (excluded.add(currentId)) {
                for (Task child : childrenByParentId.getOrDefault(currentId, List.of())) {
                    if (child.getId() != null) {
                        stack.push(child.getId());
                    }
                }
            }
        }
        return excluded;
    }

    private boolean createsCycle(Long taskId, Task candidateParent) {
        Set<Long> seen = new HashSet<>();
        Task cursor = candidateParent;
        while (cursor != null) {
            Long cursorId = cursor.getId();
            if (taskId.equals(cursorId)) {
                return true;
            }
            if (cursorId != null && !seen.add(cursorId)) {
                return true;
            }
            cursor = cursor.getParent();
        }
        return false;
    }
}
