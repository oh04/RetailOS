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
class CoverageFinderTests extends DatabaseTests {
 @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc;
 void fixture()throws Exception{
  mvc.perform(get("/api/products").with(onDuty("boss","BOSS")));
  jdbc.update("INSERT INTO app_users(email,password_hash,display_name,birthday) VALUES ('alex','test','Alex','1995-01-01'),('sam','test','Sam','1995-01-01'),('unavailable','test','Unavailable','1995-01-01')");
  jdbc.update("INSERT INTO departments(name) VALUES ('Grocery'),('Dairy')");
  jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) SELECT id,1,'09:00','21:00' FROM app_users WHERE email IN ('alex','sam')");
  jdbc.update("INSERT INTO department_training SELECT id,1 FROM app_users WHERE email='sam'");
 }
 String search="{\"date\":\"2030-06-03\",\"departmentId\":1,\"startsAt\":\"09:00\",\"endsAt\":\"13:00\"}";
 @Test void rankedCoverage()throws Exception{fixture();
  mvc.perform(post("/api/scheduling/coverage-candidates").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(search)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].name").value("Sam")).andExpect(jsonPath("$[0].trained").value(true)).andExpect(jsonPath("$[1].trained").value(false));
  jdbc.update("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) SELECT id,2,'2030-06-03 09:00-07','2030-06-03 13:00-07' FROM app_users WHERE email='sam'");
  mvc.perform(post("/api/scheduling/coverage-candidates").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(search)).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].name").value("Alex"));
 }
 @Test void privateTraining()throws Exception{fixture();
  mvc.perform(get("/api/scheduling/training").with(onDuty("alex","EMPLOYEE"))).andExpect(status().isForbidden());
  mvc.perform(post("/api/scheduling/coverage-candidates").with(onDuty("alex","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(search)).andExpect(status().isForbidden());
  mvc.perform(put("/api/scheduling/people/2/training/1").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"trained\":true}")).andExpect(status().isNoContent());
  assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM department_training WHERE user_id=2 AND department_id=1",Integer.class));
 }
 @Test void crossDepartmentDraft()throws Exception{fixture();
  mvc.perform(post("/api/scheduling/entries").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"date\":\"2030-06-03\",\"departmentId\":1,\"userId\":2,\"startsAt\":\"09:00\",\"endsAt\":\"13:00\",\"revision\":0}")).andExpect(status().isOk()).andExpect(jsonPath("$.entries[0].published").value(false));
  assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM shifts",Integer.class));
  assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM draft_breaks",Integer.class));
 }
 @Test void managerScope()throws Exception{fixture();
  mvc.perform(post("/api/scheduling/coverage-candidates").with(onDuty("manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(search)).andExpect(status().isForbidden());
  mvc.perform(put("/api/scheduling/people/2/training/1").with(onDuty("manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"trained\":true}")).andExpect(status().isForbidden());
 }
 @Test void activeEndKeepsClockHistory()throws Exception{fixture();
  var zone=java.time.ZoneId.of("America/Los_Angeles");var now=java.time.ZonedDateTime.now(zone);var date=now.toLocalDate();
  var start=date.atStartOfDay(zone).toInstant();var oldEnd=date.atTime(23,0).atZone(zone).toInstant();
  // Use an active four-hour shift, skipping only the narrow midnight boundary.
  org.junit.jupiter.api.Assumptions.assumeTrue(now.getHour()>=2&&now.getHour()<20);
  start=java.time.Instant.ofEpochSecond((java.time.Instant.now().getEpochSecond()/300)*300).minusSeconds(3600);oldEnd=start.plusSeconds(4*3600);
  jdbc.update("UPDATE store_hours SET staff_starts='00:00',staff_ends='23:55'");
  jdbc.update("DELETE FROM availability_windows");
  jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (2,?,'00:00','23:55')",date.getDayOfWeek().getValue());
  long id=jdbc.queryForObject("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) VALUES (2,1,?,?) RETURNING id",Long.class,java.sql.Timestamp.from(start),java.sql.Timestamp.from(oldEnd));
  for(var p:CaliforniaBreaks.plan(start,oldEnd))jdbc.update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",id,p.kind(),java.sql.Timestamp.from(p.startsAt()),java.sql.Timestamp.from(p.endsAt()));
  jdbc.update("INSERT INTO time_entries(user_id,clock_in,scheduled_shift_id,scheduled_start,scheduled_end) VALUES (2,?,?,?,?)",java.sql.Timestamp.from(start),id,java.sql.Timestamp.from(start),java.sql.Timestamp.from(oldEnd));
  var newEnd=oldEnd.plusSeconds(1800);
  mvc.perform(put("/api/scheduling/shifts/"+id+"/end").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"endsAt\":\""+newEnd+"\",\"expectedEndsAt\":\""+oldEnd+"\"}")).andExpect(status().isOk());
  assertEquals(newEnd,jdbc.queryForObject("SELECT ends_at FROM shifts WHERE id=?",java.sql.Timestamp.class,id).toInstant());
  assertEquals(oldEnd,jdbc.queryForObject("SELECT scheduled_end FROM time_entries WHERE user_id=2",java.sql.Timestamp.class).toInstant());
 }
}
