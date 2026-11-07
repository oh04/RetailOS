package com.retailos.backend;

import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class DashboardController {
    private final DashboardService service;
    public DashboardController(DashboardService service) { this.service = service; }
    private void validate(int threshold) {
        if (threshold < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Threshold must be nonnegative");
    }
    @GetMapping("/api/dashboard")
    public DashboardSummary summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(defaultValue = "10") int threshold) {
        validate(threshold);
        return service.summary(asOf == null ? LocalDate.now(ZoneOffset.UTC) : asOf, threshold);
    }
    @GetMapping("/api/alerts")
    public InventoryAlerts alerts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate through,
            @RequestParam(defaultValue = "10") int threshold, @RequestParam(defaultValue = "false") boolean perProduct) {
        validate(threshold);
        LocalDate date = asOf == null ? LocalDate.now(ZoneOffset.UTC) : asOf;
        LocalDate end = through == null ? date.plusDays(7) : through;
        if (end.isBefore(date)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Alert cutoff must not precede the report date");
        return perProduct ? service.alertsByProduct(date,end) : service.alerts(date, end, threshold);
    }
}
