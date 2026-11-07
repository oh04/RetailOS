package com.retailos.backend;

import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@RestController
@RequestMapping("/api/store-policy")
public class StorePolicyController {
 private final SchedulingSetup setup;
 public StorePolicyController(SchedulingSetup setup){this.setup=setup;}
 public record Policy(int defaultWeeklyHours,int slowSalesDays){}
 @GetMapping public Policy get(){if(!setup.actor().isManager())throw new AccessDeniedException("Supervisor access required");return setup.jdbc().queryForObject("SELECT * FROM store_policy WHERE id=1",(r,n)->new Policy(r.getInt("default_weekly_hours"),r.getInt("slow_sales_days")));}
 @PutMapping @Transactional public Policy save(@RequestBody Policy input){setup.requireBoss();setup.lock();if(input.defaultWeeklyHours()<0||input.defaultWeeklyHours()>10000||input.slowSalesDays()<1||input.slowSalesDays()>3650)throw setup.bad("Choose 0–10000 weekly hours and 1–3650 days without sales");setup.jdbc().update("UPDATE store_policy SET default_weekly_hours=?,slow_sales_days=? WHERE id=1",input.defaultWeeklyHours(),input.slowSalesDays());setup.audit().record("STORE_POLICY_CHANGED","STORE",1,"Default weekly budget and slow-sales alert interval updated");return get();}
}
