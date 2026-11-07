package com.retailos.backend;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "manager@example.test", roles = "MANAGER")
class BackendFeatureTests extends DatabaseTests {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AppUserRepository users;
    private long managerId;
    private long employeeId;
    private long otherId;

    @BeforeEach
    void accounts() {
        managerId = users.saveAndFlush(new AppUserEntity("manager@example.test", "fixture-hash-not-for-login")).getId();
        jdbc.update("UPDATE app_users SET role = 'MANAGER' WHERE id = ?", managerId);
        employeeId = users.saveAndFlush(new AppUserEntity("employee@example.test", "fixture-hash-not-for-login")).getId();
        otherId = users.saveAndFlush(new AppUserEntity("other@example.test", "fixture-hash-not-for-login")).getId();
    }

    private long createTask(String title, Long assigneeId) throws Exception {
        var result = mvc.perform(post("/api/tasks").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"" + title + "\",\"priority\":\"HIGH\",\"dueDate\":\"2030-06-10\",\"assigneeId\":" + assigneeId + "}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("HIGH")).andReturn();
        return ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.id")).longValue();
    }

    @Test
    void assignsTasks() throws Exception {
        long id = createTask("Check labels", employeeId);
        mvc.perform(get("/api/tasks/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assigneeId").value(employeeId));
        mvc.perform(get("/api/users").param("role", "EMPLOYEE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist());
        mvc.perform(get("/api/tasks/page").param("priority", "HIGH"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void scopesEmployeeTasks() throws Exception {
        long own = createTask("My task", employeeId);
        long other = createTask("Other private task", otherId);
        long unassigned = createTask("Unassigned", null);
        mvc.perform(get("/api/tasks").with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(own));
        mvc.perform(get("/api/tasks/{id}", other).with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/tasks/{id}", unassigned).with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/tasks/{id}/status", other).with(onDuty("employee@example.test","EMPLOYEE"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/tasks/{id}/status", own).with(onDuty("employee@example.test","EMPLOYEE"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/tasks/page").with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
        mvc.perform(get("/api/tasks/export").with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("My task")))
                .andExpect(content().string(not(containsString("Other private task"))));
        mvc.perform(get("/api/tasks/overdue").param("before", "2030-06-15")
                        .with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void reassignsAndUnassigns() throws Exception {
        long id = createTask("Reassigned task", employeeId);
        mvc.perform(patch("/api/tasks/{id}/assignment", id).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":" + otherId + "}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assigneeId").value(otherId));
        mvc.perform(get("/api/tasks/{id}", id).with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/tasks/{id}", id).with(onDuty("other@example.test","EMPLOYEE")))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/tasks/{id}/assignment", id).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assigneeId").value(nullValue()));
        mvc.perform(patch("/api/tasks/{id}/assignment", id).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":99999}"))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/tasks/{id}/assignment", id).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assigneeId\":" + managerId + "}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void employeeCannotAssign() throws Exception {
        long id = createTask("My task", employeeId);
        mvc.perform(patch("/api/tasks/{id}/assignment", id).with(onDuty("employee@example.test","EMPLOYEE"))
                        .with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"assigneeId\":null}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users").with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/users/{id}", otherId).with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/audit/events").with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void editsAndDeletesTask() throws Exception {
        long id = createTask("Old title", employeeId);
        mvc.perform(put("/api/tasks/{id}", id).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  Updated title  \",\"priority\":\"LOW\",\"dueDate\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Updated title"))
                .andExpect(jsonPath("$.priority").value("LOW"))
                .andExpect(jsonPath("$.assigneeId").value(employeeId))
                .andExpect(jsonPath("$.dueDate").value(nullValue()));
        mvc.perform(delete("/api/tasks/{id}", id).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/tasks/{id}", id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/audit/events").param("action", "TASK_DELETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void employeeCannotEditOrDeleteTask() throws Exception {
        long id = createTask("Assigned", employeeId);
        mvc.perform(put("/api/tasks/{id}", id).with(onDuty("employee@example.test","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Changed\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/tasks/{id}", id).with(onDuty("employee@example.test","EMPLOYEE")).with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void validatesTaskFields() throws Exception {
        for (String body : new String[]{"{\"title\":\"\",\"priority\":\"HIGH\"}",
                "{\"title\":\"Task\",\"priority\":\"URGENT\"}", "{\"title\":\"Task\",\"assigneeId\":-1}"}) {
            mvc.perform(post("/api/tasks").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void recordsActorAndDeletion() throws Exception {
        mvc.perform(post("/api/products/1/adjustments").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"change\":-2}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/products/1/adjustments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].actorId").value(managerId))
                .andExpect(jsonPath("$[0].actorEmail").value("manager@example.test"));
        mvc.perform(get("/api/audit/events").param("entityType", "PRODUCT").param("entityId", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].action").value("STOCK_ADJUSTED"))
                .andExpect(jsonPath("$.items[0].actorId").value(managerId))
                .andExpect(content().string(not(containsString("fixture-hash-not-for-login"))));
        mvc.perform(delete("/api/products/1").with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/products/1/adjustments"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/audit/events").param("action", "PRODUCT_DELETED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void rollsBackFailedAudit() throws Exception {
        jdbc.execute("ALTER TABLE audit_events ADD CONSTRAINT test_reject_audit CHECK (action <> 'STOCK_ADJUSTED')");
        try {
            mvc.perform(post("/api/products/1/adjustments").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"change\":-2}"))
                    .andExpect(status().isConflict());
            assertEquals(24, jdbc.queryForObject("SELECT quantity FROM products WHERE id=1", Integer.class));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM stock_adjustments", Integer.class));
        } finally {
            jdbc.execute("ALTER TABLE audit_events DROP CONSTRAINT test_reject_audit");
        }
    }

    @Test
    void combinesProductFilters() throws Exception {
        jdbc.update("UPDATE products SET category='Dairy' WHERE id=1");
        jdbc.update("UPDATE products SET name='Milk bread', category='Bakery' WHERE id=2");
        mvc.perform(get("/api/products/search").param("q", "MILK").param("category", "  dairy  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(1));
        mvc.perform(get("/api/products/page").param("q", "MILK").param("category", "Dairy"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void pagesProducts() throws Exception {
        mvc.perform(get("/api/products/page").param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items.length()").value(2));
        mvc.perform(get("/api/products/page").param("page", "1").param("size", "2"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(3));
        mvc.perform(get("/api/products/page").param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/tasks/page").param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/users").param("size", "0")).andExpect(status().isBadRequest());
    }

    @Test
    void treatsWildcardsLiterally() throws Exception {
        jdbc.update("UPDATE products SET name='100% Milk' WHERE id=1");
        jdbc.update("UPDATE products SET name='100X Milk' WHERE id=2");
        mvc.perform(get("/api/products/page").param("q", "%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }

    @Test
    void summarizesAndAlerts() throws Exception {
        createTask("Overdue", employeeId);
        long done = createTask("Completed", employeeId);
        jdbc.update("UPDATE tasks SET status='DONE' WHERE id=?", done);
        long future = createTask("Future", otherId);
        jdbc.update("UPDATE tasks SET status='IN_PROGRESS',due_date=DATE '2030-07-01' WHERE id=?", future);
        jdbc.update("UPDATE products SET expiration_date=DATE '2030-06-15' WHERE id=1");
        mvc.perform(get("/api/dashboard").param("asOf", "2030-06-15").param("threshold", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inventory.totalUnits").value(71))
                .andExpect(jsonPath("$.inventory.lowStockCount").value(1))
                .andExpect(jsonPath("$.tasks.totalTasks").value(3))
                .andExpect(jsonPath("$.tasks.overdueTasks").value(1));
        mvc.perform(get("/api/dashboard").param("asOf", "2030-06-15")
                        .with(onDuty("employee@example.test","EMPLOYEE")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tasks.totalTasks").value(2));
        mvc.perform(get("/api/alerts").param("asOf", "2030-06-15").param("threshold", "15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lowStockProducts.length()").value(1))
                .andExpect(jsonPath("$.expiringProducts.length()").value(1))
                .andExpect(jsonPath("$.overdueTasks.length()").value(1));
    }

    @Test
    void validatesReportInputs() throws Exception {
        mvc.perform(get("/api/dashboard").param("threshold", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/alerts").param("asOf", "2030-06-15").param("through", "2030-06-14"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/audit/events").param("from", "2030-06-15T00:00:00Z")
                        .param("through", "2030-06-14T00:00:00Z"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void neutralizesCsvFormulas() throws Exception {
        jdbc.update("UPDATE products SET name='=SUM(1,2)',category='@Dairy' WHERE id=1");
        mvc.perform(get("/api/products/export"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("\"'=SUM(1,2)\"")))
                .andExpect(content().string(containsString("\"'@Dairy\"")));
        createTask("=1+1", employeeId);
        mvc.perform(get("/api/tasks/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"tasks.csv\""))
                .andExpect(content().string(containsString("\"'=1+1\"")));
    }

    @Test
    void validationDoesNotExposePasswords() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"invalid\",\"password\":\"s3cret\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors.email").isString())
                .andExpect(jsonPath("$.errors.password").isString())
                .andExpect(content().string(not(containsString("s3cret"))));
    }
    @Test
    void exportsExpirationAndLowStock() throws Exception {
        jdbc.update("UPDATE products SET category='Dairy',expiration_date=DATE '2030-06-10' WHERE id IN (1,2)");
        mvc.perform(get("/api/products/export").param("category", "Dairy")
                        .param("through", "2030-06-15").param("threshold", "15"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wheat Bread")))
                .andExpect(content().string(not(containsString("Whole Milk"))));
        mvc.perform(get("/api/products/export").param("threshold", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void pagesAuditNewestFirst() throws Exception {
        createTask("First", null);
        createTask("Second", null);
        createTask("Third", null);
        mvc.perform(get("/api/audit/events").param("entityType", "TASK").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(3))
                .andExpect(jsonPath("$.items[0].entityId").value(3))
                .andExpect(jsonPath("$.items[1].entityId").value(2));
        mvc.perform(get("/api/audit/events").param("entityType", "TASK").param("size", "2").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].entityId").value(1));
    }

}
