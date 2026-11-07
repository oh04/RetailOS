package com.retailos.backend;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@RestController
public class DailyTeamController {
 private final SchedulingSetup setup;private final WeeklyScheduling weekly;
 public DailyTeamController(SchedulingSetup setup,WeeklyScheduling weekly){this.setup=setup;this.weekly=weekly;}
 public record Status(long userId,boolean clockedIn,Instant lastClockIn,Instant lastClockOut,double workedHours,double projectedHours){}
 @GetMapping("/api/scheduling/daily-status") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public List<Status> status(@RequestParam LocalDate week){
  if(!setup.actor().isManager())throw new AccessDeniedException("Supervisor access required");
  var monday=weekly.monday(week);Instant start=monday.atStartOfDay(setup.zone()).toInstant(),end=monday.plusDays(7).atStartOfDay(setup.zone()).toInstant(),now=Instant.now();
  var entries=weekly.week(week).entries();var result=new ArrayList<Status>();
  for(var person:setup.people()){
   if(person.role()==UserRole.BOSS||!setup.actor().isBoss()&&person.id()!=setup.actor().requireId()&&(person.role()!=UserRole.EMPLOYEE||person.departmentIds().stream().noneMatch(setup::controls)))continue;
   var punches=setup.jdbc().query("SELECT clock_in,clock_out FROM time_entries WHERE user_id=? AND clock_in<? AND coalesce(clock_out,?)>? ORDER BY clock_in",(r,n)->new Instant[]{r.getTimestamp(1).toInstant(),r.getTimestamp(2)==null?null:r.getTimestamp(2).toInstant()},person.id(),java.sql.Timestamp.from(end),java.sql.Timestamp.from(now),java.sql.Timestamp.from(start));
   long worked=0;for(var punch:punches){var a=punch[0].isBefore(start)?start:punch[0];var b=punch[1]==null?now:punch[1];if(b.isAfter(end))b=end;if(b.isAfter(a))worked+=Duration.between(a,b).getSeconds();}
   long future=0;for(var e:entries)if(e.userId()==person.id()&&!e.calledOut()&&e.endsAt().isAfter(now)){Instant a=e.startsAt().isBefore(now)?now:e.startsAt();long seconds=Duration.between(a,e.endsAt()).getSeconds();for(var b:e.breaks())if(b.kind().equals("MEAL")){var left=b.startsAt().isBefore(a)?a:b.startsAt();var right=b.endsAt().isAfter(e.endsAt())?e.endsAt():b.endsAt();if(right.isAfter(left))seconds-=Duration.between(left,right).getSeconds();}future+=Math.max(0,seconds);}
   var latest=setup.jdbc().query("SELECT clock_in,clock_out FROM time_entries WHERE user_id=? ORDER BY clock_in DESC LIMIT 1",(r,n)->new Instant[]{r.getTimestamp(1).toInstant(),r.getTimestamp(2)==null?null:r.getTimestamp(2).toInstant()},person.id());
   var last=latest.isEmpty()?null:latest.getFirst();result.add(new Status(person.id(),last!=null&&last[1]==null,last==null?null:last[0],last==null?null:last[1],worked/3600.0,(worked+future)/3600.0));
  }return result;
 }
}
