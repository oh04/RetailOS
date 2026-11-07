package com.retailos.backend;

import java.time.*;
import java.util.List;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

@RestController
@RequestMapping("/api/workforce")
public class AttendanceController {
 private final AttendanceService attendance;
 public AttendanceController(AttendanceService attendance){this.attendance=attendance;}
 @GetMapping("/clock-window") public AttendanceService.Window window(){return attendance.window();}
 @GetMapping("/attendance/people") public List<AttendanceService.Person> people(){return attendance.people();}
 @GetMapping("/attendance") @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
 public AttendanceService.Report report(@RequestParam long userId,@RequestParam LocalDate from,@RequestParam LocalDate through){return attendance.report(userId,from,through);}
 @org.springframework.context.annotation.Bean public static Clock attendanceClock(){return Clock.systemUTC();}
}
