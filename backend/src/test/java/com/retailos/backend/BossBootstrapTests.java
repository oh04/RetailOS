package com.retailos.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import jakarta.validation.Validator;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class BossBootstrapTests extends DatabaseTests {
    @Autowired AppUserRepository users; @Autowired AuditService audit; @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager manager; @Autowired ApplicationContext context;
    @Autowired PasswordEncoder encoder; @Autowired Validator validator;
    void bootstrap(String email) {new TransactionTemplate(manager).executeWithoutResult(status->new BossBootstrap(users,audit,jdbc,email).run(new DefaultApplicationArguments()));}
    @Test void promotesOnlyExplicitlyChosenFirstBoss() {
        assertTrue(context.getBeansOfType(BossBootstrap.class).isEmpty());
        users.saveAndFlush(new AppUserEntity("owner@example.test","unchanged-hash"));
        bootstrap("OWNER@example.test");bootstrap("owner@example.test");
        var account=users.findByEmail("owner@example.test").orElseThrow();assertEquals(UserRole.BOSS,account.getRole());assertEquals("unchanged-hash",account.getPasswordHash());
        users.saveAndFlush(new AppUserEntity("other@example.test","not-a-login-hash"));
        assertThrows(IllegalStateException.class,()->bootstrap("other@example.test"));
    }
    @Test void requiresAnExistingActiveAccount() {
        assertThrows(IllegalStateException.class,()->bootstrap("missing@example.test"));
        var account=users.saveAndFlush(new AppUserEntity("inactive@example.test","not-a-login-hash"));
        jdbc.update("UPDATE app_users SET active=false WHERE id=?",account.getId());
        assertThrows(IllegalStateException.class,()->bootstrap("inactive@example.test"));
    }
    @Test void managerBootstrapDoesNotUndoBossPromotion() {
        users.saveAndFlush(new AppUserEntity("owner@example.test","unchanged-hash"));bootstrap("owner@example.test");
        new TransactionTemplate(manager).executeWithoutResult(status->new ManagerBootstrap(users,encoder,audit,validator,"owner@example.test","FictionalPass123!").run(new DefaultApplicationArguments()));
        assertEquals(UserRole.BOSS,users.findByEmail("owner@example.test").orElseThrow().getRole());
    }
}
