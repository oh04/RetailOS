package com.retailos.backend;
import java.time.LocalDate;
public record DashboardSummary(LocalDate asOf, InventorySummary inventory, TaskSummary tasks) {}
