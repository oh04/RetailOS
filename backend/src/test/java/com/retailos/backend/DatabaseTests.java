package com.retailos.backend;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

// This database is disposable and separate from the development database.
@org.junit.jupiter.api.extension.ExtendWith(WorkingFixture.class)
abstract class DatabaseTests {
    @Autowired private JdbcTemplate clockJdbc;
    protected org.springframework.test.web.servlet.request.RequestPostProcessor onDuty(String email,String... roles){return request->{clockFixture(clockJdbc,email,roles.length==0?"EMPLOYEE":roles[0]);return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user(email).roles(roles).postProcessRequest(request);};}
    static void clockFixture(JdbcTemplate jdbc,String email,String role){
        jdbc.update("INSERT INTO app_users(email,password_hash,role) VALUES (?,'test-only-hash',?) ON CONFLICT(email) DO NOTHING",email,role);
        if(!role.equals("BOSS"))jdbc.update("INSERT INTO time_entries(user_id,clock_in) SELECT id,CURRENT_TIMESTAMP FROM app_users u WHERE email=? AND NOT EXISTS(SELECT 1 FROM time_entries t WHERE t.user_id=u.id AND clock_out IS NULL)",email);
    }
    private static final PostgreSQLContainer DATABASE =
            new PostgreSQLContainer("postgres:17.11-alpine");

    static { DATABASE.start(); }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("retailos.bootstrap-manager.enabled", () -> "false");
        registry.add("retailos.bootstrap-boss.enabled", () -> "false");
        registry.add("retailos.scheduling-demo.enabled", () -> "false");
        registry.add("retailos.demo.enabled", () -> "false");
        registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
        registry.add("spring.datasource.username", DATABASE::getUsername);
        registry.add("spring.datasource.password", DATABASE::getPassword);
    }

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void resetProducts() {
        jdbc.execute("TRUNCATE TABLE punch_corrections, clock_in_overrides, auth_attempts, requested_availability_windows, availability_requests, department_training, time_off_requests, staff_notifications, shift_callouts, shift_breaks, draft_breaks, schedule_department_state, schedule_drafts, schedule_weeks, unavailable_dates, availability_windows, employee_departments, scheduling_profiles, scheduling_demo_imports, departments, stock_batches, time_entries, shifts, pay_period_settings, demo_imports, backroom_pulls, sections, audit_events, app_users, tasks, stock_adjustments, products RESTART IDENTITY");
        jdbc.update("UPDATE store_policy SET default_weekly_hours=320,slow_sales_days=30 WHERE id=1");
        jdbc.update("UPDATE store_hours SET opens_at=TIME '09:00',closes_at=TIME '21:00',closed=FALSE,staff_starts=TIME '09:00',staff_ends=TIME '21:00',staff_closed=FALSE");
        jdbc.update("INSERT INTO products (name, quantity) VALUES (?, ?)", "Whole Milk", 24);
        jdbc.update("INSERT INTO products (name, quantity) VALUES (?, ?)", "Wheat Bread", 15);
        jdbc.update("INSERT INTO products (name, quantity) VALUES (?, ?)", "Paper Towels", 32);
        jdbc.execute("INSERT INTO stock_batches(product_id,floor_quantity,backroom_quantity) SELECT id,quantity,backroom_quantity FROM products");
    }
}
