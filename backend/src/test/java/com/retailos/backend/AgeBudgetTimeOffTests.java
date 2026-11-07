package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.http.MediaType;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc @WithMockUser(username="boss@example.test",roles="BOSS")
class AgeBudgetTimeOffTests extends DatabaseTests {
 @Autowired SchedulingSetup setup;@Autowired WeeklyScheduling weekly;@Autowired TimeOffController timeOff;@Autowired AppUserRepository users;@Autowired JdbcTemplate jdbc;@Autowired MockMvc mvc;
 long boss,manager,dept;List<Long> staff;LocalDate week;
 @BeforeEach void fixtures(){
  week=LocalDate.now(setup.zone()).with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY));
  boss=person("boss@example.test",UserRole.BOSS);manager=person("manager@example.test",UserRole.MANAGER);dept=setup.department(null,"Grocery",1,manager).id();staff=new ArrayList<>();
  for(int i=0;i<8;i++){long id=person("worker"+i+"@example.test",UserRole.EMPLOYEE);staff.add(id);setup.assign(id,List.of(dept));for(int day=1;day<=7;day++)jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (?,?,TIME '09:00',TIME '21:00')",id,day);}
 }
 long person(String email,UserRole role){var p=new AppUserEntity(email,"not-a-login-hash");p.setRole(role);p.setBirthday(LocalDate.of(1995,6,15));p.updateSettings(email,"(555)-010-1234","SYSTEM",100,20);return users.saveAndFlush(p).getId();}
 void as(long id,Runnable work){var old=SecurityContextHolder.getContext().getAuthentication();var u=users.findById(id).orElseThrow();SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(u.getEmail(),null,List.of(new SimpleGrantedAuthority("ROLE_"+u.getRole()))));try{work.run();}finally{SecurityContextHolder.getContext().setAuthentication(old);}}
 void birthday(long id,LocalDate value){var u=users.findById(id).orElseThrow();u.setBirthday(value);users.saveAndFlush(u);jdbc.update("UPDATE app_users SET work_permit_until=? WHERE id=?",week.plusYears(1),id);}
 WeeklyScheduling.Change shift(long id,LocalDate date,LocalTime start,LocalTime end){return new WeeklyScheduling.Change(null,null,id,dept,date,start,end,"",null,null);}
 @Test void enforcesMinimumAndYouthHours(){
  long id=staff.getFirst();assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.save(shift(id,week,LocalTime.of(9,0),LocalTime.NOON)));
  birthday(id,week.minusYears(17));assertDoesNotThrow(()->weekly.save(shift(id,week,LocalTime.of(15,0),LocalTime.of(18,30))));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.save(shift(id,week.plusDays(1),LocalTime.of(15,0),LocalTime.of(19,0))));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.save(shift(id,week.plusDays(2),LocalTime.of(12,0),LocalTime.of(15,30))));
  birthday(id,week.minusYears(15));assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.save(shift(id,week.plusDays(3),LocalTime.of(15,0),LocalTime.of(18,30))));
  assertDoesNotThrow(()->weekly.save(shift(id,week.plusDays(3),LocalTime.of(15,0),LocalTime.of(18,0))));
 }
 @Test void checksCurfewsAndBirthdayBoundary(){
  long id=staff.getFirst();birthday(id,week.minusYears(15));var p=setup.person(id);
  var date=week.plusDays(5);var start=date.atTime(17,0).atZone(setup.zone()).toInstant();var end=date.atTime(21,0).atZone(setup.zone()).toInstant();
  assertFalse(YouthScheduling.errors(p,start,end,240,setup.zone()).isEmpty());
  assertEquals(1080,YouthScheduling.weekMaximum(p,week));
  birthday(id,week.minusYears(18).plusDays(1));assertEquals(17,YouthScheduling.age(setup.person(id),week));assertEquals(18,YouthScheduling.age(setup.person(id),week.plusDays(1)));
  birthday(id,null);assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.save(shift(id,week,LocalTime.of(9,0),LocalTime.of(13,0))));
 }
 @Test void generatesYouthAfternoonsAndRequiresPermits(){
  for(long id:staff){birthday(id,week.minusYears(17));jdbc.update("DELETE FROM availability_windows WHERE user_id=? AND day_of_week<>1",id);}
  jdbc.update("UPDATE app_users SET work_permit_until=NULL WHERE id=?",staff.getFirst());
  var result=weekly.generate(week,List.of(dept),null,false);assertFalse(result.entries().isEmpty());
  for(var e:result.entries()){assertNotEquals(staff.getFirst(),e.userId());assertTrue(CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())<=210);assertFalse(e.startsAt().atZone(setup.zone()).toLocalTime().isBefore(LocalTime.of(15,0)));}
  assertTrue(result.issues().stream().anyMatch(i->i.kind().equals("COVERAGE")));
 }
 @Test void budgetCapsGenerationAndAddsUsefulCoverage(){
  weekly.budget(week,128,null);
  var base=weekly.generate(week,List.of(dept),null,false);long baseline=base.scheduledMinutes();
  weekly.budget(week,160,null);var extra=weekly.generate(week,List.of(dept),null,true);
  assertTrue(extra.scheduledMinutes()>baseline,"Extra hours should create coverage beyond minimums");assertTrue(extra.scheduledMinutes()<=160*60);
  weekly.budget(week,24,null);var tight=weekly.generate(week,List.of(dept),null,true);assertTrue(tight.scheduledMinutes()<=24*60);assertFalse(tight.entries().isEmpty());assertTrue(tight.issues().stream().anyMatch(i->i.kind().equals("COVERAGE")));
  assertTrue(tight.entries().stream().allMatch(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())>=240));
  weekly.budget(week,0,null);assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.publish(week,null,List.of(dept),true));
 }
 @Test void spendsRemainderByExtendingEligibleDraftShifts(){
  for(int day=2;day<=7;day++)jdbc.update("UPDATE store_hours SET closed=TRUE,staff_closed=TRUE WHERE day_of_week=?",day);
  jdbc.update("UPDATE store_hours SET opens_at=TIME '09:00',closes_at=TIME '17:00',staff_ends=TIME '17:00' WHERE day_of_week=1");
  weekly.budget(week,12,null);var result=weekly.generate(week,List.of(dept),null,false);
  assertEquals(720,result.scheduledMinutes(),"Use the remaining budget when an eligible draft shift has room to extend");
  assertTrue(result.issues().stream().noneMatch(i->i.kind().equals("ERROR")));
 }
 @Test void supervisorsCannotChangePreferences() throws Exception {
  String payload="{\"desiredHours\":4,\"availability\":[],\"unavailableDates\":[]}";
  for(String role:List.of("BOSS","MANAGER"))mvc.perform(put("/api/scheduling/people/{id}/availability",staff.getFirst()).with(user(role.equals("BOSS")?"boss@example.test":"manager@example.test").roles(role)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
  mvc.perform(put("/api/scheduling/people/{id}/availability",staff.getFirst()).with(onDuty("worker0@example.test","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isOk());
  mvc.perform(put("/api/scheduling/people/{id}/school-hours",staff.getFirst()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"startsAt\":\"08:00\",\"endsAt\":\"15:00\"}")).andExpect(status().isForbidden());
 }
 @Test void timeOffRequiresFreshCoverageReview(){
  var draft=weekly.save(shift(staff.getFirst(),week,LocalTime.of(9,0),LocalTime.of(13,0)));weekly.publish(week,draft.revision(),List.of(dept),true);
  TimeOffController.Request[] request={null};as(staff.getFirst(),()->request[0]=timeOff.request(new TimeOffController.NewRequest(week,week,"Family plans")));
  assertTrue(setup.available(setup.person(staff.getFirst()),week.atTime(9,0).atZone(setup.zone()).toInstant(),week.atTime(13,0).atZone(setup.zone()).toInstant()),"Pending request must not block availability");
  assertTrue(jdbc.queryForObject("SELECT count(*) FROM staff_notifications",Integer.class)>=2);
  var review=timeOff.review(request[0].id());assertFalse(review.gaps().isEmpty());assertEquals(1,review.affectedShifts());
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->timeOff.decide(request[0].id(),new TimeOffController.Decision(true,review.impactKey(),false)));
  weekly.save(shift(staff.get(1),week,LocalTime.of(9,0),LocalTime.of(13,0)));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->timeOff.decide(request[0].id(),new TimeOffController.Decision(true,review.impactKey(),true)));
  var fresh=timeOff.review(request[0].id());timeOff.decide(request[0].id(),new TimeOffController.Decision(true,fresh.impactKey(),true));
  assertFalse(setup.available(setup.person(staff.getFirst()),week.atTime(9,0).atZone(setup.zone()).toInstant(),week.atTime(13,0).atZone(setup.zone()).toInstant()));
  assertTrue(weekly.published(week).getFirst().calledOut());
 }
 @Test void forecastsRiskBeforeAnyScheduleExists(){
  for(long id:staff)if(id!=staff.getFirst())jdbc.update("DELETE FROM availability_windows WHERE user_id=?",id);
  TimeOffController.Request[] request={null};as(staff.getFirst(),()->request[0]=timeOff.request(new TimeOffController.NewRequest(week,week,"")));
  var review=timeOff.review(request[0].id());assertEquals(0,review.affectedShifts());assertTrue(review.gaps().stream().anyMatch(g->g.schedule().startsWith("Availability estimate")));
 }
 @Test void preventsSelfApprovalAndDatesBypass(){
  TimeOffController.Request[] request={null};as(staff.getFirst(),()->request[0]=timeOff.request(new TimeOffController.NewRequest(week,week,"")));
  as(staff.getFirst(),()->assertThrows(org.springframework.security.access.AccessDeniedException.class,()->timeOff.review(request[0].id())));
  as(staff.getFirst(),()->assertThrows(org.springframework.web.server.ResponseStatusException.class,()->setup.profile(staff.getFirst(),20,setup.person(staff.getFirst()).availability(),List.of(week),null)));
  var review=timeOff.review(request[0].id());timeOff.decide(request[0].id(),new TimeOffController.Decision(false,review.impactKey(),false));
  assertFalse(setup.person(staff.getFirst()).unavailableDates().contains(week));
 }
 @Test void birthdayIsRequiredOnRegistration() throws Exception {
  String base="{\"email\":\"new@example.test\",\"password\":\"FictionalPassword123!\",\"displayName\":\"Alex\",\"phone\":\"5550101234\"";
  for(String date:List.of("",",\"birthday\":\"2999-01-01\""))mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(base+date+"}")).andExpect(status().isBadRequest());
 }
}
