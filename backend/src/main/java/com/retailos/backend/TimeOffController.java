package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/scheduling/time-off")
public class TimeOffController {
    private final SchedulingSetup setup;private final WeeklyScheduling weekly;
    public TimeOffController(SchedulingSetup setup,WeeklyScheduling weekly){this.setup=setup;this.weekly=weekly;}
    public record Request(long id,long userId,String name,UserRole role,LocalDate startsOn,LocalDate endsOn,String reason,String status){}
    public record NewRequest(LocalDate startsOn,LocalDate endsOn,String reason){}
    public record Gap(String schedule,String department,Instant startsAt,Instant endsAt,int missing){}
    public record Review(Request request,int affectedShifts,List<Gap> gaps,String impactKey){}
    public record Decision(boolean approve,String impactKey,boolean acknowledgeCoverage){}
    private List<Request> all(){return setup.jdbc().query("SELECT t.*,u.display_name,u.role FROM time_off_requests t JOIN app_users u ON u.id=t.user_id ORDER BY t.created_at DESC,t.id DESC",(r,n)->new Request(r.getLong("id"),r.getLong("user_id"),r.getString("display_name"),UserRole.valueOf(r.getString("role")),r.getObject("starts_on",LocalDate.class),r.getObject("ends_on",LocalDate.class),r.getString("reason"),r.getString("status")));}
    private List<Long> departments(long id){return setup.jdbc().query("SELECT department_id FROM employee_departments WHERE user_id=?",(r,n)->r.getLong(1),id);}
    private boolean visible(Request r){return r.userId()==setup.actor().requireId()||setup.actor().isBoss()||setup.actor().isManager()&&r.role()==UserRole.EMPLOYEE&&departments(r.userId()).stream().anyMatch(setup::controls);}
    private Request find(long id){var r=all().stream().filter(v->v.id()==id).findFirst().orElseThrow(()->setup.missing("Request not found"));if(!visible(r))throw new AccessDeniedException("This request is outside your team");return r;}
    private void reviewer(Request r){if(r.userId()==setup.actor().requireId()||!setup.actor().isManager()||!setup.actor().isBoss()&&(r.role()!=UserRole.EMPLOYEE||departments(r.userId()).isEmpty()||!departments(r.userId()).stream().allMatch(setup::controls)))throw new AccessDeniedException("A supervisor controlling all affected departments must review this request; you cannot approve your own");}
    @GetMapping public List<Request> list(){return all().stream().filter(this::visible).limit(200).toList();}
    @PostMapping @Transactional public Request request(@RequestBody NewRequest input){
        if(setup.actor().isBoss())throw setup.bad("Bosses do not need to request time off");
        setup.lock();if(input.startsOn()==null||input.endsOn()==null||input.startsOn().isBefore(LocalDate.now(setup.zone()))||input.endsOn().isBefore(input.startsOn())||java.time.temporal.ChronoUnit.DAYS.between(input.startsOn(),input.endsOn())>30||input.reason()!=null&&input.reason().length()>300)throw setup.bad("Choose today or later, up to 31 days, and a note under 301 characters");
        long own=setup.actor().requireId();if(all().stream().anyMatch(r->r.userId()==own&&Set.of("PENDING","APPROVED").contains(r.status())&&!r.endsOn().isBefore(input.startsOn())&&!r.startsOn().isAfter(input.endsOn())))throw setup.bad("An overlapping request already exists");
        long id=setup.jdbc().queryForObject("INSERT INTO time_off_requests(user_id,starts_on,ends_on,reason) VALUES (?,?,?,?) RETURNING id",Long.class,own,input.startsOn(),input.endsOn(),input.reason()==null?"":input.reason().strip());
        notifySupervisors(own,setup.person(own).name()+" requested time off. Review its coverage impact before deciding.");return find(id);
    }
    private void notifySupervisors(long owner,String message){var departments=setup.person(owner).departmentIds();for(var u:setup.users().findAll())if(u.isActive()&&(u.getRole()==UserRole.BOSS||u.getRole()==UserRole.MANAGER&&setup.departments().stream().anyMatch(d->departments.contains(d.id())&&Objects.equals(d.managerId(),u.getId()))))setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",u.getId(),message);}
    private boolean affected(Request r,WeeklyScheduling.Entry e){var date=e.startsAt().atZone(setup.zone()).toLocalDate();return e.userId()==r.userId()&&!date.isBefore(r.startsOn())&&!date.isAfter(r.endsOn());}
    private int covering(List<WeeklyScheduling.Entry> values,long dept,Instant at){return (int)values.stream().filter(e->e.departmentId()==dept&&!e.calledOut()&&!at.isBefore(e.startsAt())&&at.isBefore(e.endsAt())&&e.breaks().stream().noneMatch(p->!at.isBefore(p.startsAt())&&at.isBefore(p.endsAt()))).count();}
    private Review impact(Request r){
        List<Gap> gaps=new ArrayList<>();Set<String> affected=new HashSet<>();StringBuilder fingerprint=new StringBuilder(r.toString());var people=setup.people();fingerprint.append(people);
        for(var week=weekly.monday(r.startsOn());!week.isAfter(r.endsOn());week=week.plusWeeks(1))for(String scenario:List.of("Posted","Draft")){
            var entries=scenario.equals("Posted")?weekly.published(week):weekly.combined(week);fingerprint.append(scenario).append(entries);
            for(var e:entries)if(affected(r,e)&&!e.calledOut())affected.add(e.userId()+":"+e.startsAt()+":"+e.departmentId());
            var without=entries.stream().filter(e->!affected(r,e)).toList();
            for(var dept:setup.departments()){
                fingerprint.append(dept);
                for(var date=r.startsOn().isAfter(week)?r.startsOn():week;!date.isAfter(r.endsOn())&&date.isBefore(week.plusDays(7));date=date.plusDays(1)){
                    var hours=setup.workingHours().get(date.getDayOfWeek().getValue()-1);fingerprint.append(hours);if(hours.closed())continue;
                    var start=date.atTime(hours.opensAt()).atZone(setup.zone()).toInstant();var end=date.atTime(hours.closesAt()).atZone(setup.zone()).toInstant();Instant gap=null;int prior=0;
                    for(var at=start;!at.isAfter(end);at=at.plusSeconds(300)){
                        int missing=at.equals(end)?0:Math.max(0,dept.minimumStaff()-covering(without,dept.id(),at));
                        if(!at.equals(end)&&covering(entries,dept.id(),at)<=covering(without,dept.id(),at))missing=0;
                        if(missing!=prior){if(gap!=null)gaps.add(new Gap(scenario,dept.name(),gap,at,prior));gap=missing>0?at:null;prior=missing;}
                    }
                }
            }
        }
        // For dates with no shifts planned yet, also show obvious availability shortages.
        for(var date=r.startsOn();!date.isAfter(r.endsOn());date=date.plusDays(1)){
            var entries=weekly.combined(weekly.monday(date));var day=date;var hours=setup.workingHours().get(date.getDayOfWeek().getValue()-1);if(hours.closed())continue;
            for(var dept:setup.departments())if(departments(r.userId()).contains(dept.id())&&entries.stream().noneMatch(e->e.departmentId()==dept.id()&&e.startsAt().atZone(setup.zone()).toLocalDate().equals(day))){
                var start=date.atTime(hours.opensAt()).atZone(setup.zone()).toInstant();var end=date.atTime(hours.closesAt()).atZone(setup.zone()).toInstant();Instant gap=null;int prior=0;
                for(var at=start;!at.isAfter(end);at=at.plusSeconds(300)){
                    int missing=0;if(!at.equals(end)){
                        var time=at;var eligible=people.stream().filter(p->p.role()!=UserRole.BOSS&&p.departmentIds().contains(dept.id())&&eligibleAt(p,time)).toList();
                        int after=(int)eligible.stream().filter(p->p.id()!=r.userId()).count();if(eligible.size()>after)missing=Math.max(0,dept.minimumStaff()-after);
                    }
                    if(missing!=prior){if(gap!=null)gaps.add(new Gap("Availability estimate (no shifts planned)",dept.name(),gap,at,prior));gap=missing>0?at:null;prior=missing;}
                }
            }
        }
        String key;try{key=HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(fingerprint.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        return new Review(r,affected.size(),gaps,key);
    }
    private boolean eligibleAt(SchedulingSetup.Person p,Instant at){var date=at.atZone(setup.zone()).toLocalDate();int age=YouthScheduling.age(p,date);if(age<14||!setup.available(p,at,at.plusSeconds(300)))return false;if(age>=18)return true;var time=at.atZone(setup.zone()).toLocalTime();return p.workPermitUntil()!=null&&!p.workPermitUntil().isBefore(date)&&!time.isBefore(YouthScheduling.earliest(p,date))&&time.plusMinutes(5).compareTo(YouthScheduling.latest(p,date))<=0;}
    @GetMapping("/{id}/impact") @Transactional(readOnly=true) public Review review(@PathVariable long id){var r=find(id);reviewer(r);return impact(r);}
    @PostMapping("/{id}/decision") @Transactional public Request decide(@PathVariable long id,@RequestBody Decision decision){
        setup.lock();var r=find(id);reviewer(r);if(!r.status().equals("PENDING"))throw setup.bad("This request was already decided");
        var review=impact(r);if(!Objects.equals(decision.impactKey(),review.impactKey()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Schedule changed. Review coverage again before deciding");
        if(decision.approve()&&!review.gaps().isEmpty()&&!decision.acknowledgeCoverage())throw setup.bad("Review and acknowledge the coverage gaps before approving");
        setup.jdbc().update("UPDATE time_off_requests SET status=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP WHERE id=?",decision.approve()?"APPROVED":"DENIED",setup.actor().requireId(),id);
        if(decision.approve())for(var week=weekly.monday(r.startsOn());!week.isAfter(r.endsOn());week=week.plusWeeks(1))setup.jdbc().update("UPDATE schedule_weeks SET revision=revision+1 WHERE week_start=?",week);
        setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",r.userId(),"Your time-off request for "+r.startsOn()+" to "+r.endsOn()+" was "+(decision.approve()?"approved.":"denied."));
        notifySupervisors(r.userId(),r.name()+" time off "+(decision.approve()?"approved":"denied")+"; "+review.gaps().size()+" coverage warning(s) reviewed.");
        setup.audit().record("TIME_OFF_REVIEWED","USER",r.userId(),decision.approve()?"Time off approved after coverage review":"Time off denied");return find(id);
    }
    @PostMapping("/{id}/cancel") @Transactional public Request cancel(@PathVariable long id){setup.lock();var r=find(id);if(r.userId()!=setup.actor().requireId()||!r.status().equals("PENDING"))throw setup.bad("Only your own pending requests can be cancelled");setup.jdbc().update("UPDATE time_off_requests SET status='CANCELLED' WHERE id=?",id);return find(id);}
}
