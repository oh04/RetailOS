package com.retailos.backend;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class TaskController {
    private final TaskService service;
    public TaskController(TaskService service) { this.service = service; }
    private ResponseStatusException missing() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"); }

    @GetMapping("/api/tasks")
    public List<TaskResponse> getTasks(@RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority, @RequestParam(required = false) Long assigneeId) {
        return service.findTasks(status, priority, assigneeId);
    }
    @GetMapping("/api/tasks/page")
    public PageResponse<TaskResponse> page(@RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority, @RequestParam(required = false) Long assigneeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate before) {
        return service.page(status, priority, assigneeId, page, size, before);
    }
    @GetMapping("/api/tasks/{id}")
    public TaskResponse getTaskById(@PathVariable long id) { return service.findTaskById(id).orElseThrow(this::missing); }
    @GetMapping("/api/tasks/overdue")
    public List<TaskResponse> overdue(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate before) {
        return service.findOverdueTasks(before);
    }
    @PostMapping("/api/tasks")
    public ResponseEntity<TaskResponse> create(@Valid @RequestBody CreateTaskRequest request) {
        TaskResponse created = service.createTask(request.title(), request.dueDate(), request.priority(), request.assigneeId());
        return ResponseEntity.created(URI.create("/api/tasks/" + created.id())).body(created);
    }
    @PatchMapping("/api/tasks/{id}/status")
    public TaskResponse status(@PathVariable long id, @Valid @RequestBody UpdateTaskStatusRequest request) {
        return service.updateStatus(id, request.status()).orElseThrow(this::missing);
    }
    @PatchMapping("/api/tasks/{id}/assignment")
    public TaskResponse assignment(@PathVariable long id, @Valid @RequestBody TaskAssignmentRequest request) {
        return service.assign(id, request.assigneeId()).orElseThrow(this::missing);
    }
    @PutMapping("/api/tasks/{id}")
    public TaskResponse update(@PathVariable long id, @Valid @RequestBody UpdateTaskRequest request) {
        return service.update(id, request).orElseThrow(this::missing);
    }
    @DeleteMapping("/api/tasks/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        if (!service.delete(id)) throw missing();
        return ResponseEntity.noContent().build();
    }
    @GetMapping(value = "/api/tasks/export", produces = "text/csv;charset=UTF-8")
    public ResponseEntity<String> export(@RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority, @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate before) {
        var tasks = before == null ? service.findTasks(status, priority, assigneeId)
                : service.findOverdueTasks(before).stream()
                    .filter(t -> status == null || t.status() == status)
                    .filter(t -> priority == null || t.priority() == priority)
                    .filter(t -> assigneeId == null || assigneeId.equals(t.assigneeId())).toList();
        StringBuilder csv = new StringBuilder("id,title,status,priority,assigneeId,dueDate,createdAt\r\n");
        for (var task : tasks) {
            csv.append(CsvCells.quote(task.id())).append(',').append(CsvCells.quote(task.title())).append(',')
                    .append(CsvCells.quote(task.status())).append(',').append(CsvCells.quote(task.priority())).append(',')
                    .append(CsvCells.quote(task.assigneeId())).append(',').append(CsvCells.quote(task.dueDate())).append(',')
                    .append(CsvCells.quote(task.createdAt())).append("\r\n");
        }
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"tasks.csv\"").body(csv.toString());
    }
}
