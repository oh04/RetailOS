package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class AttendanceService {
 private final JdbcTemplate jdbc;private final CurrentActor actor;private final AppUserRepository users;private final Clock clock;
 public AttendanceService(JdbcTemplate jdbc,CurrentActor actor,AppUserRepository users,Clock clock){this.jdbc=jdbc;this.actor=actor;this.users=users;this.clock=clock;}
 public Instant now(){return clock.instant();}
 public ZoneId zone(){return ZoneId.of("America/Los_Angeles");}
 public record Plan(long id,Instant startsAt,Instant endsAt,String department){}
 private List<Plan> plans(long userId,Instant now){return jdbc.query("SELECT s.*,COALESCE(d.name,'Unassigned') AS department FROM shifts s LEFT JOIN departments d ON d.id=s.department_id WHERE s.user_id=? AND s.ends_at>? AND NOT EXISTS(SELECT 1 FROM shift_callouts c WHERE c.shift_id=s.id AND c.status IN ('OPEN','ACKNOWLEDGED')) AND NOT EXISTS(SELECT 1 FROM time_off_requests t WHERE t.user_id=s.user_id AND t.status='APPROVED' AND (s.starts_at AT TIME ZONE 'America/Los_Angeles')::date BETWEEN t.starts_on AND t.ends_on) ORDER BY s.starts_at,s.id",(r,n)->new Plan(r.getLong("id"),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("department")),userId,java.sql.Timestamp.from(now));}
 public Plan eligible(long userId,Instant now){var eligible=plans(userId,now).stream().filter(p->!now.isBefore(p.startsAt().minusSeconds(300))).toList();if(eligible.size()>1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Overlapping posted shifts require supervisor review before clocking in");if(eligible.isEmpty())throw new ResponseStatusException(HttpStatus.CONFLICT,"Clock in only from 5 minutes before a posted shift until that shift ends");return eligible.getFirst();}
 public String arrivalForShift(long userId,long shiftId,Instant actual,Instant scheduled){var first=jdbc.queryForObject("SELECT min(clock_in) FROM time_entries WHERE user_id=? AND scheduled_shift_id=?",java.sql.Timestamp.class,userId,shiftId);return arrival(first==null?actual:first.toInstant(),scheduled);}
 public record Window(Instant serverTime,Long shiftId,Instant startsAt,Instant endsAt,Instant opensAt,boolean canClockIn,String arrivalStatus,String message){}
 public Window window(){
  var now=now();if(actor.isBoss())return new Window(now,null,null,null,null,false,null,"Bosses are salaried");
  var plans=plans(actor.requireId(),now);var eligible=plans.stream().filter(p->!now.isBefore(p.startsAt().minusSeconds(300))).toList();var p=eligible.isEmpty()?(plans.isEmpty()?null:plans.getFirst()):eligible.getFirst();
  if(p==null)return new Window(now,null,null,null,null,false,null,"No upcoming posted shift. Ask your supervisor to check your schedule.");
  boolean ready=eligible.size()==1&&!actor.isClockedIn();return new Window(now,p.id(),p.startsAt(),p.endsAt(),p.startsAt().minusSeconds(300),ready,arrivalForShift(actor.requireId(),p.id(),now,p.startsAt()),eligible.size()>1?"Overlapping posted shifts need supervisor review":ready?"You can clock in now":"Clock-in opens 5 minutes before your posted shift");
 }
 public static String arrival(Instant actual,Instant scheduled){return actual.isAfter(scheduled.plusSeconds(300))?"LATE":actual.isBefore(scheduled)?"EARLY":"ON_TIME";}
 public static String departure(Instant actual,Instant scheduled){return actual.isBefore(scheduled)?"EARLY":actual.isAfter(scheduled)?"LATE":"ON_TIME";}
 public record Person(long id,String displayName,String email,UserRole role,boolean active){}
 private void requireSupervisor(){if(!actor.isManager())throw new AccessDeniedException("Clocked-in supervisor permission required");}
 public List<Person> people(){requireSupervisor();return users.findAll(org.springframework.data.domain.Sort.by("id")).stream().filter(u->u.getRole()==UserRole.EMPLOYEE||actor.isBoss()&&u.getRole()==UserRole.MANAGER).map(u->new Person(u.getId(),u.getDisplayName(),u.getEmail(),u.getRole(),u.isActive())).toList();}
 public record Segment(long id,Instant clockIn,Instant clockOut,boolean supervisorOut){}
 public record Row(Long shiftId,Instant scheduledStart,Instant scheduledEnd,String department,Instant clockIn,Instant clockOut,String status,String arrival,String departure,long arrivalSeconds,long departureSeconds,long workedSeconds,List<Segment> punches,String note){}
 public record Summary(int shifts,int lateArrivals,int earlyOuts,int lateOuts,int missedShifts,int missingClockOuts,int unlinkedPunches){}
 public record Report(Person person,LocalDate from,LocalDate through,String timeZone,Instant asOf,Summary summary,List<Row> rows){}
 private record Punch(long id,Long shiftId,Instant start,Instant end,String department,Instant in,Instant out,Long outBy){}
 private List<Punch> punches(long id,Instant start,Instant end){return jdbc.query("SELECT * FROM time_entries WHERE user_id=? AND ((scheduled_start>=? AND scheduled_start<?) OR (scheduled_shift_id IS NULL AND clock_in>=? AND clock_in<?)) ORDER BY clock_in,id",(r,n)->new Punch(r.getLong("id"),r.getObject("scheduled_shift_id",Long.class),instant(r,"scheduled_start"),instant(r,"scheduled_end"),r.getString("scheduled_department"),instant(r,"clock_in"),instant(r,"clock_out"),r.getObject("clock_out_by",Long.class)),id,java.sql.Timestamp.from(start),java.sql.Timestamp.from(end),java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));}
 private static Instant instant(java.sql.ResultSet r,String name)throws java.sql.SQLException {var value=r.getTimestamp(name);return value==null?null:value.toInstant();}
 public Report report(long userId,LocalDate from,LocalDate through){
  requireSupervisor();var person=people().stream().filter(p->p.id()==userId).findFirst().orElseThrow(()->new AccessDeniedException("Bosses report on employees and managers; managers report only on employees"));
  if(from==null||through==null||through.isBefore(from)||java.time.temporal.ChronoUnit.DAYS.between(from,through)>365)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a date range of at most 366 days");
  var now=now();var first=from.atStartOfDay(zone()).toInstant();var last=through.plusDays(1).atStartOfDay(zone()).toInstant();var punches=punches(userId,first,last);var groups=new LinkedHashMap<String,List<Punch>>();
  for(var punch:punches)groups.computeIfAbsent(punch.shiftId()==null?"unlinked-"+punch.id():"shift-"+punch.shiftId(),k->new ArrayList<>()).add(punch);
  List<Row> rows=new ArrayList<>();Set<Long> linked=new HashSet<>();
  for(var group:groups.values()){
   var p=group.getFirst();var in=group.stream().map(Punch::in).min(Instant::compareTo).orElseThrow();boolean open=group.stream().anyMatch(v->v.out()==null);var out=open?null:group.stream().map(Punch::out).max(Instant::compareTo).orElseThrow();
   long worked=group.stream().mapToLong(v->Math.max(0,Duration.between(v.in(),v.out()==null?now:v.out()).getSeconds())).sum();
   String arrival=p.start()==null?"UNKNOWN":arrival(in,p.start()),departure=p.end()==null?"UNKNOWN":out==null?(now.isAfter(p.end())?"MISSING_CLOCK_OUT":"IN_PROGRESS"):departure(out,p.end());
   rows.add(new Row(p.shiftId(),p.start(),p.end(),p.department(),in,out,p.shiftId()==null?"UNLINKED":open?"OPEN":"WORKED",arrival,departure,p.start()==null?0:Duration.between(p.start(),in).getSeconds(),out==null||p.end()==null?0:Duration.between(p.end(),out).getSeconds(),worked,group.stream().map(v->new Segment(v.id(),v.in(),v.out(),v.outBy()!=null&&v.outBy()!=userId)).toList(),p.shiftId()==null?"Historical punch without a saved schedule; attendance cannot be classified":""));
   if(p.shiftId()!=null)linked.add(p.shiftId());
  }
  jdbc.query("SELECT s.*,COALESCE(d.name,'Unassigned') AS department,EXISTS(SELECT 1 FROM shift_callouts c WHERE c.shift_id=s.id AND c.status IN ('OPEN','ACKNOWLEDGED','REPLACED') AND c.user_id=s.user_id) AS called_out,EXISTS(SELECT 1 FROM time_off_requests t WHERE t.user_id=s.user_id AND t.status='APPROVED' AND (s.starts_at AT TIME ZONE 'America/Los_Angeles')::date BETWEEN t.starts_on AND t.ends_on) AS time_off FROM shifts s LEFT JOIN departments d ON d.id=s.department_id WHERE s.user_id=? AND s.starts_at>=? AND s.starts_at<? ORDER BY s.starts_at,s.id",(org.springframework.jdbc.core.RowCallbackHandler)r->{
   long id=r.getLong("id");if(linked.contains(id))return;var start=instant(r,"starts_at");var end=instant(r,"ends_at");boolean historical=punches.stream().anyMatch(p->p.shiftId()==null&&p.in().isBefore(end)&&(p.out()==null||p.out().isAfter(start.minusSeconds(300))));
   String status=r.getBoolean("time_off")?"APPROVED_TIME_OFF":r.getBoolean("called_out")?"CALLED_OUT":historical?"REVIEW_UNLINKED_PUNCH":!now.isBefore(end)?"MISSED":now.isAfter(start.plusSeconds(300))?"NOT_CLOCKED_IN":"UPCOMING";
   rows.add(new Row(id,start,end,r.getString("department"),null,null,status,"—","—",0,0,0,List.of(),historical?"An unlinked punch overlaps this shift; review before classifying attendance":""));
  },userId,java.sql.Timestamp.from(first),java.sql.Timestamp.from(last));
  jdbc.query("SELECT c.*,COALESCE(d.name,'Unassigned') AS department FROM shift_callouts c LEFT JOIN departments d ON d.id=c.department_id WHERE c.user_id=? AND c.starts_at>=? AND c.starts_at<? ORDER BY c.id",(org.springframework.jdbc.core.RowCallbackHandler)r->{
   Long id=r.getObject("shift_id",Long.class);var start=instant(r,"starts_at");var end=instant(r,"ends_at");String note="Callout: "+(r.getString("reason").isBlank()?"No note supplied":r.getString("reason"));
   for(int i=0;i<rows.size();i++){var row=rows.get(i);if(id!=null&&Objects.equals(row.shiftId(),id)||id==null&&Objects.equals(row.scheduledStart(),start)&&Objects.equals(row.scheduledEnd(),end)){
       rows.set(i,new Row(row.shiftId(),row.scheduledStart(),row.scheduledEnd(),row.department(),row.clockIn(),row.clockOut(),row.status(),row.arrival(),row.departure(),row.arrivalSeconds(),row.departureSeconds(),row.workedSeconds(),row.punches(),row.note().isBlank()?note:row.note()+" · "+note));return;
   }}
   rows.add(new Row(id,start,end,r.getString("department"),null,null,"CALLED_OUT","—","—",0,0,0,List.of(),note));
  },userId,java.sql.Timestamp.from(first),java.sql.Timestamp.from(last));
  rows.sort(Comparator.comparing(r->r.scheduledStart()==null?r.clockIn():r.scheduledStart()));
  var summary=new Summary((int)rows.stream().filter(r->r.scheduledStart()!=null).count(),(int)rows.stream().filter(r->r.arrival().equals("LATE")).count(),(int)rows.stream().filter(r->r.departure().equals("EARLY")).count(),(int)rows.stream().filter(r->r.departure().equals("LATE")).count(),(int)rows.stream().filter(r->r.status().equals("MISSED")).count(),(int)rows.stream().filter(r->r.departure().equals("MISSING_CLOCK_OUT")).count(),(int)rows.stream().filter(r->r.status().equals("UNLINKED")).count());
  return new Report(person,from,through,zone().getId(),now,summary,rows);
 }
}
