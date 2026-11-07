package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@Service
public class CalloutService {
    private final SchedulingSetup setup;private final WeeklyScheduling scheduling;
    public CalloutService(SchedulingSetup setup,WeeklyScheduling scheduling){this.setup=setup;this.scheduling=scheduling;}
    public record Callout(long id,Long shiftId,long userId,String name,long departmentId,String department,Instant startsAt,Instant endsAt,String reason,String status,Long replacementUserId){}
    private List<Callout> query(String where,Object... args){return setup.jdbc().query("SELECT c.*,u.display_name,u.email,d.name AS department FROM shift_callouts c JOIN app_users u ON u.id=c.user_id LEFT JOIN departments d ON d.id=c.department_id WHERE "+where+" ORDER BY c.id DESC",(r,n)->new Callout(r.getLong("id"),r.getObject("shift_id",Long.class),r.getLong("user_id"),r.getString("display_name").isBlank()?r.getString("email"):r.getString("display_name"),r.getLong("department_id"),r.getString("department"),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("reason"),r.getString("status"),r.getObject("replacement_user_id",Long.class)),args);}
    public List<Callout> list(){return query("c.status IN ('OPEN','ACKNOWLEDGED')").stream().filter(c->setup.actor().isBoss()||(setup.actor().isManager()?setup.controls(c.departmentId()):c.userId()==setup.actor().requireId())).toList();}
    private Callout find(long id){return query("c.id=?",id).stream().findFirst().orElseThrow(()->setup.missing("Callout not found"));}
    @Transactional public Callout report(long shiftId,String note){
        setup.lock();var owner=setup.jdbc().query("SELECT user_id,starts_at,ends_at,department_id FROM shifts WHERE id=? FOR UPDATE",(r,n)->new Object[]{r.getLong(1),r.getTimestamp(2).toInstant(),r.getTimestamp(3).toInstant(),r.getObject(4,Long.class)},shiftId).stream().findFirst().orElseThrow(()->setup.missing("Posted shift not found"));
        if((long)owner[0]!=setup.actor().requireId())throw new AccessDeniedException("You can call out only for your own posted shift");
        if(!((Instant)owner[2]).isAfter(Instant.now()))throw setup.bad("This shift has already ended");
        if(note!=null&&note.length()>300)throw setup.bad("Notes must be at most 300 characters");
        var existing=query("c.shift_id=? AND c.status='OPEN'",shiftId);if(!existing.isEmpty())return existing.getFirst();
        long id=setup.jdbc().queryForObject("INSERT INTO shift_callouts(shift_id,user_id,department_id,starts_at,ends_at,reason) VALUES (?,?,?,?,?,?) RETURNING id",Long.class,shiftId,owner[0],owner[3],java.sql.Timestamp.from((Instant)owner[1]),java.sql.Timestamp.from((Instant)owner[2]),note==null?"":note.strip());
        setup.jdbc().update("INSERT INTO unavailable_dates(user_id,unavailable_date) VALUES (?,?) ON CONFLICT DO NOTHING",owner[0],((Instant)owner[1]).atZone(setup.zone()).toLocalDate());
        String name=setup.person((long)owner[0]).name();
        for(var recipient:setup.users().findAll())if(recipient.isActive()&&(recipient.getRole()==UserRole.BOSS||(recipient.getRole()==UserRole.MANAGER&&setup.departments().stream().anyMatch(d->Objects.equals(d.managerId(),recipient.getId())&&Objects.equals(d.id(),owner[3])))))
            setup.jdbc().update("INSERT INTO staff_notifications(user_id,message,callout_id) VALUES (?,?,?)",recipient.getId(),name+" called out for a posted shift. Review coverage and replacement suggestions.",id);
        setup.audit().record("SHIFT_CALLOUT","SHIFT",shiftId,"Employee reported a callout; manager review required");return find(id);
    }
    public record Replacement(long userId,String name,UserRole role,double scheduledHours,int desiredHours,boolean trained,String explanation){}
    private WeeklyScheduling.Entry proposed(Callout c,SchedulingSetup.Person person){
        Instant start=c.startsAt();if(start.isBefore(Instant.now())){long next=((Instant.now().getEpochSecond()+299)/300)*300;start=Instant.ofEpochSecond(next);}
        var current=scheduling.published(scheduling.monday(c.startsAt().atZone(setup.zone()).toLocalDate())).stream().filter(e->!Objects.equals(e.shiftId(),c.shiftId())).toList();
        int minimum=setup.departments().stream().filter(d->d.id()==c.departmentId()).findFirst().orElseThrow().minimumStaff();
        var pauses=scheduling.stagger(start,c.endsAt(),current,c.departmentId(),minimum);
        return new WeeklyScheduling.Entry(0,null,person.id(),person.name(),person.role(),c.departmentId(),c.department(),start,c.endsAt(),"Approved callout replacement",true,true,false,pauses);
    }
    private void control(Callout c){setup.requireDepartment(c.departmentId());var original=setup.users().findById(c.userId()).orElseThrow();if(!setup.actor().isBoss()&&original.getRole()!=UserRole.EMPLOYEE)throw new AccessDeniedException("Only bosses replace a manager's shift");}
    public List<Replacement> suggestions(long id){
        var c=find(id);control(c);if(!Set.of("OPEN","ACKNOWLEDGED").contains(c.status())||!c.endsAt().isAfter(Instant.now()))return List.of();
        var week=scheduling.monday(c.startsAt().atZone(setup.zone()).toLocalDate());var current=scheduling.published(week);
        List<Replacement> candidates=new ArrayList<>();
        for(var p:setup.people())if(p.id()!=c.userId()&&p.role()!=UserRole.BOSS&&setup.canSchedule(p,c.departmentId())){
            var candidate=proposed(c,p);if(!candidate.endsAt().isAfter(candidate.startsAt()))continue;
            var values=new ArrayList<>(current);values.removeIf(e->Objects.equals(e.shiftId(),c.shiftId()));values.add(candidate);
            if(scheduling.validateReplacement(candidate,values).isEmpty()){
                double hours=current.stream().filter(e->e.userId()==p.id()&&!e.calledOut()).mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum()/60.0;
                candidates.add(new Replacement(p.id(),p.name(),p.role(),hours,p.desiredHours(),scheduling.trained(p.id(),c.departmentId()),"Available for the remaining shift; no overlap or planning-limit conflict"));
            }
        }
        return candidates.stream().sorted(Comparator.comparing(Replacement::trained).reversed().thenComparingDouble((Replacement r)->r.scheduledHours()-r.desiredHours()).thenComparingLong(Replacement::userId)).toList();
    }
    @Transactional public Callout replace(long id,long userId){
        setup.lock();var c=find(id);control(c);if(!Set.of("OPEN","ACKNOWLEDGED").contains(c.status()))throw setup.bad("This callout has already been resolved");
        if(suggestions(id).stream().noneMatch(r->r.userId()==userId))throw setup.bad("That person is no longer eligible. Refresh replacement suggestions");
        var person=setup.person(userId);var replacement=proposed(c,person);
        if(c.shiftId()==null)throw setup.bad("The original posted shift no longer exists");
        setup.jdbc().update("UPDATE shifts SET user_id=?,starts_at=?,ends_at=?,note=? WHERE id=?",userId,java.sql.Timestamp.from(replacement.startsAt()),java.sql.Timestamp.from(replacement.endsAt()),replacement.note(),c.shiftId());
        setup.jdbc().update("DELETE FROM shift_breaks WHERE shift_id=?",c.shiftId());for(var p:replacement.breaks())setup.jdbc().update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",c.shiftId(),p.kind(),java.sql.Timestamp.from(p.startsAt()),java.sql.Timestamp.from(p.endsAt()));
        var draftIds=setup.jdbc().query("SELECT id FROM schedule_drafts WHERE source_shift_id=?",(r,n)->r.getLong(1),c.shiftId());
        for(long draft:draftIds){setup.jdbc().update("UPDATE schedule_drafts SET user_id=?,starts_at=?,ends_at=?,note=?,published=TRUE WHERE id=?",userId,java.sql.Timestamp.from(replacement.startsAt()),java.sql.Timestamp.from(replacement.endsAt()),replacement.note(),draft);setup.jdbc().update("DELETE FROM draft_breaks WHERE draft_id=?",draft);for(var p:replacement.breaks())setup.jdbc().update("INSERT INTO draft_breaks(draft_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",draft,p.kind(),java.sql.Timestamp.from(p.startsAt()),java.sql.Timestamp.from(p.endsAt()));}
        setup.jdbc().update("UPDATE shift_callouts SET status='REPLACED',replacement_user_id=? WHERE id=?",userId,id);
        setup.jdbc().update("INSERT INTO staff_notifications(user_id,message,callout_id) VALUES (?,?,?)",userId,"A manager assigned you an approved replacement shift. Check your posted calendar.",id);
        setup.audit().record("CALLOUT_REPLACED","SHIFT",c.shiftId(),"Manager approved replacement account "+userId);return find(id);
    }
    @Transactional public Callout acknowledge(long id){setup.lock();var c=find(id);control(c);if(c.status().equals("OPEN"))setup.jdbc().update("UPDATE shift_callouts SET status='ACKNOWLEDGED' WHERE id=?",id);setup.audit().record("CALLOUT_ACKNOWLEDGED","SHIFT",c.shiftId()==null?0:c.shiftId(),"Manager acknowledged unfilled callout");return find(id);}
    public record Notification(long id,String message,Long calloutId,boolean seen,Instant createdAt){}
    public List<Notification> notifications(){return setup.jdbc().query("SELECT * FROM staff_notifications WHERE user_id=? ORDER BY id DESC LIMIT 50",(r,n)->new Notification(r.getLong("id"),r.getString("message"),r.getObject("callout_id",Long.class),r.getBoolean("seen"),r.getTimestamp("created_at").toInstant()),setup.actor().requireId());}
    @Transactional public void read(long id){if(setup.jdbc().update("UPDATE staff_notifications SET seen=TRUE WHERE id=? AND user_id=?",id,setup.actor().requireId())==0)throw setup.missing("Notification not found");}
}
