package com.retailos.backend;

import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class ManagerBootstrapTests extends DatabaseTests {
    @Autowired private AppUserRepository users;
    @Autowired private PasswordEncoder encoder;
    @Autowired private AuditService audit;
    @Autowired private Validator validator;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ApplicationContext context;

    private void bootstrap(String email, String password) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
                new ManagerBootstrap(users, encoder, audit, validator, email, password)
                        .run(new DefaultApplicationArguments()));
    }
    @Test
    void createsManagerOnlyWhenRequested() {
        assertTrue(context.getBeansOfType(ManagerBootstrap.class).isEmpty());
        bootstrap("  Manager@Example.test  ", "FictionalPass123!");
        var manager = users.findByEmail("manager@example.test").orElseThrow();
        assertEquals(UserRole.MANAGER, manager.getRole());
        assertTrue(encoder.matches("FictionalPass123!", manager.getPasswordHash()));
    }
    @Test
    void preservesExistingPassword() {
        bootstrap("manager@example.test", "FictionalPass123!");
        bootstrap("manager@example.test", "DifferentPass123!");
        assertEquals(1L, users.count());
        assertTrue(encoder.matches("FictionalPass123!", users.findByEmail("manager@example.test").orElseThrow().getPasswordHash()));
    }
    @Test
    void refusesEmployeePromotion() {
        users.saveAndFlush(new AppUserEntity("employee@example.test", "test-only-hash"));
        assertThrows(IllegalStateException.class, () -> bootstrap("employee@example.test", "FictionalPass123!"));
        assertEquals(UserRole.EMPLOYEE, users.findByEmail("employee@example.test").orElseThrow().getRole());
    }
    @Test
    void validatesCredentials() {
        assertThrows(IllegalStateException.class, () -> bootstrap("not-email", "FictionalPass123!"));
        assertThrows(IllegalStateException.class, () -> bootstrap("manager@example.test", "short"));
        assertThrows(IllegalStateException.class, () -> bootstrap("manager@example.test", "é".repeat(40)));
        assertEquals(0L, users.count());
    }
}
