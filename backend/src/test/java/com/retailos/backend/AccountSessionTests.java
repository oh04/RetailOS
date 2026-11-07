package com.retailos.backend;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class AccountSessionTests extends DatabaseTests {
    @Autowired MockMvc mvc; @Autowired AppUserRepository users; @Autowired PasswordEncoder encoder; @Autowired JdbcTemplate jdbc;
    private MockHttpSession login() throws Exception {
        var account=users.saveAndFlush(new AppUserEntity("manager@example.test",encoder.encode("FictionalPass123!")));
        jdbc.update("UPDATE app_users SET role='MANAGER' WHERE id=?",account.getId());
        jdbc.update("INSERT INTO time_entries(user_id,clock_in) VALUES (?,CURRENT_TIMESTAMP)",account.getId());
        return (MockHttpSession)mvc.perform(post("/api/auth/login").with(csrf()).param("username","manager@example.test").param("password","FictionalPass123!")).andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    }
    @Test void roleChangesTakeEffectForExistingSessions() throws Exception {
        var session=login();mvc.perform(get("/api/users").session(session)).andExpect(status().isOk());
        jdbc.update("UPDATE app_users SET role='EMPLOYEE' WHERE email='manager@example.test'");
        mvc.perform(get("/api/users").session(session)).andExpect(status().isForbidden());
    }
    @Test void deactivatedPeopleLoseExistingSessions() throws Exception {
        var session=login();jdbc.update("UPDATE app_users SET active=false WHERE email='manager@example.test'");
        mvc.perform(get("/api/products").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").with(csrf()).param("username","manager@example.test").param("password","FictionalPass123!")).andExpect(status().isUnauthorized());
    }
}
