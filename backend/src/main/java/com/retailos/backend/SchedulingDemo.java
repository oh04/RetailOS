package com.retailos.backend;

import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.*;
import java.util.*;

@RestController
public class SchedulingDemo {
    private final SchedulingSetup setup;private final PasswordEncoder encoder;
    public SchedulingDemo(SchedulingSetup setup,PasswordEncoder encoder){this.setup=setup;this.encoder=encoder;}
    public record Result(String message,int employees,int managers){}
    @PostMapping("/api/scheduling/demo") @Transactional public Result seed(){
        setup.requireBoss();setup.lock();
        if(setup.jdbc().queryForObject("SELECT count(*) FROM scheduling_demo_imports WHERE name='staff-v1'",Integer.class)>0)return new Result("Scheduling demo staff are already loaded. Existing people and schedules were kept.",0,0);
        String[] departments={"Grocery","Dairy","Household"};String[] owners={"Morgan","Taylor","Casey"};List<Long> depts=new ArrayList<>();
        for(int i=0;i<departments.length;i++){
            long manager=person(owners[i],"manager"+(i+1)+".schedule@example.test",UserRole.MANAGER,i);
            var found=setup.jdbc().query("SELECT id FROM departments WHERE lower(name)=lower(?)",(r,n)->r.getLong(1),departments[i]);
            long dept;
            if(found.isEmpty())dept=setup.jdbc().queryForObject("INSERT INTO departments(name,minimum_staff,manager_id) VALUES (?,1,?) RETURNING id",Long.class,departments[i],manager);
            else dept=found.getFirst();
            depts.add(dept);setup.jdbc().update("INSERT INTO employee_departments VALUES (?,?) ON CONFLICT DO NOTHING",manager,dept);
        }
        String[] names={"Avery","Riley","Quinn","Jamie","Drew","Reese","Skyler","Emerson","Blake","Rowan","Parker","Hayden","Cameron","Dakota","Finley","River","Sage","Phoenix","Ellis","Robin","Kai","Harper","Logan","Charlie","Alexis","Jules","Shawn","Kendall","Marley","Payton"};
        for(int i=0;i<names.length;i++){
            long id=person(names[i],"worker"+(i+1)+".schedule@example.test",UserRole.EMPLOYEE,i+3);
            setup.jdbc().update("INSERT INTO employee_departments VALUES (?,?) ON CONFLICT DO NOTHING",id,depts.get(i%3));
            if(i%4==0)setup.jdbc().update("INSERT INTO employee_departments VALUES (?,?) ON CONFLICT DO NOTHING",id,depts.get((i+1)%3));
        }
        setup.jdbc().update("INSERT INTO scheduling_demo_imports VALUES ('staff-v1')");setup.audit().record("SCHEDULING_DEMO_LOADED","STORE",1,"Added fictional staff with availability; no schedules published");
        return new Result("Added 30 fictional employees and 3 department managers with varied availability and desired hours. No schedule was published.",30,3);
    }
    private long person(String name,String email,UserRole role,int index){
        var existing=setup.users().findByEmail(email);if(existing.isPresent())return existing.get().getId();
        var user=new AppUserEntity(email,encoder.encode(UUID.randomUUID().toString()));user.setBirthday(LocalDate.of(1995,6,15));user.setRole(role);user.updateSettings(name+" Demo",String.format("(555)-010-%04d",1000+index),"SYSTEM",100,20);var saved=setup.users().saveAndFlush(user);long id=saved.getId();
        setup.jdbc().update("INSERT INTO scheduling_profiles(user_id,desired_hours) VALUES (?,?)",id,role==UserRole.MANAGER?36:16+(index%4)*8);
        for(int day=1;day<=7;day++){
            if((index+day)%7==0)continue;
            LocalTime start=index%4==0?LocalTime.of(9,0):index%4==1?LocalTime.of(12,0):LocalTime.of(9,0);
            LocalTime end=index%4==0?LocalTime.of(17,30):LocalTime.of(21,0);
            setup.jdbc().update("INSERT INTO availability_windows(user_id,day_of_week,starts_at,ends_at) VALUES (?,?,?,?)",id,day,start,end);
        }
        return id;
    }
}
