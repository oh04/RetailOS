package com.retailos.backend;

import java.time.LocalDate;
import jakarta.validation.constraints.*;
public record CreateTaskRequest(@NotBlank @Size(max = 200) String title, LocalDate dueDate,
                                TaskPriority priority, @Positive Long assigneeId) {}
