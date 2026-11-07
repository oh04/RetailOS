package com.retailos.backend;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.access.AccessDeniedException;

@Service
public class SchedulingSetup {
    final JdbcTemplate jdbc; final AppUserRepository users; final CurrentActor actor; final AuditService audit;
    public SchedulingSetup(JdbcTemplate jdbc,AppUserRepository users,CurrentActor actor,AuditService audit){this.jdbc=jdbc;this.users=users;this.actor=actor;this.audit=audit;}
    public JdbcTemplate jdbc(){return jdbc;}
    public AppUserRepository users(){return users;}
    public CurrentActor actor(){return actor;}
    public AuditService audit(){return audit;}
    public record Department(long id,String name,int minimumStaff,Long managerId){}
    public record Hours(int dayOfWeek,LocalTime opensAt,LocalTime closesAt,boolean closed,LocalTime staffStarts,LocalTime staffEnds,Boolean staffClosed){}
    public record Window(int dayOfWeek,LocalTime startsAt,LocalTime endsAt){}
    public record Person(long id,String name,String email,UserRole role,int desiredHours,List<Long> departmentIds,List<Window> availability,List<LocalDate> unavailableDates,LocalDate birthday,LocalTime schoolStarts,LocalTime schoolEnds,LocalDate workPermitUntil){}
    public List<Department> departments(){return jdbc.query("SELECT * FROM departments ORDER BY name,id",(r,n)->new Department(r.getLong("id"),r.getString("name"),r.getInt("minimum_staff"),r.getObject("manager_id",Long.class)));}
    public List<Hours> hours(){return jdbc.query("SELECT * FROM store_hours ORDER BY day_of_week",(r,n)->new Hours(r.getInt("day_of_week"),r.getObject("opens_at",LocalTime.class),r.getObject("closes_at",LocalTime.class),r.getBoolean("closed"),r.getObject("staff_starts",LocalTime.class),r.getObject("staff_ends",LocalTime.class),r.getBoolean("staff_closed")));}
    public List<Hours> workingHours(){return hours().stream().map(h->new Hours(h.dayOfWeek(),h.staffStarts(),h.staffEnds(),h.staffClosed(),h.staffStarts(),h.staffEnds(),h.staffClosed())).toList();}
    public ZoneId zone(){return ZoneId.of("America/Los_Angeles");}
    public void lock(){jdbc.execute("SELECT pg_advisory_xact_lock(771811)");}
    public void requireBoss(){if(!actor.isBoss())throw new AccessDeniedException("Only bosses change department ownership and store hours");}
    public boolean controls(long departmentId){return actor.isBoss()||(actor.isManager()&&departments().stream().anyMatch(d->d.id()==departmentId&&Objects.equals(d.managerId(),actor.id())));}
    public void requireDepartment(long id){if(!controls(id))throw new AccessDeniedException("You can edit schedules only for departments you manage");}
    public boolean canSchedule(Person person,long departmentId){return controls(departmentId)&&(actor.isBoss()||person.role()==UserRole.EMPLOYEE);}
    public List<Window> windows(long id){return jdbc.query("SELECT * FROM availability_windows WHERE user_id=? ORDER BY day_of_week,starts_at",(r,n)->new Window(r.getInt("day_of_week"),r.getObject("starts_at",LocalTime.class),r.getObject("ends_at",LocalTime.class)),id);}
    public Person person(long id){
        var u=users.findById(id).filter(AppUserEntity::isActive).orElseThrow(()->missing("Active person not found"));
        var desired=jdbc.query("SELECT desired_hours FROM scheduling_profiles WHERE user_id=?",(r,n)->r.getInt(1),id);
        return new Person(u.getId(),u.getDisplayName().isBlank()?u.getEmail():u.getDisplayName(),u.getEmail(),u.getRole(),desired.isEmpty()?32:desired.getFirst(),jdbc.query("SELECT department_id FROM employee_departments WHERE user_id=? ORDER BY department_id",(r,n)->r.getLong(1),id),windows(id),jdbc.query("SELECT unavailable_date FROM unavailable_dates WHERE user_id=? UNION SELECT generate_series(starts_on,ends_on,INTERVAL '1 day')::date FROM time_off_requests WHERE user_id=? AND status='APPROVED' ORDER BY 1",(r,n)->r.getObject(1,LocalDate.class),id,id),u.getBirthday(),schoolTime(id,"school_starts",LocalTime.of(8,0)),schoolTime(id,"school_ends",LocalTime.of(15,0)),jdbc.queryForObject("SELECT work_permit_until FROM app_users WHERE id=?",LocalDate.class,id));
    }
    private LocalTime schoolTime(long id,String column,LocalTime fallback){return jdbc.query("SELECT "+column+" FROM scheduling_profiles WHERE user_id=?",(r,n)->r.getObject(1,LocalTime.class),id).stream().findFirst().orElse(fallback);}
    @Transactional public Person assign(long id,List<Long> ids){requireBoss();lock();person(id);if(ids==null||ids.size()>30)throw bad("Choose departments");for(long dept:ids)if(departments().stream().noneMatch(d->d.id()==dept))throw missing("Department not found");jdbc.update("DELETE FROM employee_departments WHERE user_id=?",id);for(long dept:new HashSet<>(ids))jdbc.update("INSERT INTO employee_departments VALUES (?,?)",id,dept);return person(id);}
    @Transactional public Person permit(long id,LocalDate through){lock();var target=person(id);if(!actor.isManager()||actor.requireId()==id||!actor.isBoss()&&(target.role()!=UserRole.EMPLOYEE||target.departmentIds().isEmpty()||!target.departmentIds().stream().allMatch(this::controls)))throw new AccessDeniedException("A supervisor controlling this person's departments must verify the work permit");if(through==null||through.isBefore(LocalDate.now(zone())))throw bad("Choose the verified work permit's expiry date");jdbc.update("UPDATE app_users SET work_permit_until=? WHERE id=?",through,id);audit.record("WORK_PERMIT_VERIFIED","USER",id,"Work permit verified through "+through);return person(id);}
    @Transactional public Person school(long id,LocalTime start,LocalTime end){if(actor.requireId()!=id)throw new AccessDeniedException("Only the account owner changes school hours");lock();grid(start);grid(end);if(!end.isAfter(start))throw bad("School ends must follow its start");jdbc.update("INSERT INTO scheduling_profiles(user_id,school_starts,school_ends) VALUES (?,?,?) ON CONFLICT(user_id) DO UPDATE SET school_starts=EXCLUDED.school_starts,school_ends=EXCLUDED.school_ends",id,start,end);return person(id);}
    public List<Person> people(){return users.findAll(org.springframework.data.domain.Sort.by("id")).stream().filter(AppUserEntity::isActive).map(u->person(u.getId())).toList();}
    public boolean available(Person person,Instant start,Instant end){
        if(person.role()==UserRole.BOSS)return true;
        var date=start.atZone(zone()).toLocalDate();
        if(!date.equals(end.minusNanos(1).atZone(zone()).toLocalDate())||person.unavailableDates().contains(date))return false;
        return person.availability().stream().anyMatch(w->w.dayOfWeek()==date.getDayOfWeek().getValue()&&!start.isBefore(date.atTime(w.startsAt()).atZone(zone()).toInstant())&&!end.isAfter(date.atTime(w.endsAt()).atZone(zone()).toInstant()));
    }
    public void grid(LocalTime time){if(time==null||time.getMinute()%5!=0||time.getSecond()!=0||time.getNano()!=0)throw bad("Use five-minute increments");}
    @Transactional public Department department(Long id,String name,Integer minimum,Long managerId){
        requireBoss();lock();if(name==null||name.isBlank()||name.strip().length()>80||minimum==null||minimum<0||minimum>20)throw bad("Choose a department name and minimum staff between 0 and 20");
        if(managerId!=null){var manager=users.findById(managerId).filter(AppUserEntity::isActive).orElseThrow(()->missing("Manager not found"));if(manager.getRole()!=UserRole.MANAGER)throw bad("Choose an active manager as department owner");}
        long value;
        if(id==null)value=jdbc.queryForObject("INSERT INTO departments(name,minimum_staff,manager_id) VALUES (?,?,?) RETURNING id",Long.class,name.strip(),minimum,managerId);
        else {if(jdbc.update("UPDATE departments SET name=?,minimum_staff=?,manager_id=? WHERE id=?",name.strip(),minimum,managerId,id)==0)throw missing("Department not found");value=id;}
        if(managerId!=null)jdbc.update("INSERT INTO employee_departments(user_id,department_id) VALUES (?,?) ON CONFLICT DO NOTHING",managerId,value);
        audit.record("DEPARTMENT_CONFIGURED","DEPARTMENT",value,"Department staffing and ownership updated");return departments().stream().filter(d->d.id()==value).findFirst().orElseThrow();
    }
    @Transactional public List<Hours> saveHours(List<Hours> values){
        requireBoss();lock();if(values==null||values.size()!=7||values.stream().map(Hours::dayOfWeek).distinct().count()!=7)throw bad("Provide all seven days");
        var old=hours();
        for(var h:values){grid(h.opensAt());grid(h.closesAt());if(h.dayOfWeek()<1||h.dayOfWeek()>7||!h.closesAt().isAfter(h.opensAt()))throw bad("Customer opening and closing times must be on the same day");var previous=old.get(h.dayOfWeek()-1);var start=h.staffStarts()==null?previous.staffStarts():h.staffStarts();var end=h.staffEnds()==null?previous.staffEnds():h.staffEnds();boolean closed=h.staffClosed()==null?previous.staffClosed():h.staffClosed();grid(start);grid(end);if(!end.isAfter(start)||!h.closed()&&(closed||start.isAfter(h.opensAt())||end.isBefore(h.closesAt())))throw bad("Working hours must contain customer opening hours, with the staff end after its start");jdbc.update("UPDATE store_hours SET opens_at=?,closes_at=?,closed=?,staff_starts=?,staff_ends=?,staff_closed=? WHERE day_of_week=?",h.opensAt(),h.closesAt(),h.closed(),start,end,closed,h.dayOfWeek());}
        audit.record("STORE_HOURS_CHANGED","STORE",1,"Store hours updated");return hours();
    }
    @Transactional public Person profile(long id,Integer desired,List<Window> availability,List<LocalDate> dates,List<Long> departmentIds){
        lock();var target=person(id);
        if(actor.requireId()!=id)throw new AccessDeniedException("Only the account owner changes availability and desired hours");
        if(target.role()==UserRole.BOSS)throw bad("Bosses are not automatically scheduled");
        var sorted=validateProfile(target,desired,availability,dates);
        if(departmentIds!=null){requireBoss();if(departmentIds.size()>30)throw bad("Too many departments");for(long dept:departmentIds)if(departments().stream().noneMatch(d->d.id()==dept))throw missing("Department not found");jdbc.update("DELETE FROM employee_departments WHERE user_id=?",id);for(long dept:new HashSet<>(departmentIds))jdbc.update("INSERT INTO employee_departments VALUES (?,?)",id,dept);}
        jdbc.update("INSERT INTO scheduling_profiles(user_id,desired_hours) VALUES (?,?) ON CONFLICT(user_id) DO UPDATE SET desired_hours=EXCLUDED.desired_hours",id,desired);
        jdbc.update("DELETE FROM availability_windows WHERE user_id=?",id);for(var w:sorted)jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (?,?,?,?)",id,w.dayOfWeek(),w.startsAt(),w.endsAt());

        audit.record("AVAILABILITY_UPDATED","USER",id,"Availability and desired hours updated; published shifts unchanged");return person(id);
    }
    List<Window> validateProfile(Person target,Integer desired,List<Window> availability,List<LocalDate> dates){
        if(desired==null||desired<0||desired>80||availability==null||availability.size()>28||dates==null)throw bad("Choose desired hours from 0 to 80 and a reasonable availability calendar");
        for(var w:availability){grid(w.startsAt());grid(w.endsAt());if(w.dayOfWeek()<1||w.dayOfWeek()>7||!w.endsAt().isAfter(w.startsAt()))throw bad("Availability windows must start and end on the same day");}
        var sorted=availability.stream().sorted(Comparator.comparingInt(Window::dayOfWeek).thenComparing(Window::startsAt)).toList();
        for(int i=1;i<sorted.size();i++)if(sorted.get(i-1).dayOfWeek()==sorted.get(i).dayOfWeek()&&sorted.get(i).startsAt().isBefore(sorted.get(i-1).endsAt()))throw bad("Availability windows cannot overlap");
        if(!new HashSet<>(dates).equals(new HashSet<>(target.unavailableDates())))throw bad("Use time-off requests to request dates off");
        return sorted;
    }
    void applyAvailability(long id,int desired,List<Window> windows){
        jdbc.update("INSERT INTO scheduling_profiles(user_id,desired_hours) VALUES (?,?) ON CONFLICT(user_id) DO UPDATE SET desired_hours=EXCLUDED.desired_hours",id,desired);
        jdbc.update("DELETE FROM availability_windows WHERE user_id=?",id);
        for(var w:windows)jdbc.update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (?,?,?,?)",id,w.dayOfWeek(),w.startsAt(),w.endsAt());
    }
    public ResponseStatusException bad(String message){return new ResponseStatusException(HttpStatus.BAD_REQUEST,message);}
    public ResponseStatusException missing(String message){return new ResponseStatusException(HttpStatus.NOT_FOUND,message);}
}
