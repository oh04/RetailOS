package com.retailos.backend;

import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/scheduling")
public class SchedulingController {
    private final SchedulingSetup setup;private final WeeklyScheduling weekly;private final CalloutService callouts;private final AvailabilityApprovals approvals;
    public SchedulingController(SchedulingSetup setup,WeeklyScheduling weekly,CalloutService callouts,AvailabilityApprovals approvals){this.setup=setup;this.weekly=weekly;this.callouts=callouts;this.approvals=approvals;}
    public record Configuration(String timeZone,List<SchedulingSetup.Department> departments,List<SchedulingSetup.Hours> storeHours,List<SchedulingSetup.Person> people){}
    @GetMapping("/configuration") public Configuration configuration(){return new Configuration(setup.zone().getId(),setup.actor().isManager()?setup.departments():setup.departments().stream().filter(d->setup.person(setup.actor().requireId()).departmentIds().contains(d.id())).map(d->new SchedulingSetup.Department(d.id(),d.name(),0,null)).toList(),setup.actor().isManager()?setup.hours():List.of(),setup.actor().isManager()?setup.people():List.of(setup.person(setup.actor().requireId())));}
    public record DepartmentChange(String name,Integer minimumStaff,Long managerId){}
    @PostMapping("/departments") public SchedulingSetup.Department create(@RequestBody DepartmentChange request){return setup.department(null,request.name(),request.minimumStaff(),request.managerId());}
    @PutMapping("/departments/{id}") public SchedulingSetup.Department change(@PathVariable long id,@RequestBody DepartmentChange request){return setup.department(id,request.name(),request.minimumStaff(),request.managerId());}
    @PutMapping("/store-hours") public List<SchedulingSetup.Hours> hours(@RequestBody List<SchedulingSetup.Hours> request){return setup.saveHours(request);}
    public record Profile(Integer desiredHours,List<SchedulingSetup.Window> availability,List<LocalDate> unavailableDates,List<Long> departmentIds){}
    @PutMapping("/people/{id}/availability") public SchedulingSetup.Person availability(@PathVariable long id,@RequestBody Profile request){return approvals.submit(id,request.desiredHours(),request.availability(),request.unavailableDates(),request.departmentIds());}
    public record School(java.time.LocalTime startsAt,java.time.LocalTime endsAt){}
    @PutMapping("/people/{id}/school-hours") public SchedulingSetup.Person school(@PathVariable long id,@RequestBody School request){return setup.school(id,request.startsAt(),request.endsAt());}
    public record Permit(LocalDate validThrough){}
    @PutMapping("/people/{id}/work-permit") public SchedulingSetup.Person permit(@PathVariable long id,@RequestBody Permit input){return setup.permit(id,input.validThrough());}
    public record Assignments(List<Long> departmentIds){}
    @PutMapping("/people/{id}/departments") public SchedulingSetup.Person assignments(@PathVariable long id,@RequestBody Assignments request){return setup.assign(id,request.departmentIds());}
    public record Budget(LocalDate week,Integer hours,Long revision){}
    @PutMapping("/budget") public WeeklyScheduling.Week budget(@RequestBody Budget request){return weekly.budget(request.week(),request.hours(),request.revision());}
    @GetMapping("/week") public WeeklyScheduling.Week week(@RequestParam LocalDate week){return weekly.week(week);}
    public record WeekAction(LocalDate week,List<Long> departmentIds,Long revision,Boolean replaceDraft,Boolean acceptCoverageGaps){}
    @PostMapping("/generate") public WeeklyScheduling.Week generate(@RequestBody WeekAction request){if(request.week()==null)throw setup.bad("Choose a week");return weekly.generate(request.week(),request.departmentIds(),request.revision(),Boolean.TRUE.equals(request.replaceDraft()));}
    @PostMapping({"/stagger-breaks","/prepare"}) public WeeklyScheduling.Week stagger(@RequestBody WeekAction request){if(request.week()==null)throw setup.bad("Choose a week");return weekly.restagger(request.week(),request.departmentIds(),request.revision());}
    @PostMapping("/publish") public WeeklyScheduling.Week publish(@RequestBody WeekAction request){if(request.week()==null)throw setup.bad("Choose a week");return weekly.publish(request.week(),request.revision(),request.departmentIds(),Boolean.TRUE.equals(request.acceptCoverageGaps()));}
    @PostMapping("/entries") public WeeklyScheduling.Week save(@RequestBody WeeklyScheduling.Change request){return weekly.save(request);}
    @DeleteMapping("/entries/{id}") public WeeklyScheduling.Week delete(@PathVariable long id,@RequestParam LocalDate week,@RequestParam long revision){return weekly.delete(week,id,revision);}
    public record CalloutNote(String reason){}
    @PostMapping("/shifts/{id}/callout") public CalloutService.Callout callout(@PathVariable long id,@RequestBody CalloutNote note){return callouts.report(id,note.reason());}
    @GetMapping("/callouts") public List<CalloutService.Callout> callouts(){return callouts.list();}
    @GetMapping("/callouts/{id}/replacements") public List<CalloutService.Replacement> suggestions(@PathVariable long id){return callouts.suggestions(id);}
    public record Replacement(long userId){}
    @PostMapping("/callouts/{id}/replace") public CalloutService.Callout replace(@PathVariable long id,@RequestBody Replacement request){return callouts.replace(id,request.userId());}
    @PostMapping("/callouts/{id}/acknowledge") public CalloutService.Callout acknowledge(@PathVariable long id){return callouts.acknowledge(id);}
    @GetMapping("/notifications") public List<CalloutService.Notification> notifications(){return callouts.notifications();}
    @PostMapping("/notifications/{id}/read") @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT) public void read(@PathVariable long id){callouts.read(id);}
}
