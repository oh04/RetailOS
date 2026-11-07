package com.retailos.backend;
import java.time.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
public class HomeController {
 private final SchedulingSetup setup;
 public HomeController(SchedulingSetup setup){this.setup=setup;}
 @GetMapping("/api/home") public Map<String,Object> home(){
  boolean manager=setup.actor().isManager();long own=setup.actor().requireId();var today=LocalDate.now(setup.zone());var start=java.sql.Timestamp.from(today.atStartOfDay(setup.zone()).toInstant());var end=java.sql.Timestamp.from(today.plusDays(1).atStartOfDay(setup.zone()).toInstant());
  String scope=manager?"":" AND user_id="+own;
  int shifts=setup.jdbc().queryForObject("SELECT count(*) FROM shifts WHERE starts_at>=? AND starts_at<?"+scope,Integer.class,start,end);
  int working=setup.jdbc().queryForObject("SELECT count(*) FROM time_entries WHERE clock_out IS NULL"+scope,Integer.class);
  var tasks=setup.jdbc().queryForList("SELECT title,priority,due_date FROM tasks WHERE status<>'DONE'"+(manager?"":" AND assignee_id="+own)+" ORDER BY CASE priority WHEN 'HIGH' THEN 0 WHEN 'MEDIUM' THEN 1 ELSE 2 END,due_date NULLS LAST,id LIMIT 4");
  return Map.of("date",today,"scheduledToday",shifts,"clockedIn",working,"tasks",tasks);
 }
}
