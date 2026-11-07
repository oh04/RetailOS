package com.retailos.backend;

import java.time.Instant;
public record AuditEvent(long id, Long actorId, String actorEmail, String action,
                         String entityType, long entityId, String details, Instant createdAt) {
    static AuditEvent from(AuditEventEntity event) {
        return new AuditEvent(event.getId(), event.getActorId(), event.getActorEmail(), event.getAction(),
                event.getEntityType(), event.getEntityId(), event.getDetails(), event.getCreatedAt());
    }
}
