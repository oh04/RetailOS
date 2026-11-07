package com.retailos.backend;

import java.time.LocalDate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardService {
    private final ProductService products;
    private final TaskService tasks;
    public DashboardService(ProductService products, TaskService tasks) { this.products = products; this.tasks = tasks; }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DashboardSummary summary(LocalDate asOf, int threshold) {
        return new DashboardSummary(asOf, products.getInventorySummary(threshold), tasks.summary(asOf));
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryAlerts alerts(LocalDate asOf, LocalDate through, int threshold) {
        return new InventoryAlerts(asOf, through, products.findLowStockProducts(threshold).stream().limit(100).toList(),
                products.findExpiringProducts(through).stream().limit(100).toList(),
                tasks.findOverdueTasks(asOf).stream().limit(100).toList());
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public InventoryAlerts alertsByProduct(LocalDate asOf, LocalDate through) {
        return new InventoryAlerts(asOf, through, products.page(null,null,0,100,true).items(),
            products.findExpiringProducts(through).stream().limit(100).toList(),tasks.findOverdueTasks(asOf).stream().limit(100).toList());
    }
}
