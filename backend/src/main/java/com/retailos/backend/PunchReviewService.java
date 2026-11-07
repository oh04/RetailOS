package com.retailos.backend;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@Service
public class PunchReviewService {
 private final SchedulingSetup setup;private final AttendanceService attendance;
 public PunchReviewService(SchedulingSetup setup,AttendanceService attendance){this.setup=setup;this.attendance=attendance;}
 public record Entry(long id,long userId,Instant clockIn,Instant clockOut,Long shiftId,String department,String source){}
 public record Correction(long id,long userId,String name,Long timeEntryId,Long shiftId,Instant originalIn,Instant originalOut,Instant proposedIn,Instant proposedOut,String reason,String status,Instant createdAt,Long reviewedBy,String reviewNote){}
 private static Instant time(java.sql.ResultSet r,String field)throws java.sql.SQLException{var value=r.getTimestamp(field);return value==null?null:value.toInstant();}
 private java.sql.Timestamp timestamp(Instant value){return value==null?null:java.sql.Timestamp.from(value);}
 private boolean controls(long id){
  if(setup.actor().isBoss())return true;
  var u=setup.users().findById(id).orElse(null);
  return setup.actor().isManager()&&u!=null&&u.getRole()==UserRole.EMPLOYEE&&setup.jdbc().queryForObject("SELECT count(*) FROM employee_departments e JOIN departments d ON d.id=e.department_id WHERE e.user_id=? AND d.manager_id=?",Integer.class,id,setup.actor().requireId())>0;
 }
 public List<Entry> entries(LocalDate from,LocalDate through){if(from==null||through==null||through.isBefore(from)||java.time.temporal.ChronoUnit.DAYS.between(from,through)>93)throw setup.bad("Choose up to 94 days");return setup.jdbc().query("SELECT * FROM time_entries WHERE user_id=? AND clock_in<? AND (clock_out IS NULL OR clock_out>?) ORDER BY clock_in DESC,id DESC",(r,n)->new Entry(r.getLong("id"),r.getLong("user_id"),time(r,"clock_in"),time(r,"clock_out"),r.getObject("scheduled_shift_id",Long.class),r.getString("scheduled_department"),r.getString("entry_source")),setup.actor().requireId(),timestamp(through.plusDays(1).atStartOfDay(setup.zone()).toInstant()),timestamp(from.atStartOfDay(setup.zone()).toInstant()));}
 private List<Correction> query(String where,Object...args){return setup.jdbc().query("SELECT c.*,u.display_name FROM punch_corrections c JOIN app_users u ON u.id=c.user_id WHERE "+where+" ORDER BY c.id DESC",(r,n)->new Correction(r.getLong("id"),r.getLong("user_id"),r.getString("display_name"),r.getObject("time_entry_id",Long.class),r.getObject("shift_id",Long.class),time(r,"original_in"),time(r,"original_out"),time(r,"proposed_in"),time(r,"proposed_out"),r.getString("reason"),r.getString("status"),time(r,"created_at"),r.getObject("reviewed_by",Long.class),r.getString("review_note")),args);}
 public List<Correction> list(){long own=setup.actor().requireId();return query("c.user_id=? OR c.status='PENDING'",own).stream().filter(c->c.userId()==own||controls(c.userId())).limit(100).toList();}
 private Entry entry(long id){return setup.jdbc().query("SELECT * FROM time_entries WHERE id=? FOR UPDATE",(r,n)->new Entry(r.getLong("id"),r.getLong("user_id"),time(r,"clock_in"),time(r,"clock_out"),r.getObject("scheduled_shift_id",Long.class),r.getString("scheduled_department"),r.getString("entry_source")),id).stream().findFirst().orElseThrow(()->setup.missing("Punch not found"));}
 private void interval(Instant start,Instant end){if(start==null||end==null||!end.isAfter(start)||end.isAfter(attendance.now()))throw setup.bad("Enter actual start and end times, ending no later than now");if(start.isBefore(Instant.parse("2000-01-01T00:00:00Z")))throw setup.bad("Choose a date from 2000 onward");}
 private void noOverlap(long userId,Long except,Instant start,Instant end){int count=setup.jdbc().queryForObject("SELECT count(*) FROM time_entries WHERE user_id=? AND (?::bigint IS NULL OR id<>?) AND clock_in<? AND (clock_out IS NULL OR clock_out>?)",Integer.class,userId,except,except,timestamp(end),timestamp(start));if(count>0)throw setup.bad("These times overlap another punch. Correct that record or split the work into separate segments");}
 @Transactional public Correction submit(Long entryId,Long shiftId,Instant start,Instant end,String reason){
  setup.lock();long own=setup.actor().requireId();interval(start,end);if(reason==null||reason.isBlank()||reason.length()>500)throw setup.bad("Explain the correction in at most 500 characters");
  Entry old=entryId==null?null:entry(entryId);if(old!=null&&old.userId()!=own)throw new AccessDeniedException("Request corrections only for your own punches");
  if(old!=null)shiftId=old.shiftId();
  if(shiftId!=null&&setup.jdbc().queryForObject("SELECT count(*) FROM shifts WHERE id=? AND user_id=?",Integer.class,shiftId,own)==0)throw setup.bad("Choose one of your own posted shifts");
  noOverlap(own,entryId,start,end);
  long id=setup.jdbc().queryForObject("INSERT INTO punch_corrections(user_id,time_entry_id,shift_id,original_in,original_out,proposed_in,proposed_out,reason) VALUES (?,?,?,?,?,?,?,?) RETURNING id",Long.class,own,entryId,shiftId,timestamp(old==null?null:old.clockIn()),timestamp(old==null?null:old.clockOut()),timestamp(start),timestamp(end),reason.strip());
  setup.audit().record("PUNCH_CORRECTION_REQUESTED","USER",own,"Request "+id+"; recorded hours unchanged");notifyReviewers(own);return query("c.id=?",id).getFirst();
 }
 private void notifyReviewers(long owner){for(var user:setup.users().findAll())if(user.isActive()&&user.getId()!=owner&&(user.getRole()==UserRole.BOSS||user.getRole()==UserRole.MANAGER&&setup.jdbc().queryForObject("SELECT count(*) FROM employee_departments e JOIN departments d ON d.id=e.department_id WHERE e.user_id=? AND d.manager_id=?",Integer.class,owner,user.getId())>0))setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",user.getId(),"A punch correction needs review in Team → Hours.");}
 @Transactional public void cancel(long id){setup.lock();var c=query("c.id=?",id).stream().findFirst().orElseThrow(()->setup.missing("Request not found"));if(c.userId()!=setup.actor().requireId())throw new AccessDeniedException("Cancel only your own request");if(!c.status().equals("PENDING"))throw setup.bad("This request was already reviewed");setup.jdbc().update("UPDATE punch_corrections SET status='CANCELLED' WHERE id=?",id);setup.audit().record("PUNCH_CORRECTION_CANCELLED","USER",c.userId(),"Request "+id);}
 @Transactional public void decide(long id,boolean approve,String note){
  setup.lock();var c=query("c.id=?",id).stream().findFirst().orElseThrow(()->setup.missing("Request not found"));if(c.userId()==setup.actor().requireId()||!controls(c.userId()))throw new AccessDeniedException("A supervisor must review this person's request");if(!c.status().equals("PENDING"))throw setup.bad("This request was already reviewed");if(note!=null&&note.length()>500)throw setup.bad("Review notes must be at most 500 characters");
  setup.jdbc().queryForList("SELECT id FROM app_users WHERE id=? FOR UPDATE",c.userId());
  if(approve){interval(c.proposedIn(),c.proposedOut());noOverlap(c.userId(),c.timeEntryId(),c.proposedIn(),c.proposedOut());
   if(c.timeEntryId()!=null){var old=entry(c.timeEntryId());if(!Objects.equals(old.clockIn(),c.originalIn())||!Objects.equals(old.clockOut(),c.originalOut()))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"This punch changed after the request. Ask the worker to submit an updated correction");setup.jdbc().update("UPDATE time_entries SET clock_in=?,clock_out=? WHERE id=?",timestamp(c.proposedIn()),timestamp(c.proposedOut()),c.timeEntryId());}
   else {
    Long shift=c.shiftId();Instant plannedStart=null,plannedEnd=null;String department=null;
    if(shift!=null){var plans=setup.jdbc().query("SELECT s.starts_at,s.ends_at,d.name FROM shifts s LEFT JOIN departments d ON d.id=s.department_id WHERE s.id=? AND s.user_id=?",(r,n)->new Object[]{r.getTimestamp(1).toInstant(),r.getTimestamp(2).toInstant(),r.getString(3)},shift,c.userId());if(plans.isEmpty())throw setup.bad("The selected shift changed or was removed. Submit a new correction");plannedStart=(Instant)plans.getFirst()[0];plannedEnd=(Instant)plans.getFirst()[1];department=(String)plans.getFirst()[2];}
    setup.jdbc().update("INSERT INTO time_entries(user_id,clock_in,clock_out,scheduled_shift_id,scheduled_start,scheduled_end,scheduled_department,entry_source) VALUES (?,?,?,?,?,?,?,'CORRECTION')",c.userId(),timestamp(c.proposedIn()),timestamp(c.proposedOut()),shift,timestamp(plannedStart),timestamp(plannedEnd),department);
   }
  }
  setup.jdbc().update("UPDATE punch_corrections SET status=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP,review_note=? WHERE id=?",approve?"APPROVED":"DENIED",setup.actor().requireId(),note==null?"":note.strip(),id);setup.audit().record(approve?"PUNCH_CORRECTION_APPROVED":"PUNCH_CORRECTION_DENIED","USER",c.userId(),"Request "+id+"; original and proposed times retained");setup.jdbc().update("INSERT INTO staff_notifications(user_id,message) VALUES (?,?)",c.userId(),"Your punch correction was "+(approve?"approved":"denied")+".");
 }
}
