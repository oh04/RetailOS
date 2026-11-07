package com.retailos.backend;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.AccessDeniedException;

@RestController
public class WorkforceController {
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CurrentActor actor;
    private final AuditService audit;
    private final AttendanceService attendance;
    public WorkforceController(JdbcTemplate jdbc,AppUserRepository users,CurrentActor actor,AuditService audit,AttendanceService attendance) { this.jdbc=jdbc; this.users=users; this.actor=actor; this.audit=audit;this.attendance=attendance; }
    public record Policy(LocalDate anchorDate,int lengthDays,String timeZone) {}
    public record PolicyRequest(@NotNull LocalDate anchorDate,@NotNull Integer lengthDays,@NotBlank String timeZone) {}
    private Policy configured() {
        return jdbc.query("SELECT * FROM pay_period_settings WHERE id=1",(r,n)->new Policy(r.getObject("anchor_date",LocalDate.class),r.getInt("length_days"),r.getString("time_zone"))).stream().findFirst().orElse(null);
    }
    private ZoneId zone() { var policy=configured(); return ZoneId.of(policy==null?"America/Los_Angeles":policy.timeZone()); }
    @GetMapping("/api/workforce/pay-period") public Policy policy() { var value=configured(); return value==null?new Policy(LocalDate.now(zone()),14,zone().getId()):value; }
    @PutMapping("/api/workforce/pay-period") @Transactional public Policy policy(@Valid @RequestBody PolicyRequest request) {
        if(!actor.isBoss()) throw new AccessDeniedException("Only bosses configure pay periods");
        if(!Set.of(7,14,28).contains(request.lengthDays())) throw bad("Pay periods must be 7, 14, or 28 days");
        try { ZoneId.of(request.timeZone()); } catch(DateTimeException e) { throw bad("Choose a valid time zone"); }
        jdbc.update("INSERT INTO pay_period_settings(id,anchor_date,length_days,time_zone) VALUES (1,?,?,?) ON CONFLICT (id) DO UPDATE SET anchor_date=EXCLUDED.anchor_date,length_days=EXCLUDED.length_days,time_zone=EXCLUDED.time_zone",request.anchorDate(),request.lengthDays(),request.timeZone());
        audit.record("PAY_PERIOD_CHANGED","STORE",1,"Pay-period calendar updated; recorded punches unchanged"); return configured();
    }
    public record Shift(long id,long userId,String displayName,String email,UserRole role,Instant startsAt,Instant endsAt,String note) {}
    public record ShiftRequest(@NotNull Long userId,@NotNull LocalDateTime startsAt,@NotNull LocalDateTime endsAt,@Size(max=500) String note) {}
    @GetMapping("/api/workforce/shifts") public List<Shift> shifts(@RequestParam LocalDate from,@RequestParam LocalDate through) {
        if(through.isBefore(from) || ChronoUnit.DAYS.between(from,through)>93) throw bad("Choose a date range of at most 94 days");
        Instant start=from.atStartOfDay(zone()).toInstant(),end=through.plusDays(1).atStartOfDay(zone()).toInstant();
        String scope=actor.isManager()?"":" AND s.user_id="+actor.requireId();
        return jdbc.query("SELECT s.*,u.display_name,u.email,u.role FROM shifts s JOIN app_users u ON u.id=s.user_id WHERE s.starts_at<? AND s.ends_at>?"+scope+" ORDER BY s.starts_at,s.id",(r,n)->new Shift(r.getLong("id"),r.getLong("user_id"),r.getString("display_name"),r.getString("email"),UserRole.valueOf(r.getString("role")),r.getTimestamp("starts_at").toInstant(),r.getTimestamp("ends_at").toInstant(),r.getString("note")),java.sql.Timestamp.from(end),java.sql.Timestamp.from(start));
    }
    @PostMapping("/api/workforce/shifts") @Transactional public Shift create(@Valid @RequestBody ShiftRequest request) { return save(null,request); }
    @PutMapping("/api/workforce/shifts/{id}") @Transactional public Shift update(@PathVariable long id,@Valid @RequestBody ShiftRequest request) { return save(id,request); }
    private Shift save(Long id,ShiftRequest request) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,"Use the draft weekly calendar, then approve and publish the schedule");
    }
    @DeleteMapping("/api/workforce/shifts/{id}") @Transactional @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable long id) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,"Delete the shift from the draft calendar, then approve and publish");
    }
    private Instant local(LocalDateTime value) {
        if(zone().getRules().getValidOffsets(value).isEmpty()) throw bad("This local time does not exist because of daylight saving time");
        return value.atZone(zone()).toInstant();
    }
    private AppUserEntity editable(long id) {
        jdbc.queryForList("SELECT id FROM app_users WHERE id=? FOR UPDATE",id);
        var user=users.findById(id).orElseThrow(()->missing("Person not found"));
        if(!actor.isManager() || (!actor.isBoss() && user.getRole()!=UserRole.EMPLOYEE)) throw new AccessDeniedException("Only bosses manage managers or bosses");
        if(!user.isActive()) throw bad("This account is inactive"); return user;
    }
    public record Access(boolean working,boolean clockedIn,boolean salaried,UserRole role){}
    @GetMapping("/api/workforce/access") public Access access(){return new Access(actor.isWorking(),actor.isClockedIn(),actor.isBoss(),users.findById(actor.requireId()).orElseThrow().getRole());}
    public record Punch(long id,long userId,Instant clockIn,Instant clockOut,Long scheduledShiftId,Instant scheduledStart,Instant scheduledEnd,String arrivalStatus) {}
    private List<Punch> punches(long id) { return jdbc.query("SELECT * FROM time_entries WHERE user_id=? AND clock_out IS NULL",(r,n)->new Punch(r.getLong("id"),r.getLong("user_id"),r.getTimestamp("clock_in").toInstant(),null,r.getObject("scheduled_shift_id",Long.class),r.getTimestamp("scheduled_start")==null?null:r.getTimestamp("scheduled_start").toInstant(),r.getTimestamp("scheduled_end")==null?null:r.getTimestamp("scheduled_end").toInstant(),r.getTimestamp("scheduled_start")==null?"UNKNOWN":attendance.arrivalForShift(id,r.getLong("scheduled_shift_id"),r.getTimestamp("clock_in").toInstant(),r.getTimestamp("scheduled_start").toInstant())),id); }
    @GetMapping("/api/workforce/clock") public List<Punch> clock() { return punches(actor.requireId()); }
    @PostMapping("/api/workforce/clock-in") @Transactional public Punch clockIn() {
        if(actor.isBoss())throw bad("Bosses are salaried and do not clock in");
        Instant now=attendance.now();
        jdbc.execute("SELECT pg_advisory_xact_lock(771811)");
        long id=actor.requireId(); jdbc.queryForList("SELECT id FROM app_users WHERE id=? FOR UPDATE",id);
        if(!punches(id).isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"You are already clocked in");
        var plan=attendance.eligible(id,now);
        var previous=jdbc.query("SELECT scheduled_start,scheduled_end,scheduled_department FROM time_entries WHERE user_id=? AND scheduled_shift_id=? ORDER BY id LIMIT 1",(r,n)->new AttendanceService.Plan(plan.id(),r.getTimestamp(1).toInstant(),r.getTimestamp(2).toInstant(),r.getString(3)),id,plan.id());
        var saved=previous.isEmpty()?plan:previous.getFirst();
        long punch=jdbc.queryForObject("INSERT INTO time_entries(user_id,clock_in,scheduled_shift_id,scheduled_start,scheduled_end,scheduled_department) VALUES (?,?,?,?,?,?) RETURNING id",Long.class,id,java.sql.Timestamp.from(now),saved.id(),java.sql.Timestamp.from(saved.startsAt()),java.sql.Timestamp.from(saved.endsAt()),saved.department());
        var arrival=attendance.arrivalForShift(id,saved.id(),now,saved.startsAt());audit.record("CLOCKED_IN","TIME_ENTRY",punch,"Clocked in for posted shift "+saved.id()+" (first arrival: "+arrival+")");return new Punch(punch,id,now,null,saved.id(),saved.startsAt(),saved.endsAt(),arrival);
    }
    @PostMapping("/api/workforce/clock-out") @Transactional public Punch clockOut(@RequestParam(required=false) Long userId) {
        long own=actor.requireId(),id=userId==null?own:userId;Instant now=attendance.now();
        if(id!=own) editable(id); else jdbc.queryForList("SELECT id FROM app_users WHERE id=? FOR UPDATE",id);
        var open=punches(id); if(open.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"No open clock-in found");
        var punch=open.getFirst(); jdbc.update("UPDATE time_entries SET clock_out=?,clock_out_by=? WHERE id=?",java.sql.Timestamp.from(now),own,punch.id());
        audit.record("CLOCKED_OUT","TIME_ENTRY",punch.id(),"Clocked out account "+id); return new Punch(punch.id(),id,punch.clockIn(),now,punch.scheduledShiftId(),punch.scheduledStart(),punch.scheduledEnd(),punch.arrivalStatus());
    }
    public record Hours(long userId,String displayName,String email,UserRole role,long workedSeconds,long liveSeconds,boolean clockedIn) {}
    public record HoursReport(boolean configured,LocalDate startDate,LocalDate endDate,String timeZone,Instant asOf,List<Hours> people) {}
    @GetMapping("/api/workforce/hours") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public HoursReport hours(@RequestParam(required=false) LocalDate on) {
        var policy=configured(); Instant now=Instant.now();
        if(policy==null) return new HoursReport(false,null,null,zone().getId(),now,List.of());
        LocalDate date=on==null?LocalDate.now(ZoneId.of(policy.timeZone())):on;
        long index=Math.floorDiv(ChronoUnit.DAYS.between(policy.anchorDate(),date),policy.lengthDays());
        LocalDate first=policy.anchorDate().plusDays(index*policy.lengthDays()),last=first.plusDays(policy.lengthDays());
        Instant start=first.atStartOfDay(zone()).toInstant(),end=last.atStartOfDay(zone()).toInstant();
        List<Hours> result=new ArrayList<>();
        var people=actor.isManager()?users.findAll(org.springframework.data.domain.Sort.by("id")):List.of(users.findById(actor.requireId()).orElseThrow());
        for(var user:people) {
            long[] totals={0,0}; boolean[] open={false};
            jdbc.query("SELECT clock_in,clock_out FROM time_entries WHERE user_id=? AND clock_in<? AND (clock_out IS NULL OR clock_out>?)",r->{
                Instant in=r.getTimestamp("clock_in").toInstant(); var outValue=r.getTimestamp("clock_out");
                Instant out=outValue==null?now:outValue.toInstant();
                Instant clippedStart=in.isAfter(start)?in:start,clippedEnd=out.isBefore(end)?out:end;
                long seconds=Math.max(0,Duration.between(clippedStart,clippedEnd).getSeconds());
                if(outValue==null) { totals[1]+=seconds; open[0]=true; } else totals[0]+=seconds;
            },user.getId(),java.sql.Timestamp.from(end),java.sql.Timestamp.from(start));
            if(user.isActive() || totals[0]+totals[1]>0) result.add(new Hours(user.getId(),user.getDisplayName(),user.getEmail(),user.getRole(),totals[0],totals[1],open[0]));
        }
        return new HoursReport(true,first,last.minusDays(1),policy.timeZone(),now,result);
    }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST,message); }
    private ResponseStatusException missing(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND,message); }
}
