package com.retailos.backend;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;

@Component
@ConditionalOnProperty(prefix="retailos.bootstrap-boss",name="enabled",havingValue="true")
public class BossBootstrap implements ApplicationRunner {
    private final AppUserRepository users;
    private final AuditService audit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final String email;
    public BossBootstrap(AppUserRepository users,AuditService audit,org.springframework.jdbc.core.JdbcTemplate jdbc,@Value("${retailos.bootstrap-boss.email:}") String email) {this.users=users;this.audit=audit;this.jdbc=jdbc;this.email=email;}
    @Override @Transactional public void run(ApplicationArguments arguments) {
        jdbc.execute("SELECT pg_advisory_xact_lock(771810)");
        var account=users.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElseThrow(()->new IllegalStateException("Choose an existing account for the first boss"));
        if(!account.isActive())throw new IllegalStateException("The first boss account must be active");
        if(account.getRole()==UserRole.BOSS)return;
        if(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role='BOSS' AND active",Integer.class)>0)throw new IllegalStateException("A boss already exists; use People to manage roles");
        account.setRole(UserRole.BOSS);audit.record("BOSS_BOOTSTRAPPED","USER",account.getId(),"First boss configured by local administrator");
    }
}
