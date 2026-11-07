package com.retailos.backend;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest @AutoConfigureMockMvc
class HomeTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;
 @Test void scopesEmployeeTasks()throws Exception{
  mvc.perform(get("/api/products").with(onDuty("worker","EMPLOYEE")));
  jdbc.update("INSERT INTO tasks(title,assignee_id) SELECT 'My task',id FROM app_users WHERE email='worker'");
  jdbc.update("INSERT INTO tasks(title) VALUES ('Other task')");
  mvc.perform(get("/api/home").with(onDuty("worker","EMPLOYEE"))).andExpect(status().isOk()).andExpect(jsonPath("$.tasks.length()").value(1)).andExpect(jsonPath("$.tasks[0].title").value("My task"));
  mvc.perform(get("/api/home").with(onDuty("boss","BOSS"))).andExpect(status().isOk()).andExpect(jsonPath("$.tasks.length()").value(2));
 }
}
