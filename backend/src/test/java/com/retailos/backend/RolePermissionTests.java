package com.retailos.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class RolePermissionTests extends DatabaseTests {
    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void employeeReads() throws Exception {
        mvc.perform(get("/api/products").with(onDuty("employee","EMPLOYEE")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/tasks").with(onDuty("employee","EMPLOYEE")))
                .andExpect(status().isOk());
    }

    @Test
    void employeeCannotChangeInventory() throws Exception {
        String body = "{\"name\":\"Milk\",\"quantity\":5}";
        mvc.perform(post("/api/products").with(onDuty("employee","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/products/1").with(onDuty("employee","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/products/1").with(onDuty("employee","EMPLOYEE")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/products/1/adjustments").with(onDuty("employee","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"change\":1}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/products/1").with(onDuty("employee","EMPLOYEE")))
                .andExpect(jsonPath("$.name").value("Whole Milk"))
                .andExpect(jsonPath("$.quantity").value(24));
    }

    @Test
    void employeeCannotCreateTask() throws Exception {
        mvc.perform(post("/api/tasks").with(onDuty("employee","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Restock dairy\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeUpdatesStatus() throws Exception {
        jdbc.update("INSERT INTO app_users (email,password_hash) VALUES ('employee','test-only-hash')");
        jdbc.update("INSERT INTO tasks (title,assignee_id) VALUES ('Restock dairy',1)");
        mvc.perform(patch("/api/tasks/1/status").with(onDuty("employee","EMPLOYEE")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DONE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DONE"));
    }
}
