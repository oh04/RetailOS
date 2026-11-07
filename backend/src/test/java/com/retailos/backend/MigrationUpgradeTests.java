package com.retailos.backend;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class MigrationUpgradeTests extends DatabaseTests {
    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void preservesExistingData() {
        // A separate schema inside the disposable test database simulates an existing V7 installation.
        String schema = "upgrade_" + java.util.UUID.randomUUID().toString().replace("-", "");
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                    .target(MigrationVersion.fromVersion("7")).load().migrate();
            jdbc.update("INSERT INTO " + schema + ".products (name,quantity,category) VALUES ('Existing Milk',12,'Dairy')");
            jdbc.update("INSERT INTO " + schema + ".tasks (title) VALUES ('Existing task')");
            jdbc.update("INSERT INTO " + schema + ".stock_adjustments (product_id,quantity_change,resulting_quantity,created_at) VALUES (1,2,12,CURRENT_TIMESTAMP)");
            Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema).load().migrate();
            assertEquals("Existing Milk", jdbc.queryForObject("SELECT name FROM " + schema + ".products", String.class));
            assertEquals(12, jdbc.queryForObject("SELECT quantity FROM " + schema + ".products", Integer.class));
            assertEquals("MEDIUM", jdbc.queryForObject("SELECT priority FROM " + schema + ".tasks", String.class));
            assertNull(jdbc.queryForObject("SELECT assignee_id FROM " + schema + ".tasks", Long.class));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM " + schema + ".stock_adjustments", Integer.class));
            assertNull(jdbc.queryForObject("SELECT actor_id FROM " + schema + ".stock_adjustments", Long.class));
        } finally {
            jdbc.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }
}
