package com.retailos.backend;

import java.time.LocalDate;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record UpdateTaskRequest(@NotBlank @Size(max = 200) String title, LocalDate dueDate, TaskPriority priority) {}
