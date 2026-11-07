package com.retailos.backend;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TaskService {
    private final TaskRepository repository;
    private final AppUserRepository users;
    private final CurrentActor actor;
    private final AuditService audit;

    public TaskService(TaskRepository repository, AppUserRepository users, CurrentActor actor, AuditService audit) {
        this.repository = repository; this.users = users; this.actor = actor; this.audit = audit;
    }

    private TaskResponse toTaskResponse(TaskEntity task) {
        return new TaskResponse(task.getId(), task.getTitle(), task.getStatus(), task.getCreatedAt(),
                task.getDueDate(), task.getPriority(), task.getAssigneeId());
    }

    private boolean canRead(TaskEntity task) {
        if (actor.isManager()) return true;
        Long userId = actor.id();
        return userId != null && Objects.equals(userId, task.getAssigneeId());
    }

    private void requireManager() {
        if (!actor.isManager()) throw new AccessDeniedException("Manager permission required");
    }

    private void validateAssignee(Long id) {
        if (id == null) return;
        AppUserEntity user = users.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Assignee not found"));
        if (user.getRole() != UserRole.EMPLOYEE)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Assign tasks to an employee account");
    }

    Specification<TaskEntity> visible(TaskStatus status, TaskPriority priority, Long assigneeId, LocalDate before) {
        boolean manager = actor.isManager();
        Long currentId = manager ? null : actor.id();
        return (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (!manager) {
                if (currentId == null) return cb.disjunction();
                predicates.add(cb.equal(root.get("assigneeId"), currentId));
            }
            if (status != null) predicates.add(cb.equal(root.get("status"), status));
            if (priority != null) predicates.add(cb.equal(root.get("priority"), priority));
            if (assigneeId != null) predicates.add(cb.equal(root.get("assigneeId"), assigneeId));
            if (before != null) {
                predicates.add(cb.lessThan(root.get("dueDate"), before));
                predicates.add(cb.notEqual(root.get("status"), TaskStatus.DONE));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }

    public List<TaskResponse> getTasks() { return findTasks(null, null, null); }
    public List<TaskResponse> findTasksByStatus(TaskStatus status) { return findTasks(status, null, null); }
    public List<TaskResponse> findTasks(TaskStatus status, TaskPriority priority, Long assigneeId) {
        return repository.findAll(visible(status, priority, assigneeId, null), Sort.by("id"))
                .stream().map(this::toTaskResponse).toList();
    }
    public PageResponse<TaskResponse> page(TaskStatus status, TaskPriority priority, Long assigneeId, int page, int size) {
        Paging.validate(page, size);
        return PageResponse.from(repository.findAll(visible(status, priority, assigneeId, null),
                PageRequest.of(page, size, Sort.by("id"))).map(this::toTaskResponse));
    }
    public PageResponse<TaskResponse> page(TaskStatus status, TaskPriority priority, Long assigneeId, int page, int size, LocalDate before) {
        Paging.validate(page,size);
        return PageResponse.from(repository.findAll(visible(status,priority,assigneeId,before),PageRequest.of(page,size,Sort.by("id"))).map(this::toTaskResponse));
    }
    public Optional<TaskResponse> findTaskById(long id) {
        return repository.findById(id).filter(this::canRead).map(this::toTaskResponse);
    }
    public List<TaskResponse> findOverdueTasks(LocalDate before) {
        return repository.findAll(visible(null, null, null, before), Sort.by("dueDate", "id"))
                .stream().map(this::toTaskResponse).toList();
    }

    @Transactional
    public TaskResponse createTask(String title, LocalDate dueDate, TaskPriority priority, Long assigneeId) {
        requireManager();
        validateAssignee(assigneeId);
        TaskEntity task = new TaskEntity(title.strip());
        task.setDueDate(dueDate);
        task.setPriority(priority == null ? TaskPriority.MEDIUM : priority);
        task.setAssigneeId(assigneeId);
        TaskEntity saved = repository.save(task);
        audit.record("TASK_CREATED", "TASK", saved.getId(), "Task created: " + saved.getTitle());
        return toTaskResponse(saved);
    }

    @Transactional
    public Optional<TaskResponse> updateStatus(long id, TaskStatus status) {
        var result = repository.findByIdForUpdate(id);
        if (result.isEmpty()) return Optional.empty();
        TaskEntity task = result.get();
        if (!canRead(task)) throw new AccessDeniedException("Only the assignee or a manager may change this task");
        TaskStatus previous = task.getStatus();
        task.setStatus(status);
        if (previous != status)
            audit.record("TASK_STATUS_CHANGED", "TASK", id, previous + " -> " + status);
        return Optional.of(toTaskResponse(repository.save(task)));
    }

    @Transactional
    public Optional<TaskResponse> assign(long id, Long assigneeId) {
        requireManager();
        var result = repository.findByIdForUpdate(id);
        if (result.isEmpty()) return Optional.empty();
        validateAssignee(assigneeId);
        TaskEntity task = result.get();
        Long previous = task.getAssigneeId();
        task.setAssigneeId(assigneeId);
        if (!Objects.equals(previous, assigneeId))
            audit.record("TASK_ASSIGNED", "TASK", id, "Assignee " + previous + " -> " + assigneeId);
        return Optional.of(toTaskResponse(repository.save(task)));
    }

    @Transactional
    public Optional<TaskResponse> update(long id, UpdateTaskRequest request) {
        requireManager();
        var result = repository.findByIdForUpdate(id);
        if (result.isEmpty()) return Optional.empty();
        TaskEntity task = result.get();
        task.setTitle(request.title().strip());
        task.setDueDate(request.dueDate());
        if (request.priority() != null) task.setPriority(request.priority());
        audit.record("TASK_UPDATED", "TASK", id, "Task details updated");
        return Optional.of(toTaskResponse(repository.save(task)));
    }

    @Transactional
    public boolean delete(long id) {
        requireManager();
        var result = repository.findByIdForUpdate(id);
        if (result.isEmpty()) return false;
        repository.delete(result.get());
        audit.record("TASK_DELETED", "TASK", id, "Task deleted: " + result.get().getTitle());
        return true;
    }

    @Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public TaskSummary summary(LocalDate asOf) {
        var base = visible(null, null, null, null);
        return new TaskSummary(repository.count(base),
                repository.count(visible(TaskStatus.TODO, null, null, null)),
                repository.count(visible(TaskStatus.IN_PROGRESS, null, null, null)),
                repository.count(visible(TaskStatus.DONE, null, null, null)),
                repository.count(visible(null, null, null, asOf)));
    }
}
