package com.retailos.backend;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class WorkforceTests extends DatabaseTests {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired AppUserRepository users;
    long boss,manager,employee,other;
    @BeforeEach void people() {
        boss=person("boss@example.test","BOSS");manager=person("manager@example.test","MANAGER");
        employee=person("employee@example.test","EMPLOYEE");other=person("other@example.test","EMPLOYEE");
    }
    long person(String email,String role) {
        var user=users.saveAndFlush(new AppUserEntity(email,"not-a-login-hash"));
        jdbc.update("UPDATE app_users SET role=?,display_name='Fictional Person',phone='(555)-010-1234' WHERE id=?",role,user.getId());return user.getId();
    }
    private org.springframework.test.web.servlet.request.RequestPostProcessor boss() {return user("boss@example.test").roles("BOSS");}
    private org.springframework.test.web.servlet.request.RequestPostProcessor manager() {return onDuty("manager@example.test","MANAGER");}
    private org.springframework.test.web.servlet.request.RequestPostProcessor worker() {return user("employee@example.test").roles("EMPLOYEE");}
    private String shift(long id,String start,String end) {return "{\"userId\":"+id+",\"startsAt\":\""+start+"\",\"endsAt\":\""+end+"\",\"note\":\"Fictional shift\"}";}
    private void policy() throws Exception {
        mvc.perform(put("/api/workforce/pay-period").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"anchorDate\":\"2030-06-01\",\"lengthDays\":14,\"timeZone\":\"America/Los_Angeles\"}")).andExpect(status().isOk());
    }
    @Test void bossesPromoteAndManagersCannot() throws Exception {
        mvc.perform(patch("/api/users/{id}/role",employee).with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MANAGER\"}")).andExpect(status().isForbidden());
        mvc.perform(patch("/api/users/{id}/role",employee).with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"MANAGER\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("MANAGER"));
        mvc.perform(patch("/api/users/{id}/role",boss).with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"EMPLOYEE\"}")).andExpect(status().isConflict());
    }
    @Test void preservesDeletedAccountHistory() throws Exception {
        mvc.perform(delete("/api/users/{id}",employee).with(manager()).with(csrf())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/{id}",employee).with(boss()).with(csrf())).andExpect(status().isNoContent());
        assertFalse(users.findById(employee).orElseThrow().isActive());
        mvc.perform(get("/api/users").with(manager())).andExpect(jsonPath("$.totalItems").value(3)).andExpect(jsonPath("$.items[0].phone").value("(555)-010-1234"));
        mvc.perform(get("/api/users").with(worker())).andExpect(status().isForbidden());
        mvc.perform(delete("/api/users/{id}",boss).with(boss()).with(csrf())).andExpect(status().isBadRequest());
    }
    @Test void contactsAreOwnerOnly() throws Exception {
        String contact="{\"displayName\":\"New Name\",\"phone\":\"5551234567\"}";
        mvc.perform(put("/api/users/{id}",employee).with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(contact)).andExpect(status().isForbidden());
        mvc.perform(put("/api/users/{id}",manager).with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(contact)).andExpect(status().isForbidden());
        mvc.perform(put("/api/users/{id}",manager).with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(contact)).andExpect(status().isForbidden());
    }
    @Test void legacyWritesCannotBypassDraftApproval() throws Exception {
        mvc.perform(post("/api/workforce/shifts").with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(shift(employee,"2030-06-02T09:00:00","2030-06-02T17:00:00"))).andExpect(status().isConflict());
        mvc.perform(delete("/api/workforce/shifts/1").with(manager()).with(csrf())).andExpect(status().isConflict());
    }
    @Test void legacyReadsStillScopePublishedShifts() throws Exception {
        jdbc.update("INSERT INTO shifts(user_id,starts_at,ends_at) VALUES (?,TIMESTAMPTZ '2030-06-02 09:00:00-07',TIMESTAMPTZ '2030-06-02 17:00:00-07')",employee);
        jdbc.update("INSERT INTO shifts(user_id,starts_at,ends_at) VALUES (?,TIMESTAMPTZ '2030-06-02 09:00:00-07',TIMESTAMPTZ '2030-06-02 17:00:00-07')",manager);
        mvc.perform(get("/api/workforce/shifts").with(worker()).param("from","2030-06-01").param("through","2030-06-15")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].userId").value(employee));
    }
    @Test void clocksInAndOutOnce() throws Exception {
        jdbc.update("INSERT INTO shifts(user_id,starts_at,ends_at) VALUES (?,CURRENT_TIMESTAMP+INTERVAL '1 minute',CURRENT_TIMESTAMP+INTERVAL '4 hours')",employee);
        mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(get("/api/workforce/clock").with(worker())).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(post("/api/workforce/clock-out").with(worker()).with(csrf())).andExpect(status().isOk());
        mvc.perform(post("/api/workforce/clock-out").with(worker()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post("/api/workforce/clock-out").with(worker()).with(csrf()).param("userId",String.valueOf(other))).andExpect(status().isForbidden());
    }
    @Test void bossesSetPeriodsAndHoursAreClipped() throws Exception {
        mvc.perform(put("/api/workforce/pay-period").with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"anchorDate\":\"2030-06-01\",\"lengthDays\":14,\"timeZone\":\"UTC\"}")).andExpect(status().isForbidden());
        policy();
        jdbc.update("INSERT INTO time_entries(user_id,clock_in,clock_out) VALUES (?,TIMESTAMPTZ '2030-06-01 06:00:00+00',TIMESTAMPTZ '2030-06-01 08:00:00+00')",employee);
        mvc.perform(get("/api/workforce/hours").with(worker()).param("on","2030-06-02")).andExpect(status().isOk()).andExpect(jsonPath("$.startDate").value("2030-06-01")).andExpect(jsonPath("$.people.length()").value(1)).andExpect(jsonPath("$.people[0].workedSeconds").value(3600));
        mvc.perform(get("/api/workforce/hours").with(manager()).param("on","2030-06-02")).andExpect(jsonPath("$.people.length()").value(4));
    }
    @Test void unconfiguredCalendarStillReturnsJson() throws Exception {
        mvc.perform(get("/api/workforce/pay-period").with(worker())).andExpect(status().isOk()).andExpect(jsonPath("$.timeZone").value("America/Los_Angeles"));
        mvc.perform(get("/api/workforce/hours").with(worker())).andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(false));
    }
    @Test void daylightSavingHoursUseElapsedTime() throws Exception {
        mvc.perform(put("/api/workforce/pay-period").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"anchorDate\":\"2030-03-10\",\"lengthDays\":7,\"timeZone\":\"America/Los_Angeles\"}")).andExpect(status().isOk());
        jdbc.update("INSERT INTO time_entries(user_id,clock_in,clock_out) VALUES (?,TIMESTAMPTZ '2030-03-10 09:00:00+00',TIMESTAMPTZ '2030-03-10 11:00:00+00')",employee);
        mvc.perform(get("/api/workforce/hours").with(worker()).param("on","2030-03-10")).andExpect(status().isOk()).andExpect(jsonPath("$.people[0].workedSeconds").value(7200));
    }
}
