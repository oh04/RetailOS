package com.retailos.backend;
public record TaskSummary(long totalTasks, long todoTasks, long inProgressTasks, long completedTasks, long overdueTasks) {}
