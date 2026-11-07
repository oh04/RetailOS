package com.retailos.backend;

import jakarta.validation.constraints.Positive;
public record TaskAssignmentRequest(@Positive Long assigneeId) {}
