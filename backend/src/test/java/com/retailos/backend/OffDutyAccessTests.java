package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class OffDutyAccessTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired AppUserRepository users;@Autowired JdbcTemplate jdbc;
 long boss,manager,worker,other,dept;LocalDate week;
 @BeforeEach void people(){
  week=LocalDate.now(ZoneId.of("America/Los_Angeles")).with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY));
  boss=person("boss@example.test",UserRole.BOSS);manager=person("manager@example.test",UserRole.MANAGER);worker=person("worker@example.test",UserRole.EMPLOYEE);other=person("other@example.test",UserRole.EMPLOYEE);
  dept=jdbc.queryForObject("INSERT INTO departments(name,minimum_staff,manager_id) VALUES ('Grocery',1,?) RETURNING id",Long.class,manager);
  for(long id:List.of(manager,worker,other))assign(id);
  for(long id:List.of(manager,worker))jdbc.update("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) VALUES (?,?,?,?)",id,dept,java.sql.Timestamp.from(week.atTime(9,0).atZone(ZoneId.of("America/Los_Angeles")).toInstant()),java.sql.Timestamp.from(week.atTime(13,0).atZone(ZoneId.of("America/Los_Angeles")).toInstant()));
 }
 long person(String email,UserRole role){var u=new AppUserEntity(email,"not-a-login-hash");u.setRole(role);u.setBirthday(LocalDate.of(1995,6,15));u.updateSettings("Fictional Person","(555)-010-1234","SYSTEM",100,20);return users.saveAndFlush(u).getId();}
 void assign(long id){jdbc.update("INSERT INTO employee_departments VALUES (?,?)",id,dept);for(int d=1;d<=7;d++)jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (?,?,TIME '07:00',TIME '23:00')",id,d);}
 org.springframework.test.web.servlet.request.RequestPostProcessor employee(){return user("worker@example.test").roles("EMPLOYEE");}
 org.springframework.test.web.servlet.request.RequestPostProcessor manager(){return user("manager@example.test").roles("MANAGER");}
 org.springframework.test.web.servlet.request.RequestPostProcessor boss(){return user("boss@example.test").roles("BOSS");}
 @Test void offDutyStaffCannotReadOrWriteStoreOperations() throws Exception {
  for(var auth:List.of(employee(),manager())){
   for(String path:List.of("/api/products","/api/products/export","/api/tasks","/api/users","/api/audit","/api/backroom/priorities","/api/scheduling/notifications"))mvc.perform(get(path).with(auth)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CLOCK_REQUIRED"));
   mvc.perform(post("/api/scheduling/generate").with(auth).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"week\":\""+week+"\"}")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CLOCK_REQUIRED"));
  }
 }
 @Test void offDutyManagerSeesOnlyTheirOwnPersonalInformation() throws Exception {
  mvc.perform(get("/api/scheduling/configuration").with(manager())).andExpect(status().isOk()).andExpect(jsonPath("$.people.length()").value(1)).andExpect(jsonPath("$.people[0].id").value(manager)).andExpect(jsonPath("$.storeHours.length()").value(0)).andExpect(jsonPath("$.departments[0].managerId").isEmpty());
  mvc.perform(get("/api/scheduling/week").with(manager()).param("week",week.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.entries.length()").value(1)).andExpect(jsonPath("$.entries[0].userId").value(manager)).andExpect(jsonPath("$.budgetMinutes").isEmpty()).andExpect(jsonPath("$.dirtyDepartments.length()").value(0));
  jdbc.update("INSERT INTO pay_period_settings(id,anchor_date,length_days,time_zone) VALUES (1,?,14,'America/Los_Angeles')",week);
  mvc.perform(get("/api/workforce/hours").with(manager()).param("on",week.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.people.length()").value(1)).andExpect(jsonPath("$.people[0].userId").value(manager));
  for(long id:List.of(manager,worker))jdbc.update("INSERT INTO time_off_requests(user_id,starts_on,ends_on) VALUES (?,?,?)",id,week,week);
  mvc.perform(get("/api/scheduling/time-off").with(manager())).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].userId").value(manager));
  mvc.perform(get("/api/account/settings").with(manager())).andExpect(status().isOk());
  mvc.perform(post("/api/workforce/clock-out").with(manager()).with(csrf()).param("userId",String.valueOf(worker))).andExpect(status().isForbidden());
 }
 @Test void clockingInGrantsAndClockingOutRevokesOperations() throws Exception {
  jdbc.update("UPDATE shifts SET starts_at=CURRENT_TIMESTAMP+INTERVAL '1 minute',ends_at=CURRENT_TIMESTAMP+INTERVAL '4 hours' WHERE user_id=?",manager);
  mvc.perform(get("/api/workforce/access").with(manager())).andExpect(jsonPath("$.working").value(false));
  mvc.perform(post("/api/workforce/clock-in").with(manager()).with(csrf())).andExpect(status().isOk());
  mvc.perform(get("/api/products").with(manager())).andExpect(status().isOk());
  mvc.perform(get("/api/users").with(manager())).andExpect(status().isOk());
  mvc.perform(post("/api/workforce/clock-out").with(manager()).with(csrf())).andExpect(status().isOk());
  mvc.perform(get("/api/products").with(manager())).andExpect(status().isForbidden());
  mvc.perform(get("/api/workforce/access").with(manager())).andExpect(jsonPath("$.working").value(false));
 }
 @Test void bossesStayUnrestrictedWithoutAClock() throws Exception {
  mvc.perform(get("/api/workforce/access").with(boss())).andExpect(status().isOk()).andExpect(jsonPath("$.working").value(true)).andExpect(jsonPath("$.salaried").value(true));
  mvc.perform(get("/api/products").with(boss())).andExpect(status().isOk());
  mvc.perform(post("/api/workforce/clock-in").with(boss()).with(csrf())).andExpect(status().isBadRequest());
  assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM time_entries WHERE user_id=?",Integer.class,boss));
 }
 String hours(){List<String> values=new ArrayList<>();for(int day=1;day<=7;day++)values.add("{\"dayOfWeek\":"+day+",\"opensAt\":\"09:00\",\"closesAt\":\"21:00\",\"closed\":false,\"staffStarts\":\"07:00\",\"staffEnds\":\"23:00\",\"staffClosed\":false}");return "["+String.join(",",values)+"]";}
 void configureHours() throws Exception {mvc.perform(put("/api/scheduling/store-hours").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(hours())).andExpect(status().isOk());}
 String shift(LocalDate date,String start,String end){return "{\"userId\":"+worker+",\"departmentId\":"+dept+",\"date\":\""+date+"\",\"startsAt\":\""+start+"\",\"endsAt\":\""+end+"\"}";}
 @Test void permitsEarlyAndLateShiftsOnlyInsideBossWorkingWindow() throws Exception {
  jdbc.update("DELETE FROM shifts WHERE user_id=?",worker);
  configureHours();
  mvc.perform(post("/api/scheduling/entries").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(shift(week,"07:00","11:00"))).andExpect(status().isOk());
  mvc.perform(post("/api/scheduling/entries").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(shift(week.plusDays(1),"19:00","23:00"))).andExpect(status().isOk());
  mvc.perform(post("/api/scheduling/entries").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(shift(week.plusDays(2),"06:55","11:00"))).andExpect(status().isBadRequest());
  var u=users.findById(worker).orElseThrow();u.setBirthday(week.minusYears(17));users.saveAndFlush(u);jdbc.update("UPDATE app_users SET work_permit_until=? WHERE id=?",week.plusYears(1),worker);
  mvc.perform(post("/api/scheduling/entries").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(shift(week.plusDays(3),"19:30","23:00"))).andExpect(status().isBadRequest());
 }
 @Test void onlyBossesConfigureWorkingHours() throws Exception {
  mvc.perform(put("/api/scheduling/store-hours").with(onDuty("manager@example.test","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(hours())).andExpect(status().isForbidden());
  mvc.perform(put("/api/scheduling/store-hours").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(hours().replace("07:00","10:00"))).andExpect(status().isBadRequest());
 }
 @Test void generatorIncludesBeforeAndAfterCustomerHours() throws Exception {
  configureHours();for(int i=0;i<8;i++)assign(person("extra"+i+"@example.test",UserRole.EMPLOYEE));
  var response=mvc.perform(post("/api/scheduling/generate").with(boss()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"week\":\""+week+"\",\"departmentIds\":["+dept+"]}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  var starts=com.jayway.jsonpath.JsonPath.<List<String>>read(response,"$.entries[*].startsAt");var ends=com.jayway.jsonpath.JsonPath.<List<String>>read(response,"$.entries[*].endsAt");
  assertTrue(starts.stream().map(Instant::parse).anyMatch(i->i.atZone(ZoneId.of("America/Los_Angeles")).toLocalTime().equals(LocalTime.of(7,0))));assertTrue(ends.stream().map(Instant::parse).anyMatch(i->i.atZone(ZoneId.of("America/Los_Angeles")).toLocalTime().equals(LocalTime.of(23,0))));
 }
}
