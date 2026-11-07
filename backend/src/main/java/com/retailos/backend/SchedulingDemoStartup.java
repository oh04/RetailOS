package com.retailos.backend;

import java.time.*;
import java.util.List;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@Component
@ConditionalOnProperty(name="retailos.scheduling-demo.enabled",havingValue="true")
public class SchedulingDemoStartup implements ApplicationRunner {
    private final SchedulingDemo demo;private final SchedulingSetup setup;private final WeeklyScheduling scheduling;
    public SchedulingDemoStartup(SchedulingDemo demo,SchedulingSetup setup,WeeklyScheduling scheduling){this.demo=demo;this.setup=setup;this.scheduling=scheduling;}
    @Override public void run(ApplicationArguments arguments){
        var previous=SecurityContextHolder.getContext().getAuthentication();
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated("system",null,List.of(new SimpleGrantedAuthority("ROLE_BOSS"))));
        try{
            var seeded=demo.seed();LocalDate week=LocalDate.now(setup.zone()).with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY));
            var departments=setup.departments().stream().filter(d->List.of("Grocery","Dairy","Household").contains(d.name())).map(SchedulingSetup.Department::id).toList();
            int existing=setup.jdbc().queryForObject("SELECT count(*) FROM schedule_department_state WHERE week_start=?",Integer.class,week);
            if(existing==0&&!departments.isEmpty())scheduling.generate(week,departments,null,false);
            var draft=scheduling.week(week);
            org.slf4j.LoggerFactory.getLogger(SchedulingDemoStartup.class).info("SCHEDULING_DEMO_READY: week={}, addedEmployees={}, addedManagers={}, draftEntries={}, coverageGaps={}, blockingErrors={}; no publication performed",week,seeded.employees(),seeded.managers(),draft.entries().size(),draft.issues().stream().filter(i->i.kind().equals("COVERAGE")).count(),draft.issues().stream().filter(i->i.kind().equals("ERROR")).count());
        }finally{SecurityContextHolder.getContext().setAuthentication(previous);}
    }
}
