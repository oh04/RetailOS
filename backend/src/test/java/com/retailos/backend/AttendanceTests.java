package com.retailos.backend;

import java.time.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class AttendanceTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired AppUserRepository users;
 @MockitoBean Clock clock;
 long boss,manager,worker,shift;Instant start=Instant.parse("2030-06-03T16:00:00Z"),end=Instant.parse("2030-06-04T00:30:00Z");
 @BeforeEach void fixtures(){when(clock.instant()).thenReturn(start);boss=person("boss@example.test",UserRole.BOSS);manager=person("manager@example.test",UserRole.MANAGER);worker=person("worker@example.test",UserRole.EMPLOYEE);shift=posted(worker,start,end);}
 long person(String email,UserRole role){var u=new AppUserEntity(email,"not-a-login-hash");u.setRole(role);u.setBirthday(LocalDate.of(1995,6,15));u.updateSettings("Alex Demo","(555)-010-1234","SYSTEM",100,20);return users.saveAndFlush(u).getId();}
 long posted(long id,Instant from,Instant through){return jdbc.queryForObject("INSERT INTO shifts(user_id,starts_at,ends_at) VALUES (?,?,?) RETURNING id",Long.class,id,java.sql.Timestamp.from(from),java.sql.Timestamp.from(through));}
 org.springframework.test.web.servlet.request.RequestPostProcessor worker(){return user("worker@example.test").roles("EMPLOYEE");}
 org.springframework.test.web.servlet.request.RequestPostProcessor boss(){return user("boss@example.test").roles("BOSS");}
 void in(Instant time)throws Exception {when(clock.instant()).thenReturn(time);mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isOk());}
 void out(Instant time)throws Exception {when(clock.instant()).thenReturn(time);mvc.perform(post("/api/workforce/clock-out").with(worker()).with(csrf())).andExpect(status().isOk());}
 org.springframework.test.web.servlet.ResultActions report()throws Exception{return mvc.perform(get("/api/workforce/attendance").with(boss()).param("userId",String.valueOf(worker)).param("from","2030-06-03").param("through","2030-06-03")).andExpect(status().isOk());}
 @Test void opensFiveEarly() throws Exception {
  when(clock.instant()).thenReturn(start.minusSeconds(301));mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isConflict());
  mvc.perform(get("/api/workforce/clock-window").with(worker())).andExpect(status().isOk()).andExpect(jsonPath("$.canClockIn").value(false)).andExpect(jsonPath("$.opensAt").value(start.minusSeconds(300).toString()));
  when(clock.instant()).thenReturn(start.minusSeconds(300));mvc.perform(get("/api/workforce/clock-window").with(worker())).andExpect(jsonPath("$.canClockIn").value(true));
  in(start.minusSeconds(300));assertEquals(shift,jdbc.queryForObject("SELECT scheduled_shift_id FROM time_entries WHERE user_id=?",Long.class,worker));
  assertEquals(start,jdbc.queryForObject("SELECT scheduled_start FROM time_entries WHERE user_id=?",java.sql.Timestamp.class,worker).toInstant());
 }
 @Test void graceBoundary() throws Exception {
  in(start.plusSeconds(300));out(end);report().andExpect(jsonPath("$.rows[0].arrival").value("ON_TIME")).andExpect(jsonPath("$.summary.lateArrivals").value(0));
  jdbc.update("DELETE FROM time_entries WHERE user_id=?",worker);in(start.plusSeconds(301));out(end);report().andExpect(jsonPath("$.rows[0].arrival").value("LATE")).andExpect(jsonPath("$.rows[0].arrivalSeconds").value(301)).andExpect(jsonPath("$.summary.lateArrivals").value(1));
 }
 @Test void tracksDepartures() throws Exception {
  in(start);out(end.minusSeconds(61));report().andExpect(jsonPath("$.summary.earlyOuts").value(1)).andExpect(jsonPath("$.rows[0].departureSeconds").value(-61));
  jdbc.update("DELETE FROM time_entries WHERE user_id=?",worker);in(start);out(end.plusSeconds(1));report().andExpect(jsonPath("$.summary.lateOuts").value(1)).andExpect(jsonPath("$.rows[0].departureSeconds").value(1));
 }
 @Test void groupsBreakPunches() throws Exception {
  in(start);out(start.plusSeconds(3*3600));in(start.plusSeconds(3*3600+1800));
  mvc.perform(get("/api/workforce/clock").with(worker())).andExpect(jsonPath("$[0].arrivalStatus").value("ON_TIME"));
  out(end);report().andExpect(jsonPath("$.rows.length()").value(1)).andExpect(jsonPath("$.rows[0].punches.length()").value(2)).andExpect(jsonPath("$.rows[0].arrival").value("ON_TIME")).andExpect(jsonPath("$.rows[0].departure").value("ON_TIME")).andExpect(jsonPath("$.rows[0].workedSeconds").value(8*3600));
 }
 @Test void keepsSnapshots() throws Exception {
  in(start.plusSeconds(360));out(end.minusSeconds(120));jdbc.update("UPDATE shifts SET starts_at=starts_at+INTERVAL '1 hour',ends_at=ends_at+INTERVAL '1 hour' WHERE id=?",shift);
  report().andExpect(jsonPath("$.rows[0].scheduledStart").value(start.toString())).andExpect(jsonPath("$.rows[0].arrival").value("LATE"));
  jdbc.update("DELETE FROM shifts WHERE id=?",shift);report().andExpect(jsonPath("$.rows.length()").value(1)).andExpect(jsonPath("$.rows[0].departure").value("EARLY"));
 }
 @Test void missingOut() throws Exception {
  in(start);when(clock.instant()).thenReturn(end.plusSeconds(600));report().andExpect(jsonPath("$.rows[0].departure").value("MISSING_CLOCK_OUT")).andExpect(jsonPath("$.summary.missingClockOuts").value(1)).andExpect(jsonPath("$.summary.lateOuts").value(0));
 }
 @Test void postedShiftRequired() throws Exception {
  when(clock.instant()).thenReturn(end);mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isConflict());jdbc.update("DELETE FROM shifts WHERE id=?",shift);
  jdbc.update("INSERT INTO departments(name,minimum_staff) VALUES ('Grocery',1)");jdbc.update("INSERT INTO schedule_weeks(week_start) VALUES (DATE '2030-06-03')");
  jdbc.update("INSERT INTO schedule_drafts(week_start,department_id,user_id,starts_at,ends_at) VALUES (DATE '2030-06-03',1,?,?,?)",worker,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
  when(clock.instant()).thenReturn(start);mvc.perform(post("/api/workforce/clock-in").with(worker()).with(csrf())).andExpect(status().isConflict());
 }
 @Test void checksReportAccess() throws Exception {
  mvc.perform(get("/api/workforce/attendance/people").with(user("manager@example.test").roles("MANAGER"))).andExpect(status().isForbidden());
  mvc.perform(get("/api/workforce/attendance/people").with(onDuty("manager@example.test","MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].id").value(worker));
  mvc.perform(get("/api/workforce/attendance").with(onDuty("manager@example.test","MANAGER")).param("userId",String.valueOf(manager)).param("from","2030-06-03").param("through","2030-06-03")).andExpect(status().isForbidden());
  mvc.perform(get("/api/workforce/attendance/people").with(boss())).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
  mvc.perform(get("/api/workforce/attendance/people").with(onDuty("worker@example.test","EMPLOYEE"))).andExpect(status().isForbidden());
 }
 @Test void excusedAbsences() throws Exception {
  when(clock.instant()).thenReturn(end.plusSeconds(60));jdbc.update("INSERT INTO shift_callouts(shift_id,user_id,starts_at,ends_at,reason) VALUES (?,?,?,?,?)",shift,worker,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end),"Car trouble");
  report().andExpect(jsonPath("$.rows[0].note").value("Callout: Car trouble")).andExpect(jsonPath("$.rows[0].status").value("CALLED_OUT")).andExpect(jsonPath("$.summary.missedShifts").value(0));
  jdbc.update("DELETE FROM shift_callouts");jdbc.update("INSERT INTO time_off_requests(user_id,starts_on,ends_on,status) VALUES (?,DATE '2030-06-03',DATE '2030-06-03','APPROVED')",worker);
  report().andExpect(jsonPath("$.rows[0].status").value("APPROVED_TIME_OFF")).andExpect(jsonPath("$.summary.missedShifts").value(0));
 }
 @Test void notesSupervisorOut() throws Exception {
  in(start);when(clock.instant()).thenReturn(end.minusSeconds(60));mvc.perform(post("/api/workforce/clock-out").with(boss()).with(csrf()).param("userId",String.valueOf(worker))).andExpect(status().isOk());
  report().andExpect(jsonPath("$.rows[0].punches[0].supervisorOut").value(true));jdbc.update("UPDATE time_entries SET scheduled_shift_id=NULL,scheduled_start=NULL,scheduled_end=NULL WHERE user_id=?",worker);
  report().andExpect(jsonPath("$.summary.missedShifts").value(0)).andExpect(jsonPath("$.summary.unlinkedPunches").value(1));
 }
 @Test void keepsCalloutAfterReplacement()throws Exception {
  jdbc.update("INSERT INTO shift_callouts(shift_id,user_id,starts_at,ends_at,reason,status,replacement_user_id) VALUES (?,?,?,?,?,'REPLACED',?)",shift,worker,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end),"Car trouble",manager);
  jdbc.update("UPDATE shifts SET user_id=? WHERE id=?",manager,shift);
  report().andExpect(jsonPath("$.rows.length()").value(1)).andExpect(jsonPath("$.rows[0].status").value("CALLED_OUT")).andExpect(jsonPath("$.rows[0].note").value("Callout: Car trouble")).andExpect(jsonPath("$.summary.missedShifts").value(0));
 }

}
