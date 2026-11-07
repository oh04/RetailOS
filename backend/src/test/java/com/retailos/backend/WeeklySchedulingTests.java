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
import org.springframework.security.test.context.support.WithMockUser;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
@WithMockUser(username="boss@example.test",roles="BOSS")
class WeeklySchedulingTests extends DatabaseTests {
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired AppUserRepository users;
    @Autowired SchedulingSetup setup;@Autowired WeeklyScheduling weekly;@Autowired CalloutService callouts;
    long boss,manager,otherManager,dept,otherDept;List<Long> staff=new ArrayList<>();LocalDate week;
    @BeforeEach void fixtures(){
        // This one-department fixture needs a smaller budget than the full demo store.
        jdbc.update("UPDATE store_policy SET default_weekly_hours=160 WHERE id=1");
        week=LocalDate.now(ZoneId.of("America/Los_Angeles")).with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
        boss=person("boss@example.test",UserRole.BOSS);manager=person("manager@example.test",UserRole.MANAGER);otherManager=person("othermanager@example.test",UserRole.MANAGER);
        dept=setup.department(null,"Grocery",1,manager).id();otherDept=setup.department(null,"Dairy",0,otherManager).id();
        for(int i=0;i<8;i++){long id=person("worker"+i+"@example.test",UserRole.EMPLOYEE);staff.add(id);List<SchedulingSetup.Window> windows=new ArrayList<>();for(int d=1;d<=7;d++)windows.add(new SchedulingSetup.Window(d,LocalTime.of(9,0),LocalTime.of(21,0)));profile(id,16,windows,List.of(),List.of(dept));}
    }
    long person(String email,UserRole role){var p=new AppUserEntity(email,"not-a-login-hash");p.setBirthday(LocalDate.of(1995,6,15));p.setRole(role);return users.saveAndFlush(p).getId();}
    void profile(long id,Integer desired,List<SchedulingSetup.Window> windows,List<LocalDate> dates,List<Long> depts){
        if(depts!=null)setup.assign(id,depts);
        var old=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(users.findById(id).orElseThrow().getEmail(),null,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_EMPLOYEE"))));
        try{setup.profile(id,desired,windows,dates,null);}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(old);}
    }
    @Test void generatesDraftsRespectsAvailabilityAndNeedsApproval() throws Exception {
        var result=weekly.generate(week,List.of(dept),null,false);assertFalse(result.entries().isEmpty());
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM shifts",Integer.class));
        for(var entry:result.entries()){
            assertTrue(setup.available(setup.person(entry.userId()),entry.startsAt(),entry.endsAt()));
            assertTrue(CaliforniaBreaks.errors(entry.startsAt(),entry.endsAt(),entry.breaks()).isEmpty());
            assertTrue(CaliforniaBreaks.workMinutes(entry.startsAt(),entry.endsAt(),entry.breaks())<=480);
        }
        assertTrue(result.issues().stream().noneMatch(i->i.kind().equals("ERROR")),result.issues().toString());
        assertTrue(result.issues().stream().noneMatch(i->i.kind().equals("COVERAGE")),"Eight available employees should cover this fixture: "+result.issues());
        var bossAuth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        mvc.perform(get("/api/scheduling/week").with(onDuty("worker0@example.test","EMPLOYEE")).param("week",week.toString())).andExpect(jsonPath("$.entries.length()").value(0));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(bossAuth);
        var published=weekly.publish(week,result.revision(),List.of(dept),true);
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM shifts",Integer.class)>0);
        var own=jdbc.queryForObject("SELECT count(*) FROM shifts WHERE user_id=?",Integer.class,staff.getFirst());
        mvc.perform(get("/api/scheduling/week").with(onDuty("worker0@example.test","EMPLOYEE")).param("week",week.toString())).andExpect(status().isOk()).andExpect(jsonPath("$.entries.length()").value(own));
        assertTrue(published.dirtyDepartments().isEmpty());
    }
    @Test void warnsWhenAvailabilityCannotCoverDemand(){
        for(long id:staff)profile(id,40,List.of(),List.of(),null);
        var result=weekly.generate(week,List.of(dept),null,false);
        assertTrue(result.entries().isEmpty());assertTrue(result.issues().stream().anyMatch(i->i.kind().equals("COVERAGE")));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.publish(week,result.revision(),List.of(dept),false));
    }
    @Test void desiredHoursAreSoftButAvailabilityIsHard(){
        for(long id:staff)profile(id,0,List.of(new SchedulingSetup.Window(1,LocalTime.of(9,0),LocalTime.of(13,0))),List.of(),null);
        var result=weekly.generate(week,List.of(dept),null,false);assertFalse(result.entries().isEmpty());
        assertTrue(result.entries().stream().allMatch(e->e.startsAt().atZone(setup.zone()).toLocalDate().equals(week)&&!e.endsAt().atZone(setup.zone()).toLocalTime().isAfter(LocalTime.of(13,0))));
        assertTrue(result.issues().stream().anyMatch(i->i.kind().equals("COVERAGE")));
    }
    @Test void managersCannotTouchOtherDepartmentsOrPublishWithoutAuthority() throws Exception {
        String request="{\"week\":\""+week+"\",\"departmentIds\":["+otherDept+"]}";
        mvc.perform(post("/api/scheduling/generate").with(onDuty("manager@example.test","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
        mvc.perform(post("/api/scheduling/publish").with(onDuty("worker0@example.test","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isForbidden());
    }
    @Test void editsStayPrivateUntilPosted(){
        var first=weekly.generate(week,List.of(dept),null,false);weekly.publish(week,first.revision(),List.of(dept),true);
        var entry=weekly.week(week).entries().getFirst();long before=jdbc.queryForObject("SELECT count(*) FROM shifts",Long.class);
        weekly.delete(week,entry.id(),weekly.week(week).revision());assertEquals(before,jdbc.queryForObject("SELECT count(*) FROM shifts",Long.class));
    }
    @Test void calloutsAlertOwnersAndSuggestEligibleReplacements(){
        var result=weekly.generate(week,List.of(dept),null,false);weekly.publish(week,result.revision(),List.of(dept),true);
        var posted=weekly.published(week).getFirst();var original=setup.users().findById(posted.userId()).orElseThrow();
        var old=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated(original.getEmail(),null,List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_EMPLOYEE"))));
        CalloutService.Callout callout;try{callout=callouts.report(posted.shiftId(),"Unavailable today");}finally{org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(old);}
        assertTrue(jdbc.queryForObject("SELECT count(*) FROM staff_notifications WHERE callout_id=?",Integer.class,callout.id())>=2);
        var suggestions=callouts.suggestions(callout.id());assertFalse(suggestions.isEmpty());assertTrue(suggestions.stream().noneMatch(r->r.userId()==posted.userId()));
        for(var replacement:suggestions)assertTrue(setup.available(setup.person(replacement.userId()),posted.startsAt(),posted.endsAt()));
        var approved=callouts.replace(callout.id(),suggestions.getFirst().userId());assertEquals("REPLACED",approved.status());
        assertEquals(suggestions.getFirst().userId(),jdbc.queryForObject("SELECT user_id FROM shifts WHERE id=?",Long.class,posted.shiftId()));
    }
    @Test void cannotPublishOutsideAvailabilityEvenAfterAcknowledgingCoverage(){
        var result=weekly.generate(week,List.of(dept),null,false);
        var entry=result.entries().getFirst();profile(entry.userId(),40,List.of(),List.of(),null);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.publish(week,result.revision(),List.of(dept),true));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM shifts",Integer.class));
    }
    @Test void rejectsStaleDraftEdits(){
        var result=weekly.generate(week,List.of(dept),null,false);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,()->weekly.publish(week,result.revision()-1,List.of(dept),true));
    }
    @Test void workersCannotAssignTheirOwnDepartments() throws Exception {
        String profile="{\"desiredHours\":20,\"availability\":[],\"unavailableDates\":[],\"departmentIds\":["+otherDept+"]}";
        mvc.perform(put("/api/scheduling/people/{id}/availability",staff.getFirst()).with(onDuty("worker0@example.test","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(profile)).andExpect(status().isForbidden());
    }
    @Test void automaticallyStaggersSavedShifts(){
        for(int i=0;i<4;i++){
            var result=weekly.week(week);
            weekly.save(new WeeklyScheduling.Change(null,null,staff.get(i),dept,week,LocalTime.of(9,0),LocalTime.of(17,30),"Manual draft",result.revision(),null));
        }
        var before=weekly.week(week);assertEquals(0,overlapMinutes(before.entries()),"Saving shifts should stagger breaks automatically");
        var after=weekly.restagger(week,List.of(dept),before.revision());
        assertEquals(0,overlapMinutes(after.entries()),"Feasible coworker breaks should be separated");
        assertEquals(before.entries().stream().map(e->e.userId()+":"+e.startsAt()+":"+e.endsAt()).toList(),after.entries().stream().map(e->e.userId()+":"+e.startsAt()+":"+e.endsAt()).toList());
        assertTrue(after.entries().stream().allMatch(e->CaliforniaBreaks.errors(e.startsAt(),e.endsAt(),e.breaks()).isEmpty()));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM shifts",Integer.class));
    }
    @Test void preparesExistingPostedBreaksAsDrafts(){
        for(int i=0;i<4;i++){
            var start=week.atTime(9,0).atZone(setup.zone()).toInstant();var end=start.plusSeconds(510*60);
            long shift=jdbc.queryForObject("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) VALUES (?,?,?,?) RETURNING id",Long.class,staff.get(i),dept,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
            for(var pause:CaliforniaBreaks.plan(start,end))jdbc.update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",shift,pause.kind(),java.sql.Timestamp.from(pause.startsAt()),java.sql.Timestamp.from(pause.endsAt()));
        }
        assertTrue(overlapMinutes(weekly.published(week))>0);
        var prepared=weekly.restagger(week,List.of(dept),0L);
        assertEquals(0,overlapMinutes(prepared.entries()));assertTrue(prepared.dirtyDepartments().contains(dept));
        assertTrue(overlapMinutes(weekly.published(week))>0,"Posted shifts must await manager approval");
        var again=weekly.restagger(week,List.of(dept),prepared.revision());assertEquals(prepared.revision(),again.revision(),"No revision churn when already staggered");
        weekly.publish(week,again.revision(),List.of(dept),true);assertEquals(0,overlapMinutes(weekly.published(week)));
    }
    @Test void staggersOpeningAndClosingTeams(){
        jdbc.update("UPDATE departments SET minimum_staff=2 WHERE id=?",dept);
        for(int i=0;i<6;i++){
            var start=week.atTime(i<3?9:12,0).atZone(setup.zone()).toInstant();var end=start.plusSeconds(510*60);
            long shift=jdbc.queryForObject("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) VALUES (?,?,?,?) RETURNING id",Long.class,staff.get(i),dept,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
            for(var pause:CaliforniaBreaks.plan(start,end))jdbc.update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",shift,pause.kind(),java.sql.Timestamp.from(pause.startsAt()),java.sql.Timestamp.from(pause.endsAt()));
        }
        var result=weekly.restagger(week,List.of(dept),0L);
        assertEquals(0,overlapMinutes(result.entries()),"Opening and closing teams should not take breaks together");
        assertTrue(result.entries().stream().allMatch(e->CaliforniaBreaks.errors(e.startsAt(),e.endsAt(),e.breaks()).isEmpty()));
    }
    private int overlapMinutes(List<WeeklyScheduling.Entry> entries){
        int total=0;var start=week.atTime(9,0).atZone(setup.zone()).toInstant();
        for(int offset=0;offset<720;offset+=5){var at=start.plusSeconds(offset*60L);long count=entries.stream().filter(e->e.breaks().stream().anyMatch(p->!at.isBefore(p.startsAt())&&at.isBefore(p.endsAt()))).count();if(count>1)total+=5;}
        return total;
    }
    @Test void pastPublishedShiftsAppearOnce(){
        var date=LocalDate.now(setup.zone()).minusDays(1);var pastWeek=weekly.monday(date);
        var start=date.atTime(9,0).atZone(setup.zone()).toInstant();var end=start.plusSeconds(8*3600);
        jdbc.update("INSERT INTO schedule_weeks(week_start) VALUES (?)",pastWeek);
        jdbc.update("INSERT INTO schedule_department_state(week_start,department_id,dirty) VALUES (?,?,FALSE)",pastWeek,dept);
        long published=jdbc.queryForObject("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) VALUES (?,?,?,?) RETURNING id",Long.class,staff.getFirst(),dept,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
        jdbc.update("INSERT INTO schedule_drafts(week_start,user_id,department_id,starts_at,ends_at,source_shift_id,published) VALUES (?,?,?,?,?,?,TRUE)",pastWeek,staff.getFirst(),dept,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end),published);
        assertEquals(1,weekly.week(pastWeek).entries().size());
    }
}
