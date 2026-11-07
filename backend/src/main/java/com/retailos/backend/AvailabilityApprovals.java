package com.retailos.backend;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.AccessDeniedException;
@Service
public class AvailabilityApprovals {
 private final SchedulingSetup setup;
 public AvailabilityApprovals(SchedulingSetup setup){this.setup=setup;}
 public record Request(long id,long userId,String name,int desiredHours,String status,List<SchedulingSetup.Window> windows,List<String> affectedShifts){}
 private boolean controls(SchedulingSetup.Person p){return setup.actor().isBoss()||setup.actor().isManager()&&p.role()==UserRole.EMPLOYEE&&!p.departmentIds().isEmpty()&&p.departmentIds().stream().allMatch(setup::controls);}
 @Transactional public SchedulingSetup.Person submit(long id,Integer desired,List<SchedulingSetup.Window> windows,List<LocalDate> dates,List<Long> departments){
  setup.lock();if(setup.actor().requireId()!=id)throw new AccessDeniedException("Only the account owner requests availability changes");var p=setup.person(id);if(p.role()==UserRole.BOSS)throw setup.bad("Bosses do not need availability");if(departments!=null)throw new AccessDeniedException("Use department assignments instead");var sorted=setup.validateProfile(p,desired,windows,dates);
  setup.jdbc().update("UPDATE availability_requests SET status='SUPERSEDED' WHERE user_id=? AND status='PENDING'",id);
  long request=setup.jdbc().queryForObject("INSERT INTO availability_requests(user_id,desired_hours) VALUES (?,?) RETURNING id",Long.class,id,desired);
  for(var w:sorted)setup.jdbc().update("INSERT INTO requested_availability_windows VALUES (?,?,?,?)",request,w.dayOfWeek(),w.startsAt(),w.endsAt());
  for(var recipient:setup.people())if(recipient.id()!=id&&(recipient.role()==UserRole.BOSS||recipient.role()==UserRole.MANAGER&&p.role()==UserRole.EMPLOYEE&&p.departmentIds().stream().anyMatch(dept->setup.departments().stream().anyMatch(d->d.id()==dept&&Objects.equals(d.managerId(),recipient.id())))))setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",recipient.id(),p.name()+" requested an availability change. Review Availability.");
  setup.audit().record("AVAILABILITY_REQUESTED","USER",id,"Pending supervisor approval; approved availability unchanged");return p;
 }
 List<SchedulingSetup.Window> windows(long id){return setup.jdbc().query("SELECT * FROM requested_availability_windows WHERE request_id=? ORDER BY day_of_week,starts_at",(r,n)->new SchedulingSetup.Window(r.getInt("day_of_week"),r.getObject("starts_at",LocalTime.class),r.getObject("ends_at",LocalTime.class)),id);}
 public List<Request> list(){return setup.jdbc().query("SELECT a.id,a.user_id,a.desired_hours,a.status FROM availability_requests a JOIN app_users u ON u.id=a.user_id WHERE a.status='PENDING' AND u.active ORDER BY a.id",(r,n)->{long user=r.getLong(2),id=r.getLong(1);var p=setup.person(user);if(user!=setup.actor().requireId()&&!controls(p))return null;var w=windows(id);List<String> affected=setup.jdbc().query("SELECT starts_at,ends_at FROM shifts WHERE user_id=? AND ends_at>CURRENT_TIMESTAMP ORDER BY starts_at",(row,index)->{var start=row.getTimestamp(1).toInstant().atZone(setup.zone());var end=row.getTimestamp(2).toInstant().atZone(setup.zone());return w.stream().anyMatch(v->v.dayOfWeek()==start.getDayOfWeek().getValue()&&!v.startsAt().isAfter(start.toLocalTime())&&!v.endsAt().isBefore(end.toLocalTime()))?null:start.toLocalDate()+" "+start.toLocalTime()+"–"+end.toLocalTime();},user).stream().filter(Objects::nonNull).toList();return new Request(id,user,p.name(),r.getInt(3),r.getString(4),w,affected);}).stream().filter(Objects::nonNull).toList();}
 @Transactional public void decide(long id,boolean approve){setup.lock();var row=setup.jdbc().query("SELECT user_id,desired_hours,status FROM availability_requests WHERE id=? FOR UPDATE",(r,n)->new Object[]{r.getLong(1),r.getInt(2),r.getString(3)},id).stream().findFirst().orElseThrow(()->setup.missing("Request not found"));long user=(long)row[0];var p=setup.person(user);if(user==setup.actor().requireId()||!controls(p))throw new AccessDeniedException("A supervisor controlling this person must review the request");if(!row[2].equals("PENDING"))throw setup.bad("This request was already reviewed");if(approve)setup.applyAvailability(user,(int)row[1],windows(id));setup.jdbc().update("UPDATE availability_requests SET status=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP WHERE id=?",approve?"APPROVED":"DENIED",setup.actor().requireId(),id);setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",user,"Your availability change was "+(approve?"approved":"denied")+".");setup.audit().record(approve?"AVAILABILITY_APPROVED":"AVAILABILITY_DENIED","USER",user,"Request "+id);}
}
@RestController
@RequestMapping("/api/scheduling/availability-requests")
class AvailabilityApprovalController {
 private final AvailabilityApprovals approvals;AvailabilityApprovalController(AvailabilityApprovals approvals){this.approvals=approvals;}
 @GetMapping public List<AvailabilityApprovals.Request> list(){return approvals.list();}
 public record Decision(boolean approve){}
 @PostMapping("/{id}/decision") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void decide(@PathVariable long id,@RequestBody Decision input){approvals.decide(id,input.approve());}
}
