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
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @AutoConfigureMockMvc
class AvailabilityApprovalTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;
 void fixture()throws Exception{
  mvc.perform(get("/api/health").with(onDuty("boss","BOSS")));mvc.perform(get("/api/health").with(onDuty("manager","MANAGER")));mvc.perform(get("/api/health").with(onDuty("worker","EMPLOYEE")));
  jdbc.update("INSERT INTO departments(name,manager_id) SELECT 'Grocery',id FROM app_users WHERE email='manager'");
  jdbc.update("INSERT INTO employee_departments SELECT u.id,d.id FROM app_users u CROSS JOIN departments d WHERE u.email='worker'");
  jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) SELECT id,1,'09:00','17:00' FROM app_users WHERE email='worker'");
 }
 long submit()throws Exception{long worker=jdbc.queryForObject("SELECT id FROM app_users WHERE email='worker'",Long.class);mvc.perform(put("/api/scheduling/people/"+worker+"/availability").with(onDuty("worker","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"desiredHours\":24,\"availability\":[{\"dayOfWeek\":1,\"startsAt\":\"12:00\",\"endsAt\":\"20:00\"}],\"unavailableDates\":[]}")).andExpect(status().isOk());return jdbc.queryForObject("SELECT id FROM availability_requests WHERE status='PENDING'",Long.class);}
 @Test void pendingThenApprove()throws Exception{fixture();long id=submit();assertEquals("09:00:00",jdbc.queryForObject("SELECT starts_at::text FROM availability_windows",String.class));
  mvc.perform(post("/api/scheduling/availability-requests/"+id+"/decision").with(onDuty("worker","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/scheduling/availability-requests/"+id+"/decision").with(onDuty("manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}")).andExpect(status().isNoContent());assertEquals("12:00:00",jdbc.queryForObject("SELECT starts_at::text FROM availability_windows",String.class));
  mvc.perform(post("/api/scheduling/availability-requests/"+id+"/decision").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}")).andExpect(status().isBadRequest());
 }
 @Test void deniesAndKeepsPrivate()throws Exception{fixture();long id=submit();mvc.perform(get("/api/scheduling/availability-requests").with(onDuty("outsider","EMPLOYEE"))).andExpect(jsonPath("$.length()").value(0));mvc.perform(post("/api/scheduling/availability-requests/"+id+"/decision").with(onDuty("outsider-manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}")).andExpect(status().isForbidden());mvc.perform(post("/api/scheduling/availability-requests/"+id+"/decision").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"approve\":false}")).andExpect(status().isNoContent());assertEquals("09:00:00",jdbc.queryForObject("SELECT starts_at::text FROM availability_windows",String.class));}
 @Test void supersedesEarlierRequest()throws Exception{fixture();submit();submit();assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM availability_requests WHERE status='PENDING'",Integer.class));assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM availability_requests WHERE status='SUPERSEDED'",Integer.class));}
}
