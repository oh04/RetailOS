package com.retailos.backend;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.retailos.backend.CaliforniaBreaks.*;

@Service
public class WeeklyScheduling {
    final SchedulingSetup setup;
    public WeeklyScheduling(SchedulingSetup setup){this.setup=setup;}
    public record Entry(long id,Long shiftId,long userId,String name,UserRole role,long departmentId,String department,Instant startsAt,Instant endsAt,String note,boolean published,boolean editable,boolean calledOut,List<Pause> breaks){}
    public record Issue(String kind,long departmentId,String department,String message,Instant startsAt,Instant endsAt){}
    public record Week(LocalDate weekStart,long revision,String timeZone,List<Entry> entries,List<Issue> issues,List<Long> dirtyDepartments,Integer budgetMinutes,long scheduledMinutes){}
    public LocalDate monday(LocalDate date){return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));}
    public LocalDate today(){return LocalDate.now(setup.zone());}
    private Instant instant(LocalDate date,LocalTime time){if(setup.zone().getRules().getValidOffsets(date.atTime(time)).size()!=1)throw setup.bad("A selected time is ambiguous or unavailable because of daylight saving time");return date.atTime(time).atZone(setup.zone()).toInstant();}
    private List<Pause> pauses(long id,boolean draft){return setup.jdbc().query("SELECT kind,starts_at,ends_at FROM "+(draft?"draft_breaks":"shift_breaks")+" WHERE "+(draft?"draft_id":"shift_id")+"=? ORDER BY starts_at",(r,n)->new Pause(r.getString(1),r.getTimestamp(2).toInstant(),r.getTimestamp(3).toInstant()),id);}
    List<Entry> published(LocalDate week){
        Instant start=week.atStartOfDay(setup.zone()).toInstant(),end=week.plusDays(7).atStartOfDay(setup.zone()).toInstant();
        return setup.jdbc().query("SELECT s.*,u.display_name,u.email,u.role,d.name AS department,EXISTS(SELECT 1 FROM shift_callouts c WHERE c.shift_id=s.id AND c.status IN ('OPEN','ACKNOWLEDGED')) AS called_out,EXISTS(SELECT 1 FROM time_off_requests t WHERE t.user_id=s.user_id AND t.status='APPROVED' AND (s.starts_at AT TIME ZONE 'America/Los_Angeles')::date BETWEEN t.starts_on AND t.ends_on) AS time_off FROM shifts s JOIN app_users u ON u.id=s.user_id LEFT JOIN departments d ON d.id=s.department_id WHERE s.starts_at>=? AND s.starts_at<? ORDER BY s.starts_at,s.id",(r,n)->new Entry(r.getLong("id"),r.getLong("id"),r.getLong("user_id"),r.getString("display_name").isBlank()?r.getString("email"):r.getString("display_name"),UserRole.valueOf(r.getString("role")),r.getLong("department_id"),r.getString("department")==null?"Unassigned":r.getString("department"),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getBoolean("time_off")?"Approved time off":r.getString("note"),true,false,r.getBoolean("called_out")||r.getBoolean("time_off"),pauses(r.getLong("id"),false)),java.sql.Timestamp.from(start),java.sql.Timestamp.from(end));
    }
    List<Entry> drafts(LocalDate week){return setup.jdbc().query("SELECT e.*,u.display_name,u.email,u.role,d.name AS department,EXISTS(SELECT 1 FROM shift_callouts c WHERE c.shift_id=e.source_shift_id AND c.status IN ('OPEN','ACKNOWLEDGED')) AS called_out,EXISTS(SELECT 1 FROM time_off_requests t WHERE t.user_id=e.user_id AND t.status='APPROVED' AND (e.starts_at AT TIME ZONE 'America/Los_Angeles')::date BETWEEN t.starts_on AND t.ends_on) AS time_off FROM schedule_drafts e JOIN app_users u ON u.id=e.user_id JOIN departments d ON d.id=e.department_id WHERE e.week_start=? ORDER BY e.starts_at,e.id",(r,n)->{
        long id=r.getLong("id"),dept=r.getLong("department_id");var role=UserRole.valueOf(r.getString("role"));
        return new Entry(id,r.getObject("source_shift_id",Long.class),r.getLong("user_id"),r.getString("display_name").isBlank()?r.getString("email"):r.getString("display_name"),role,dept,r.getString("department"),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getBoolean("time_off")?"Approved time off":r.getString("note"),r.getBoolean("published"),setup.controls(dept)&&(setup.actor().isBoss()||role==UserRole.EMPLOYEE),r.getBoolean("called_out")||r.getBoolean("time_off"),pauses(id,true));
    },week);}
    private Set<Long> staged(LocalDate week){return new HashSet<>(setup.jdbc().query("SELECT department_id FROM schedule_department_state WHERE week_start=?",(r,n)->r.getLong(1),week));}
    public List<Entry> combined(LocalDate week){var staged=staged(week);var values=new ArrayList<Entry>(drafts(week).stream().filter(e->!e.startsAt().isBefore(Instant.now())).toList());for(var entry:published(week))if(!staged.contains(entry.departmentId())||entry.startsAt().isBefore(Instant.now()))values.add(entry);return values;}
    @Transactional(readOnly=true) public Week week(LocalDate date){
        LocalDate week=monday(date);long revision=revision(week);var dirty=setup.jdbc().query("SELECT department_id FROM schedule_department_state WHERE week_start=? AND dirty",(r,n)->r.getLong(1),week);
        if(!setup.actor().isManager())return new Week(week,revision,setup.zone().getId(),published(week).stream().filter(e->e.userId()==setup.actor().requireId()).toList(),List.of(),List.of(),null,paidMinutes(published(week).stream().filter(e->e.userId()==setup.actor().requireId()).toList()));
        var values=new ArrayList<Entry>();
        Set<Long> own=new HashSet<>();for(var d:setup.departments())if(setup.controls(d.id()))own.add(d.id());
        var staged=staged(week);
        for(var e:drafts(week))if(own.contains(e.departmentId())&&!e.startsAt().isBefore(Instant.now()))values.add(e);
        for(var e:published(week))if(!own.contains(e.departmentId())||!staged.contains(e.departmentId())||e.startsAt().isBefore(Instant.now()))values.add(e);
        return new Week(week,revision,setup.zone().getId(),values,issues(week,combined(week)).stream().filter(i->own.contains(i.departmentId())).toList(),dirty.stream().filter(own::contains).toList(),budgetMinutes(week),paidMinutes(combined(week)));
    }
    public boolean trained(long userId,long departmentId){return setup.jdbc().queryForObject("SELECT count(*) FROM department_training WHERE user_id=? AND department_id=?",Integer.class,userId,departmentId)>0;}
    public Integer budgetMinutes(LocalDate week){return setup.jdbc().query("SELECT budget_minutes FROM schedule_weeks WHERE week_start=?",(r,n)->r.getObject(1,Integer.class),week).stream().filter(Objects::nonNull).findFirst().orElseGet(()->setup.jdbc().queryForObject("SELECT default_weekly_hours*60 FROM store_policy WHERE id=1",Integer.class));}
    public long paidMinutes(List<Entry> values){return values.stream().filter(e->!e.calledOut()).mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum();}
    @Transactional public Week budget(LocalDate date,Integer hours,Long expected){setup.requireBoss();if(date==null||hours==null||hours<0||hours>10000)throw setup.bad("Choose a week and a labor budget from 0 to 10,000 hours");LocalDate week=monday(date);begin(week,expected);setup.jdbc().update("UPDATE schedule_weeks SET budget_minutes=? WHERE week_start=?",hours*60,week);bump(week);return week(week);}
    long revision(LocalDate week){return setup.jdbc().query("SELECT revision FROM schedule_weeks WHERE week_start=?",(r,n)->r.getLong(1),week).stream().findFirst().orElse(0L);}
    private void begin(LocalDate week,Long expected){setup.lock();if(week.isBefore(monday(today())))throw setup.bad("Past weeks are read-only");setup.jdbc().update("INSERT INTO schedule_weeks(week_start,budget_minutes) SELECT ?,default_weekly_hours*60 FROM store_policy WHERE id=1 ON CONFLICT DO NOTHING",week);if(expected!=null&&expected!=revision(week))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"This week changed. Reload before saving");}
    private void bump(LocalDate week){setup.jdbc().update("UPDATE schedule_weeks SET revision=revision+1 WHERE week_start=?",week);}
    private void stage(LocalDate week,long dept){
        if(staged(week).contains(dept))return;
        setup.jdbc().update("INSERT INTO schedule_department_state(week_start,department_id,dirty) VALUES (?,?,FALSE)",week,dept);
        for(var e:published(week))if(e.departmentId()==dept&&!e.startsAt().isBefore(Instant.now())&&!e.calledOut())insert(week,e,true);
    }
    private long insert(LocalDate week,Entry e,boolean published){
        long id=setup.jdbc().queryForObject("INSERT INTO schedule_drafts(week_start,department_id,user_id,starts_at,ends_at,note,source_shift_id,published) VALUES (?,?,?,?,?,?,?,?) RETURNING id",Long.class,week,e.departmentId(),e.userId(),java.sql.Timestamp.from(e.startsAt()),java.sql.Timestamp.from(e.endsAt()),e.note(),e.shiftId(),published);
        savePauses(id,e.breaks());return id;
    }
    private void savePauses(long id,List<Pause> pauses){setup.jdbc().update("DELETE FROM draft_breaks WHERE draft_id=?",id);for(var p:pauses)setup.jdbc().update("INSERT INTO draft_breaks(draft_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",id,p.kind(),java.sql.Timestamp.from(p.startsAt()),java.sql.Timestamp.from(p.endsAt()));}
    private void dirty(LocalDate week,long dept){setup.jdbc().update("UPDATE schedule_department_state SET dirty=TRUE WHERE week_start=? AND department_id=?",week,dept);}
    public record Change(Long id,Long sourceShiftId,long userId,long departmentId,LocalDate date,LocalTime startsAt,LocalTime endsAt,String note,Long revision,List<Pause> breaks){}
    @Transactional public Week save(Change request){
        if(!setup.actor().isManager())throw new org.springframework.security.access.AccessDeniedException("Manager permission required");
        if(request.date()==null||request.date().isBefore(today()))throw setup.bad("Choose today or a future date");setup.grid(request.startsAt());setup.grid(request.endsAt());
        LocalDate week=monday(request.date());begin(week,request.revision());setup.requireDepartment(request.departmentId());
        var person=setup.person(request.userId());if(!setup.canSchedule(person,request.departmentId()))throw new org.springframework.security.access.AccessDeniedException("Choose a person assigned to a department you control");
        if(!request.endsAt().isAfter(request.startsAt()))throw setup.bad("Shift ends must be later on the same day");
        stage(week,request.departmentId());
        Long id=request.id();
        if(id==null&&request.sourceShiftId()!=null){
            var source=published(week).stream().filter(e->Objects.equals(e.shiftId(),request.sourceShiftId())).findFirst().orElseThrow(()->setup.missing("Published shift not found"));
            if(source.departmentId()!=0)setup.requireDepartment(source.departmentId());else if(!setup.actor().isBoss())throw new org.springframework.security.access.AccessDeniedException("Only bosses can assign legacy shifts");
            if(!setup.actor().isBoss()&&source.role()!=UserRole.EMPLOYEE)throw new org.springframework.security.access.AccessDeniedException("Only bosses edit managers");
            id=drafts(week).stream().filter(e->Objects.equals(e.shiftId(),request.sourceShiftId())).map(Entry::id).findFirst().orElse(null);
        }
        Entry previous=null;
        if(id!=null){long value=id;previous=drafts(week).stream().filter(e->e.id()==value).findFirst().orElseThrow(()->setup.missing("Draft shift not found"));setup.requireDepartment(previous.departmentId());if(!setup.actor().isBoss()&&previous.role()!=UserRole.EMPLOYEE)throw new org.springframework.security.access.AccessDeniedException("Only bosses edit managers");}
        Instant start=instant(request.date(),request.startsAt()),end=instant(request.date(),request.endsAt());
        if(start.isBefore(Instant.now()))throw setup.bad("Past shifts are read-only");
        var others=combined(week).stream().filter(e->request.sourceShiftId()==null||!Objects.equals(e.shiftId(),request.sourceShiftId())).filter(e->request.id()==null||e.id()!=request.id()).toList();
        int minimum=setup.departments().stream().filter(d->d.id()==request.departmentId()).findFirst().orElseThrow().minimumStaff();
        var breaks=request.breaks()==null?stagger(start,end,others,request.departmentId(),minimum):request.breaks();if(breaks.size()>10)throw setup.bad("Too many breaks");
        for(var pause:breaks){if(pause==null||pause.kind()==null||pause.startsAt()==null||pause.endsAt()==null)throw setup.bad("Break type and times are required");setup.grid(pause.startsAt().atZone(setup.zone()).toLocalTime());setup.grid(pause.endsAt().atZone(setup.zone()).toLocalTime());}
        var entry=new Entry(id==null?0:id,previous==null?request.sourceShiftId():previous.shiftId(),person.id(),person.name(),person.role(),request.departmentId(),"",start,end,request.note()==null?"":request.note().strip(),false,true,false,breaks);
        if(entry.note().length()>500)throw setup.bad("Notes must be at most 500 characters");
        var proposed=new ArrayList<>(combined(week));Entry previousEntry=previous;proposed.removeIf(e->(previousEntry!=null&&e.id()==previousEntry.id()&&e.departmentId()==previousEntry.departmentId())||(entry.shiftId()!=null&&Objects.equals(e.shiftId(),entry.shiftId())));proposed.add(entry);
        var errors=entryErrors(entry,proposed);if(!errors.isEmpty())throw setup.bad(String.join("; ",errors));
        if(id==null)insert(week,entry,false);else{setup.jdbc().update("UPDATE schedule_drafts SET department_id=?,user_id=?,starts_at=?,ends_at=?,note=?,published=FALSE WHERE id=?",entry.departmentId(),entry.userId(),java.sql.Timestamp.from(start),java.sql.Timestamp.from(end),entry.note(),id);savePauses(id,breaks);}
        if(previous!=null)dirty(week,previous.departmentId());dirty(week,request.departmentId());bump(week);setup.audit().record("SCHEDULE_DRAFT_EDITED","USER",person.id(),"Draft shift changed; not published");return restagger(week,List.of(request.departmentId()),null);
    }
    @Transactional public Week delete(LocalDate date,long id,long expected){LocalDate week=monday(date);begin(week,expected);var entry=drafts(week).stream().filter(e->e.id()==id).findFirst().orElseThrow(()->setup.missing("Draft shift not found"));setup.requireDepartment(entry.departmentId());if(!setup.actor().isBoss()&&entry.role()!=UserRole.EMPLOYEE)throw new org.springframework.security.access.AccessDeniedException("Only bosses edit managers");if(entry.startsAt().isBefore(Instant.now()))throw setup.bad("Past shifts are read-only");setup.jdbc().update("DELETE FROM schedule_drafts WHERE id=?",id);dirty(week,entry.departmentId());bump(week);return week(week);}
    private boolean working(Entry e,Instant at){return !e.calledOut()&&!at.isBefore(e.startsAt())&&at.isBefore(e.endsAt())&&e.breaks().stream().noneMatch(p->!at.isBefore(p.startsAt())&&at.isBefore(p.endsAt()));}
    private int covering(List<Entry> entries,long dept,Instant at){return (int)entries.stream().filter(e->e.departmentId()==dept&&working(e,at)).count();}
    public List<String> validateReplacement(Entry entry,List<Entry> entries){return entryErrors(entry,entries);}
    private List<String> entryErrors(Entry entry,List<Entry> entries){
        var result=new ArrayList<String>();SchedulingSetup.Person person;try{person=setup.person(entry.userId());}catch(org.springframework.web.server.ResponseStatusException ex){return List.of("Person is no longer active");}var date=entry.startsAt().atZone(setup.zone()).toLocalDate();
        if(!setup.available(person,entry.startsAt(),entry.endsAt()))result.add("Shift is outside this person's availability");

        var hours=setup.workingHours().stream().filter(h->h.dayOfWeek()==date.getDayOfWeek().getValue()).findFirst().orElseThrow();
        if(hours.closed()||entry.startsAt().isBefore(instant(date,hours.opensAt()))||entry.endsAt().isAfter(instant(date,hours.closesAt())))result.add("Shift must be inside the working hours configured by the boss");
        result.addAll(YouthScheduling.errors(person,entry.startsAt(),entry.endsAt(),CaliforniaBreaks.workMinutes(entry.startsAt(),entry.endsAt(),entry.breaks()),setup.zone()));
        result.addAll(CaliforniaBreaks.errors(entry.startsAt(),entry.endsAt(),entry.breaks()));
        for(var pause:entry.breaks())if(!Set.of("REST","MEAL").contains(pause.kind()))result.add("Unknown break type");
        long daily=CaliforniaBreaks.workMinutes(entry.startsAt(),entry.endsAt(),entry.breaks());if(daily>480||daily<1)result.add("Planning limit: positive work time and at most 8 paid hours per day");
        var own=entries.stream().filter(e->e.userId()==entry.userId()&&!e.calledOut()).toList();
        if(own.stream().filter(e->e.startsAt().atZone(setup.zone()).toLocalDate().equals(date)).count()>1)result.add("Only one shift per person per day is supported");
        if(own.stream().mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum()>YouthScheduling.weekMaximum(person,monday(date)))result.add("Weekly age / planning limit exceeded (18h under 16; 40h otherwise)");
        if(own.stream().map(e->e.startsAt().atZone(setup.zone()).toLocalDate()).distinct().count()>5)result.add("Planning limit: at most five working days per week");
        var nearby=new ArrayList<Entry>(entries);nearby.addAll(published(monday(date).minusDays(7)));nearby.addAll(published(monday(date).plusDays(7)));
        for(var other:nearby)if(other.userId()==entry.userId()&&!other.calledOut()&&other!=entry&&!(entry.id()>0&&entry.id()==other.id()&&Objects.equals(entry.shiftId(),other.shiftId()))){
            if(entry.startsAt().equals(other.startsAt())&&entry.endsAt().equals(other.endsAt()))continue;
            if(entry.startsAt().isBefore(other.endsAt().plusSeconds(11*3600))&&entry.endsAt().plusSeconds(11*3600).isAfter(other.startsAt()))result.add("Planning limit: keep 11 hours between shifts");
        }
        var budget=budgetMinutes(monday(date));if(budget!=null&&paidMinutes(entries)>budget)result.add("Store weekly labor budget exceeded");
        return result.stream().distinct().toList();
    }
    public List<Issue> issues(LocalDate week,List<Entry> values){
        List<Issue> issues=new ArrayList<>();
        for(var e:values)if(!e.calledOut()&&!e.endsAt().isBefore(Instant.now())&&!trained(e.userId(),e.departmentId()))issues.add(new Issue("NOTICE",e.departmentId(),e.department(),e.name()+": training not recorded for this department",e.startsAt(),e.endsAt()));
        for(var entry:values)if(!entry.calledOut()&&!entry.startsAt().isBefore(Instant.now()))for(var message:entryErrors(entry,values))issues.add(new Issue("ERROR",entry.departmentId(),entry.department(),entry.name()+": "+message,entry.startsAt(),entry.endsAt()));
        for(var dept:setup.departments())for(int d=0;d<7;d++){
            LocalDate date=week.plusDays(d);if(date.isBefore(today()))continue;var hours=setup.workingHours().get(date.getDayOfWeek().getValue()-1);if(hours.closed()||dept.minimumStaff()==0)continue;
            Instant start=instant(date,hours.opensAt()),end=instant(date,hours.closesAt()),gap=null;int missing=0;
            if(date.equals(today())&&start.isBefore(Instant.now()))start=Instant.ofEpochSecond(((Instant.now().getEpochSecond()+299)/300)*300);
            for(Instant at=start;at.isBefore(end);at=at.plusSeconds(300)){
                int lack=Math.max(0,dept.minimumStaff()-covering(values,dept.id(),at));
                if(lack!=missing){if(gap!=null)issues.add(new Issue("COVERAGE",dept.id(),dept.name(),"Need "+missing+" more on-duty person(s) in "+dept.name(),gap,at));gap=lack>0?at:null;missing=lack;}
            }
            if(gap!=null)issues.add(new Issue("COVERAGE",dept.id(),dept.name(),"Need "+missing+" more on-duty person(s) in "+dept.name(),gap,end));
        }
        for(var person:setup.people())if(person.role()!=UserRole.BOSS&&(person.birthday()==null||YouthScheduling.age(person,week)<18&&(person.workPermitUntil()==null||person.workPermitUntil().isBefore(week.plusDays(6)))))for(var dept:setup.departments())if(person.departmentIds().contains(dept.id()))issues.add(new Issue("NOTICE",dept.id(),dept.name(),person.name()+(person.birthday()==null?": birthday missing; this person must save it in their own Settings before scheduling":": a supervisor must verify a work permit covering the scheduled dates"),week.atStartOfDay(setup.zone()).toInstant(),week.plusDays(7).atStartOfDay(setup.zone()).toInstant()));
        return issues;
    }
    private long gain(Entry candidate,List<Entry> current,int minimum){long gain=0;for(Instant at=candidate.startsAt();at.isBefore(candidate.endsAt());at=at.plusSeconds(300))if(working(candidate,at)&&covering(current,candidate.departmentId(),at)<minimum)gain+=5;return gain;}
    List<Pause> stagger(Instant start,Instant end,List<Entry> current,long dept,int minimum){
        var original=CaliforniaBreaks.plan(start,end);List<Pause> selected=new ArrayList<>();
        for(var pause:original){Pause best=pause;long bestCost=Long.MAX_VALUE;
            for(int offset=-60;offset<=60;offset+=5){var at=pause.startsAt().plusSeconds(offset*60L);var finish=at.plus(Duration.between(pause.startsAt(),pause.endsAt()));
                if(at.isBefore(start.plusSeconds(30*60))||finish.isAfter(end.minusSeconds(30*60)))continue;
                if(pause.kind().equals("MEAL")&&at.isAfter(start.plusSeconds(300*60)))continue;
                boolean overlap=false;for(var other:selected){
                    if(at.isBefore(other.endsAt())&&finish.isAfter(other.startsAt()))overlap=true;
                    if(!pause.kind().equals(other.kind())&&((!at.isBefore(other.endsAt())&&Duration.between(other.endsAt(),at).toMinutes()<30)||(!other.startsAt().isBefore(finish)&&Duration.between(finish,other.startsAt()).toMinutes()<30)))overlap=true;
                }if(overlap)continue;
                long cost=Math.abs(offset);
                for(Instant time=at;time.isBefore(finish);time=time.plusSeconds(300)){
                    if(covering(current,dept,time)<minimum)cost+=1_000_000L;
                    cost+=simultaneousBreaks(current,dept,time)*1000L;
                }
                if(cost<bestCost){bestCost=cost;best=new Pause(pause.kind(),at,finish);}
            }selected.add(best);
        }selected.sort(Comparator.comparing(Pause::startsAt));return selected;
    }
    private long simultaneousBreaks(List<Entry> entries,long dept,Instant at){
        return entries.stream().filter(e->e.departmentId()==dept&&!e.calledOut()&&e.breaks().stream().anyMatch(p->!at.isBefore(p.startsAt())&&at.isBefore(p.endsAt()))).count();
    }
    private long breakScore(Entry entry,List<Pause> plan,List<Entry> others,int minimum){
        long score=0;var preferred=CaliforniaBreaks.plan(entry.startsAt(),entry.endsAt());
        for(int i=0;i<plan.size();i++){
            var pause=plan.get(i);
            if(i<preferred.size())score+=Math.abs(Duration.between(preferred.get(i).startsAt(),pause.startsAt()).toMinutes());
            for(Instant at=pause.startsAt();at.isBefore(pause.endsAt());at=at.plusSeconds(300)){
                if(covering(others,entry.departmentId(),at)<minimum)score+=1_000_000L;
                score+=simultaneousBreaks(others,entry.departmentId(),at)*1000L;
            }
        }
        return score;
    }
    private Set<Long> improveBreakStaggering(List<Entry> entries,Set<Long> generatedIds){
        var changedIds=new HashSet<Long>();
        var minimums=new HashMap<Long,Integer>();for(var dept:setup.departments())minimums.put(dept.id(),dept.minimumStaff());
        for(int pass=0;pass<3;pass++){
            boolean changed=false;
            for(int i=0;i<entries.size();i++){
                var entry=entries.get(i);if(!generatedIds.contains(entry.id())||!entry.editable()||entry.startsAt().isBefore(Instant.now()))continue;
                var others=new ArrayList<>(entries);others.remove(i);int minimum=minimums.getOrDefault(entry.departmentId(),0);
                var plan=stagger(entry.startsAt(),entry.endsAt(),others,entry.departmentId(),minimum);
                if(!CaliforniaBreaks.errors(entry.startsAt(),entry.endsAt(),plan).isEmpty()||breakScore(entry,plan,others,minimum)>=breakScore(entry,entry.breaks(),others,minimum))continue;
                entries.set(i,new Entry(entry.id(),entry.shiftId(),entry.userId(),entry.name(),entry.role(),entry.departmentId(),entry.department(),entry.startsAt(),entry.endsAt(),entry.note(),entry.published(),entry.editable(),entry.calledOut(),plan));
                savePauses(entry.id(),plan);changedIds.add(entry.id());changed=true;
            }
            if(!changed)break;
        }
        return changedIds;
    }
    @Transactional public Week restagger(LocalDate date,List<Long> requested,Long expected){
        if(!setup.actor().isManager())throw new org.springframework.security.access.AccessDeniedException("Manager permission required");
        LocalDate week=monday(date);begin(week,expected);
        if(requested!=null)for(long id:requested)setup.requireDepartment(id);
        var departments=setup.departments().stream().filter(d->setup.controls(d.id())&&(requested==null||requested.isEmpty()||requested.contains(d.id()))).toList();
        if(departments.isEmpty())throw setup.bad("No controlled departments selected");
        for(var dept:departments)stage(week,dept.id());
        var entries=new ArrayList<>(combined(week));var editable=new HashSet<Long>();
        for(var entry:drafts(week))if(entry.editable()&&!entry.calledOut()&&!entry.startsAt().isBefore(Instant.now())&&departments.stream().anyMatch(d->d.id()==entry.departmentId()))editable.add(entry.id());
        var changed=improveBreakStaggering(entries,editable);
        for(long id:changed){setup.jdbc().update("UPDATE schedule_drafts SET published=FALSE WHERE id=?",id);var entry=entries.stream().filter(e->e.id()==id).findFirst().orElseThrow();dirty(week,entry.departmentId());}
        if(!changed.isEmpty()){bump(week);setup.audit().record("DRAFT_BREAKS_STAGGERED","STORE",1,"Spread meals and rests across coworkers; no shifts published");}return week(week);
    }
    @Transactional public Week generate(LocalDate date,List<Long> requested,Long expected,boolean replace){
        if(!setup.actor().isManager())throw new org.springframework.security.access.AccessDeniedException("Manager permission required");
        LocalDate week=monday(date);begin(week,expected);
        if(requested!=null)for(long id:requested)setup.requireDepartment(id);
        var departments=setup.departments().stream().filter(d->setup.controls(d.id())&&(requested==null||requested.isEmpty()||requested.contains(d.id()))).toList();
        if(departments.isEmpty())throw setup.bad("Ask a boss to assign you a department first");
        if(requested!=null)for(long id:requested)setup.requireDepartment(id);
        for(var dept:departments){
            stage(week,dept.id());
            int dirty=setup.jdbc().queryForObject("SELECT count(*) FROM schedule_department_state WHERE week_start=? AND department_id=? AND dirty",Integer.class,week,dept.id());
            if(dirty>0&&!replace)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"This department has draft edits. Confirm replacing the draft");
            // Managers cannot rewrite a manager's posted or draft shifts.
            String scope=setup.actor().isBoss()?"":" AND user_id IN (SELECT id FROM app_users WHERE role='EMPLOYEE')";
            setup.jdbc().update("DELETE FROM schedule_drafts WHERE week_start=? AND department_id=? AND starts_at>=?"+scope,week,dept.id(),java.sql.Timestamp.from(Instant.now()));
            dirty(week,dept.id());
        }
        var current=new ArrayList<>(combined(week));var generatedIds=new HashSet<Long>();var people=setup.people();var hours=setup.workingHours();
        var neighbors=new ArrayList<Entry>(published(week.minusDays(7)));neighbors.addAll(published(week.plusDays(7)));
        Integer laborBudget=budgetMinutes(week);
        generation: for(int layer=0;layer<(laborBudget==null?1:21);layer++){int beforeLayer=current.size();for(int day=0;day<7;day++){
            LocalDate actualDate=week.plusDays(day);if(actualDate.isBefore(today()))continue;
            var opening=hours.get(actualDate.getDayOfWeek().getValue()-1);if(opening.closed())continue;
            Instant open=instant(actualDate,opening.opensAt()),close=instant(actualDate,opening.closesAt());
            for(var dept:departments){var unfillable=new HashSet<Instant>();for(int iteration=0;iteration<300;iteration++){
                if(laborBudget!=null&&laborBudget-paidMinutes(current)<180)break generation;
                Instant gap=null;for(Instant at=open;at.isBefore(close);at=at.plusSeconds(300))if(!at.isBefore(Instant.now())&&!unfillable.contains(at)&&covering(current,dept.id(),at)<dept.minimumStaff()+layer){gap=at;break;}
                if(gap==null)break;
                Entry best=null;double bestScore=0;Instant need=gap;
                var candidates=people.stream().filter(p->p.role()!=UserRole.BOSS&&(setup.actor().isBoss()||p.role()==UserRole.EMPLOYEE)&&p.departmentIds().contains(dept.id())&&!p.unavailableDates().contains(actualDate))
                    .sorted(Comparator.comparingDouble((SchedulingSetup.Person p)->current.stream().filter(e->e.userId()==p.id()&&!e.calledOut()).mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum()-p.desiredHours()*60.0).thenComparingLong(SchedulingSetup.Person::id)).toList();
                for(var person:candidates){
                    if(person.birthday()==null||YouthScheduling.age(person,actualDate)<14||YouthScheduling.age(person,actualDate)<18&&(person.workPermitUntil()==null||person.workPermitUntil().isBefore(actualDate)))continue;
                    var own=current.stream().filter(e->e.userId()==person.id()&&!e.calledOut()).toList();
                    if(own.stream().anyMatch(e->e.startsAt().atZone(setup.zone()).toLocalDate().equals(actualDate))||own.size()>=5)continue;
                    long worked=own.stream().mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum();
                    if(worked>=YouthScheduling.weekMaximum(person,week))continue;
                    for(var window:person.availability())if(window.dayOfWeek()==actualDate.getDayOfWeek().getValue()){
                        Instant first=instant(actualDate,window.startsAt()),last=instant(actualDate,window.endsAt());if(first.isBefore(open))first=open;if(last.isAfter(close))last=close;
                        var legalFirst=instant(actualDate,YouthScheduling.earliest(person,actualDate));if(YouthScheduling.age(person,actualDate)<18&&first.isBefore(legalFirst))first=legalFirst;
                        if(YouthScheduling.age(person,actualDate)<18){var legalLast=instant(actualDate,YouthScheduling.latest(person,actualDate));if(last.isAfter(legalLast))last=legalLast;}
                        if(need.isBefore(first)||!need.isBefore(last))continue;
                        Instant start=need.isAfter(last.minusSeconds(YouthScheduling.minimum(person,actualDate)*60L))?last.minusSeconds(YouthScheduling.minimum(person,actualDate)*60L):need;
                        if(start.isBefore(first)||start.isBefore(Instant.now()))continue;
                        boolean tooClose=false;var all=new ArrayList<Entry>(own);all.addAll(neighbors.stream().filter(e->e.userId()==person.id()).toList());
                        for(int length=510;length>=YouthScheduling.minimum(person,actualDate);length-=5){
                            long max=Duration.between(start,last).toMinutes();long span=Math.min(length,max);span-=span%5;if(span<YouthScheduling.minimum(person,actualDate))continue;Instant end=start.plusSeconds(span*60);
                            tooClose=false;for(var e:all)if(start.isBefore(e.endsAt().plusSeconds(11*3600))&&end.plusSeconds(11*3600).isAfter(e.startsAt())){tooClose=true;break;}if(tooClose)continue;
                            var pauses=stagger(start,end,current,dept.id(),dept.minimumStaff());long paid=CaliforniaBreaks.workMinutes(start,end,pauses);if(!YouthScheduling.errors(person,start,end,paid,setup.zone()).isEmpty()||paid+worked>YouthScheduling.weekMaximum(person,week)||(laborBudget!=null&&paidMinutes(current)+paid>laborBudget)||!CaliforniaBreaks.errors(start,end,pauses).isEmpty())continue;
                            var entry=new Entry(0,null,person.id(),person.name(),person.role(),dept.id(),dept.name(),start,end,"Generated draft",false,true,false,pauses);
                            if(!working(entry,need))continue;
                            double score=gain(entry,current,dept.minimumStaff()+layer)*1000.0-paid*.1-Math.max(0,worked+paid-person.desiredHours()*60L)*.2-worked*.05-person.departmentIds().size();
                            if(score>bestScore){bestScore=score;best=entry;}
                        }
                    }
                }
                if(best==null){unfillable.add(need);continue;}long id=insert(week,best,false);generatedIds.add(id);current.add(new Entry(id,null,best.userId(),best.name(),best.role(),best.departmentId(),best.department(),best.startsAt(),best.endsAt(),best.note(),false,true,false,best.breaks()));
            }
        }
        }
        if(layer>0&&current.size()==beforeLayer)break;
        }
        if(laborBudget!=null)useRemainingBudget(week,current,generatedIds,people,hours,neighbors,laborBudget);
        improveBreakStaggering(current,generatedIds);
        bump(week);setup.audit().record("SCHEDULE_GENERATED","STORE",1,"Generated a draft for "+week+"; not published");return week(week);
    }
    private void useRemainingBudget(LocalDate week,List<Entry> entries,Set<Long> generatedIds,List<SchedulingSetup.Person> people,List<SchedulingSetup.Hours> hours,List<Entry> neighbors,int budget){
        var profiles=new HashMap<Long,SchedulingSetup.Person>();for(var person:people)profiles.put(person.id(),person);var minimums=new HashMap<Long,Integer>();for(var dept:setup.departments())minimums.put(dept.id(),dept.minimumStaff());
        // Extend only shifts created by this generation, keeping existing drafts and posted shifts intact.
        for(int attempt=0;attempt<3000&&budget-paidMinutes(entries)>=5;attempt++){
            Entry best=null;int bestIndex=-1;double bestScore=-Double.MAX_VALUE;
            for(int i=0;i<entries.size();i++){
                var old=entries.get(i);if(!old.editable()||!generatedIds.contains(old.id()))continue;var person=profiles.get(old.userId());if(person==null)continue;
                var date=old.startsAt().atZone(setup.zone()).toLocalDate();var opening=hours.get(date.getDayOfWeek().getValue()-1);
                long before=CaliforniaBreaks.workMinutes(old.startsAt(),old.endsAt(),old.breaks());var others=new ArrayList<>(entries);others.remove(i);
                long own=others.stream().filter(e->e.userId()==old.userId()&&!e.calledOut()).mapToLong(e->CaliforniaBreaks.workMinutes(e.startsAt(),e.endsAt(),e.breaks())).sum();
                for(boolean earlier:List.of(false,true))for(int minutes=5;minutes<=35;minutes+=5){
                    var start=earlier?old.startsAt().minusSeconds(minutes*60L):old.startsAt();var end=earlier?old.endsAt():old.endsAt().plusSeconds(minutes*60L);
                    if(start.isBefore(Instant.now())||start.isBefore(instant(date,opening.opensAt()))||end.isAfter(instant(date,opening.closesAt()))||!setup.available(person,start,end))continue;
                    var plan=stagger(start,end,others,old.departmentId(),minimums.getOrDefault(old.departmentId(),0));long paid=CaliforniaBreaks.workMinutes(start,end,plan),added=paid-before;
                    if(added<=0||paidMinutes(entries)+added>budget||own+paid>YouthScheduling.weekMaximum(person,week)||!YouthScheduling.errors(person,start,end,paid,setup.zone()).isEmpty()||!CaliforniaBreaks.errors(start,end,plan).isEmpty())continue;
                    var nearby=new ArrayList<>(others);nearby.addAll(neighbors);if(nearby.stream().anyMatch(e->e.userId()==old.userId()&&!e.calledOut()&&start.isBefore(e.endsAt().plusSeconds(11*3600))&&end.plusSeconds(11*3600).isAfter(e.startsAt())))continue;
                    var at=earlier?start:old.endsAt();double score=10000-covering(others,old.departmentId(),at)*100-added;
                    if(score>bestScore){bestScore=score;bestIndex=i;best=new Entry(old.id(),old.shiftId(),old.userId(),old.name(),old.role(),old.departmentId(),old.department(),start,end,old.note(),false,true,false,plan);}
                }
            }
            if(best==null)break;entries.set(bestIndex,best);setup.jdbc().update("UPDATE schedule_drafts SET starts_at=?,ends_at=? WHERE id=?",java.sql.Timestamp.from(best.startsAt()),java.sql.Timestamp.from(best.endsAt()),best.id());savePauses(best.id(),best.breaks());
        }
    }
    @Transactional public Week publish(LocalDate date,Long expected,List<Long> requested,boolean acceptCoverage){
        if(!setup.actor().isManager())throw new org.springframework.security.access.AccessDeniedException("Manager permission required");LocalDate week=monday(date);begin(week,expected);
        if(requested!=null)for(long id:requested)setup.requireDepartment(id);
        var depts=setup.departments().stream().filter(d->setup.controls(d.id())&&(requested==null||requested.isEmpty()||requested.contains(d.id()))).map(SchedulingSetup.Department::id).toList();if(depts.isEmpty())throw setup.bad("No controlled departments to publish");if(requested!=null)for(long id:requested)setup.requireDepartment(id);
        var values=new ArrayList<Entry>();var drafts=drafts(week);
        for(var e:drafts)if(depts.contains(e.departmentId())&&!e.startsAt().isBefore(Instant.now()))values.add(e);
        for(var e:published(week))if(!depts.contains(e.departmentId())||e.startsAt().isBefore(Instant.now()))values.add(e);
        var problems=issues(week,values).stream().filter(i->depts.contains(i.departmentId())).toList();
        if(problems.stream().anyMatch(i->i.kind().equals("ERROR")))throw setup.bad("Fix availability, break, or shift-limit errors before publishing: "+problems.stream().filter(i->i.kind().equals("ERROR")).findFirst().orElseThrow().message());
        if(!acceptCoverage&&problems.stream().anyMatch(i->i.kind().equals("COVERAGE")))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"Coverage gaps remain. Review them and explicitly acknowledge understaffing before publishing");
        for(var old:published(week))if(!old.calledOut()&&depts.contains(old.departmentId())&&!old.startsAt().isBefore(Instant.now())&&setup.jdbc().queryForObject("SELECT count(*) FROM time_entries WHERE scheduled_shift_id=?",Integer.class,old.shiftId())>0){
            var same=drafts.stream().filter(e->Objects.equals(e.shiftId(),old.shiftId())).findFirst().orElse(null);
            if(same==null||same.userId()!=old.userId()||same.departmentId()!=old.departmentId()||!same.startsAt().equals(old.startsAt())||!same.endsAt().equals(old.endsAt()))throw setup.bad("A posted shift with clock activity cannot be deleted or reassigned or have its times changed");
        }
        // Publish only controlled departments. Previously posted shifts stay visible until this transaction commits.
        for(long dept:depts){
            if(!staged(week).contains(dept))continue;
            var existing=published(week).stream().filter(e->e.departmentId()==dept&&!e.startsAt().isBefore(Instant.now())).toList();
            var desired=drafts.stream().filter(e->e.departmentId()==dept&&!e.startsAt().isBefore(Instant.now())).toList();
            for(var old:existing)if(desired.stream().noneMatch(e->Objects.equals(e.shiftId(),old.shiftId()))){
                if(old.calledOut())continue;
                if(!setup.actor().isBoss()&&old.role()!=UserRole.EMPLOYEE)continue;
                setup.jdbc().update("DELETE FROM shifts WHERE id=?",old.shiftId());
            }
            for(var entry:desired){
                if(entry.calledOut())continue;
                if(!setup.actor().isBoss()&&entry.role()!=UserRole.EMPLOYEE){if(!entry.published())throw new org.springframework.security.access.AccessDeniedException("Only bosses publish manager shifts");continue;}
                Long shiftId=entry.shiftId();
                if(shiftId!=null){
                    int calls=setup.jdbc().queryForObject("SELECT count(*) FROM shift_callouts WHERE shift_id=? AND status IN ('OPEN','ACKNOWLEDGED')",Integer.class,shiftId);if(calls>0)throw setup.bad("Resolve the callout before replacing this shift");
                    var old=published(week).stream().filter(e->Objects.equals(e.shiftId(),entry.shiftId())).findFirst().orElse(null);
                    if(old==null)shiftId=null;else if(!setup.actor().isBoss()&&old.role()!=UserRole.EMPLOYEE)throw new org.springframework.security.access.AccessDeniedException("Only bosses edit manager shifts");
                }
                if(shiftId==null)shiftId=setup.jdbc().queryForObject("INSERT INTO shifts(user_id,starts_at,ends_at,note,department_id,draft_id) VALUES (?,?,?,?,?,?) RETURNING id",Long.class,entry.userId(),java.sql.Timestamp.from(entry.startsAt()),java.sql.Timestamp.from(entry.endsAt()),entry.note(),entry.departmentId(),entry.id());
                else setup.jdbc().update("UPDATE shifts SET user_id=?,starts_at=?,ends_at=?,note=?,department_id=?,draft_id=? WHERE id=?",entry.userId(),java.sql.Timestamp.from(entry.startsAt()),java.sql.Timestamp.from(entry.endsAt()),entry.note(),entry.departmentId(),entry.id(),shiftId);
                setup.jdbc().update("DELETE FROM shift_breaks WHERE shift_id=?",shiftId);for(var pause:entry.breaks())setup.jdbc().update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) VALUES (?,?,?,?)",shiftId,pause.kind(),java.sql.Timestamp.from(pause.startsAt()),java.sql.Timestamp.from(pause.endsAt()));
                setup.jdbc().update("UPDATE schedule_drafts SET source_shift_id=?,published=TRUE WHERE id=?",shiftId,entry.id());
            }
            setup.jdbc().update("UPDATE schedule_department_state SET dirty=FALSE WHERE week_start=? AND department_id=?",week,dept);
        }
        bump(week);setup.audit().record("SCHEDULE_PUBLISHED","STORE",1,"Published approved schedule for "+week);return week(week);
    }
}
