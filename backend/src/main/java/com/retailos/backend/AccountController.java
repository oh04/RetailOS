package com.retailos.backend;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;

@RestController
public class AccountController {
    private final AppUserRepository users;
    private final CurrentActor actor;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    public AccountController(AppUserRepository users,CurrentActor actor,AuditService audit,JdbcTemplate jdbc) { this.users=users; this.actor=actor; this.audit=audit; this.jdbc=jdbc; }
    public record Contact(long id,String email,UserRole role,String displayName,String phone,boolean active,boolean pendingActivation,String employeeId) {
        static Contact from(AppUserEntity user) { return new Contact(user.getId(),user.getEmail(),user.getRole(),user.getDisplayName(),user.getPhone(),user.isActive(),user.isPendingActivation(),user.employeeId()); }
    }
    @GetMapping("/api/users")
    public PageResponse<Contact> users(@RequestParam(required=false) UserRole role,@RequestParam(defaultValue="false") boolean includeInactive,
            @RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
        Paging.validate(page,size);
        Specification<AppUserEntity> filter=(root,query,cb) -> cb.and(role==null?cb.conjunction():cb.equal(root.get("role"),role),includeInactive?cb.conjunction():cb.isTrue(root.get("active")));
        return PageResponse.from(users.findAll(filter,PageRequest.of(page,size,Sort.by("id"))).map(Contact::from));
    }
    @GetMapping("/api/users/{id}") public Contact user(@PathVariable long id) {
        return Contact.from(users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Account not found")));
    }
    public record Edit(@NotBlank @Size(max=100) String displayName,@NotBlank @Pattern(regexp=PhoneNumbers.PATTERN,message="Phone number must contain exactly 10 digits") String phone) {}
    @PutMapping("/api/users/{id}") @Transactional public Contact edit(@PathVariable long id,@Valid @RequestBody Edit request) {
        throw new org.springframework.security.access.AccessDeniedException("Personal details can only be changed by the account owner in Settings");
    }
    public record RoleChange(@NotNull UserRole role) {}
    @PatchMapping("/api/users/{id}/role") @Transactional public Contact role(@PathVariable long id,@Valid @RequestBody RoleChange request) {
        requireBoss(); jdbc.execute("SELECT pg_advisory_xact_lock(771810)");
        var user=lock(id);
        if(!user.isActive()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Restore the account before changing its role");
        if(user.getRole()==UserRole.BOSS && request.role()!=UserRole.BOSS) protectLastBoss();
        user.setRole(request.role()); audit.record("ACCOUNT_ROLE_CHANGED","USER",id,"Role changed to "+request.role()); return Contact.from(user);
    }
    @DeleteMapping("/api/users/{id}") @Transactional @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable long id) {
        requireBoss(); jdbc.execute("SELECT pg_advisory_xact_lock(771810)"); var user=lock(id);
        if(actor.requireId()==id) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"You cannot delete your own account");
        if(user.getRole()==UserRole.BOSS && user.isActive()) protectLastBoss();
        if(!user.isActive()) return;
        if(jdbc.queryForObject("SELECT count(*) FROM time_entries WHERE user_id=? AND clock_out IS NULL",Integer.class,id)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Clock this person out before deleting the account");
        if(jdbc.queryForObject("SELECT count(*) FROM backroom_pulls WHERE actor_id=? AND status='STARTED'",Integer.class,id)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Complete or cancel this person's active pulls first");
        user.setActive(false); audit.record("ACCOUNT_DELETED","USER",id,"Account deactivated; history and hours retained");
    }
    private AppUserEntity lock(long id) {
        jdbc.queryForList("SELECT id FROM app_users WHERE id=? FOR UPDATE",id);
        return users.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,"Account not found"));
    }
    private void requireBoss() { if(!actor.isBoss()) throw new org.springframework.security.access.AccessDeniedException("Boss permission required"); }
    private void protectLastBoss() {
        if(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role='BOSS' AND active",Integer.class)<=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Keep at least one active boss");
    }
}
