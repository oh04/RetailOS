package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@RestController
@RequestMapping("/api/scheduling")
public class CoverageFinderController {
 private final SchedulingSetup setup; private final WeeklyScheduling weekly;
 public CoverageFinderController(SchedulingSetup setup,WeeklyScheduling weekly){this.setup=setup;this.weekly=weekly;}
 private void supervisor(){if(!setup.actor().isManager())throw new AccessDeniedException("Supervisor access required");}
 public record Training(long userId,long departmentId){}
 @GetMapping("/training") public List<Training> training(){supervisor();return setup.jdbc().query("SELECT user_id,department_id FROM department_training",(r,n)->new Training(r.getLong(1),r.getLong(2)));}
 public record TrainingChange(boolean trained){}
 @PutMapping("/people/{userId}/training/{departmentId}") @Transactional @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
 public void training(@PathVariable long userId,@PathVariable long departmentId,@RequestBody TrainingChange input){
  supervisor();setup.lock();setup.requireDepartment(departmentId);if(setup.departments().stream().noneMatch(d->d.id()==departmentId))throw setup.missing("Department not found");var person=setup.person(userId);
  if(!setup.canSchedule(person,departmentId))throw new AccessDeniedException("Only a boss can change manager training");
  if(input.trained())setup.jdbc().update("INSERT INTO department_training VALUES (?,?) ON CONFLICT DO NOTHING",userId,departmentId);
  else setup.jdbc().update("DELETE FROM department_training WHERE user_id=? AND department_id=?",userId,departmentId);
  setup.audit().record("TRAINING_UPDATED","USER",userId,"Department "+departmentId+": "+(input.trained()?"trained":"training removed"));
 }
 public record Search(LocalDate date,long departmentId,LocalTime startsAt,LocalTime endsAt,Long sourceShiftId,Long draftId){}
 public record Candidate(long userId,String name,boolean trained,double scheduledHours,int desiredHours){}
 @PostMapping("/coverage-candidates") public List<Candidate> candidates(@RequestBody Search input){
  supervisor();setup.requireDepartment(input.departmentId());if(setup.departments().stream().noneMatch(d->d.id()==input.departmentId()))throw setup.missing("Department not found");
  if(input.date()==null||input.date().isBefore(weekly.today()))throw setup.bad("Choose today or a future date");
  setup.grid(input.startsAt());setup.grid(input.endsAt());if(!input.endsAt().isAfter(input.startsAt()))throw setup.bad("End must follow start");
  var start=instant(input.date(),input.startsAt());var end=instant(input.date(),input.endsAt());if(start.isBefore(Instant.now()))throw setup.bad("Choose a future start time");
  var current=new ArrayList<>(weekly.combined(weekly.monday(input.date())));
  // Exclusions are allowed only for a shift the caller controls; save revalidates everything.
  if(input.sourceShiftId()!=null||input.draftId()!=null){
   var old=current.stream().filter(e->input.sourceShiftId()!=null?Objects.equals(e.shiftId(),input.sourceShiftId()):e.editable()&&e.id()==input.draftId()).findFirst().orElseThrow(()->setup.missing("Shift not found"));
   setup.requireDepartment(old.departmentId());if(!setup.actor().isBoss()&&old.role()!=UserRole.EMPLOYEE)throw new AccessDeniedException("Only bosses edit managers");current.remove(old);
  }
  List<Candidate> result=new ArrayList<>();
  for(var p:setup.people())if(p.role()!=UserRole.BOSS&&setup.canSchedule(p,input.departmentId())){
   var entry=new WeeklyScheduling.Entry(0,null,p.id(),p.name(),p.role(),input.departmentId(),"",start,end,"",false,true,false,CaliforniaBreaks.plan(start,end));
   var proposed=new ArrayList<>(current);proposed.add(entry);
   if(weekly.validateReplacement(entry,proposed).isEmpty())result.add(new Candidate(p.id(),p.name(),weekly.trained(p.id(),input.departmentId()),weekly.paidMinutes(current.stream().filter(e->e.userId()==p.id()).toList())/60.0,p.desiredHours()));
  }
  return result.stream().sorted(Comparator.comparing(Candidate::trained).reversed().thenComparingDouble(c->c.scheduledHours()-c.desiredHours()).thenComparing(Candidate::name)).toList();
 }
 private Instant instant(LocalDate date,LocalTime time){if(setup.zone().getRules().getValidOffsets(date.atTime(time)).size()!=1)throw setup.bad("This time is ambiguous or unavailable due to daylight saving time");return date.atTime(time).atZone(setup.zone()).toInstant();}
 public record EndChange(Instant endsAt,Instant expectedEndsAt){}
 @PutMapping("/shifts/{id}/end") @Transactional public WeeklyScheduling.Week end(@PathVariable long id,@RequestBody EndChange input){
  supervisor();setup.lock();if(input.endsAt()==null)throw setup.bad("Choose an end time");
  var date=setup.jdbc().query("SELECT starts_at FROM shifts WHERE id=? FOR UPDATE",(r,n)->r.getTimestamp(1).toInstant().atZone(setup.zone()).toLocalDate(),id).stream().findFirst().orElseThrow(()->setup.missing("Shift not found"));
  var week=weekly.monday(date);var old=weekly.published(week).stream().filter(e->Objects.equals(e.shiftId(),id)).findFirst().orElseThrow();setup.requireDepartment(old.departmentId());
  if(!setup.actor().isBoss()&&old.role()!=UserRole.EMPLOYEE)throw new AccessDeniedException("Only bosses edit managers");
  if(old.calledOut()||old.startsAt().isAfter(Instant.now())||!old.endsAt().isAfter(Instant.now()))throw setup.bad("Use the draft editor for future shifts; ended shifts are read-only");
  if(!Objects.equals(old.endsAt(),input.expectedEndsAt()))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Shift changed. Refresh before saving");
  if(!input.endsAt().isAfter(Instant.now())||!input.endsAt().atZone(setup.zone()).toLocalDate().equals(date))throw setup.bad("End time must be later today");setup.grid(input.endsAt().atZone(setup.zone()).toLocalTime());
  // Keep every existing break, especially those already elapsed. Never rewrite the past.
  var pauses=new ArrayList<>(old.breaks());
  for(var pause:CaliforniaBreaks.plan(old.startsAt(),input.endsAt()))if(pause.startsAt().isAfter(Instant.now())&&pauses.stream().filter(p->p.kind().equals(pause.kind())).count()<CaliforniaBreaks.plan(old.startsAt(),input.endsAt()).stream().filter(p->p.kind().equals(pause.kind())).count()&&pauses.stream().noneMatch(p->p.startsAt().isBefore(pause.endsAt())&&p.endsAt().isAfter(pause.startsAt())))pauses.add(pause);
  var entry=new WeeklyScheduling.Entry(old.id(),id,old.userId(),old.name(),old.role(),old.departmentId(),old.department(),old.startsAt(),input.endsAt(),old.note(),true,false,false,pauses);
  var values=new ArrayList<>(weekly.combined(week));values.removeIf(e->Objects.equals(e.shiftId(),id));values.add(entry);
  var errors=weekly.validateReplacement(entry,values);if(!errors.isEmpty())throw setup.bad(String.join("; ",errors));
  setup.jdbc().update("UPDATE shifts SET ends_at=? WHERE id=?",java.sql.Timestamp.from(input.endsAt()),id);
  for(var pause:pauses)if(!old.breaks().contains(pause))setup.jdbc().update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",id,pause.kind(),java.sql.Timestamp.from(pause.startsAt()),java.sql.Timestamp.from(pause.endsAt()));
  setup.jdbc().update("UPDATE schedule_drafts SET ends_at=? WHERE source_shift_id=?",java.sql.Timestamp.from(input.endsAt()),id);
  setup.jdbc().update("UPDATE schedule_weeks SET revision=revision+1 WHERE week_start=?",week);
  setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",old.userId(),"Your supervisor adjusted today's shift end. Check your schedule.");
  setup.audit().record("SHIFT_END_CHANGED","SHIFT",id,"Approved end-time change from "+old.endsAt()+" to "+input.endsAt()+"; clock records unchanged");return weekly.week(week);
 }
}
