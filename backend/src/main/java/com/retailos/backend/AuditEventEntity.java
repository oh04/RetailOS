package com.retailos.backend;

import java.time.Instant;
import jakarta.persistence.*;

@Entity
@Table(name = "audit_events")
public class AuditEventEntity {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "actor_id") private Long actorId;
    @Column(name = "actor_email", nullable = false, columnDefinition = "text") private String actorEmail;
    @Column(nullable = false, columnDefinition = "text") private String action;
    @Column(name = "entity_type", nullable = false, columnDefinition = "text") private String entityType;
    @Column(name = "entity_id", nullable = false) private long entityId;
    @Column(nullable = false, columnDefinition = "text") private String details;
    @Column(name = "created_at", nullable = false) private Instant createdAt = Instant.now();
    protected AuditEventEntity() {}
    public AuditEventEntity(Long actorId, String actorEmail, String action, String entityType, long entityId, String details) {
        this.actorId = actorId; this.actorEmail = actorEmail; this.action = action;
        this.entityType = entityType; this.entityId = entityId; this.details = details;
    }
    public Long getId() { return id; }
    public Long getActorId() { return actorId; }
    public String getActorEmail() { return actorEmail; }
    public String getAction() { return action; }
    public String getEntityType() { return entityType; }
    public long getEntityId() { return entityId; }
    public String getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
