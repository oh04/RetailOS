package com.retailos.backend;

import java.time.Instant;
import java.util.Locale;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AuditController {
    private final AuditRepository repository;
    public AuditController(AuditRepository repository) { this.repository = repository; }
    @GetMapping("/api/audit/events")
    public PageResponse<AuditEvent> events(@RequestParam(required = false) String entityType,
            @RequestParam(required = false) Long entityId, @RequestParam(required = false) String action,
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant through,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        Paging.validate(page, size);
        if (from != null && through != null && from.isAfter(through))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Start time must not follow end time");
        Specification<AuditEventEntity> filter = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (entityType != null) predicates.add(cb.equal(root.get("entityType"), entityType.strip().toUpperCase(Locale.ROOT)));
            if (entityId != null) predicates.add(cb.equal(root.get("entityId"), entityId));
            if (action != null) predicates.add(cb.equal(root.get("action"), action.strip().toUpperCase(Locale.ROOT)));
            if (actorId != null) predicates.add(cb.equal(root.get("actorId"), actorId));
            if (from != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            if (through != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), through));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return PageResponse.from(repository.findAll(filter, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")))
                .map(AuditEvent::from));
    }
}
