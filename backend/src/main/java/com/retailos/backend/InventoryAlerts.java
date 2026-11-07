package com.retailos.backend;
import java.time.LocalDate;
import java.util.List;
public record InventoryAlerts(LocalDate asOf, LocalDate through, List<Product> lowStockProducts,
                              List<Product> expiringProducts, List<TaskResponse> overdueTasks) {}
