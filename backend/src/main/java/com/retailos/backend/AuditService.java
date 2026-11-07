package com.retailos.backend;

import jakarta.transaction.Transactional;
import org.springframework.stereotype.Service;

@Service
public class AuditService {
    private final AuditRepository repository;
    private final CurrentActor actor;
    public AuditService(AuditRepository repository, CurrentActor actor) { this.repository = repository; this.actor = actor; }
    @Transactional(Transactional.TxType.MANDATORY)
    public void record(String action, String entityType, long entityId, String details) {
        repository.save(new AuditEventEntity(actor.id(), actor.email(), action, entityType, entityId, details));
    }
}
