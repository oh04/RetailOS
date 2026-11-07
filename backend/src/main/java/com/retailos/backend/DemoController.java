package com.retailos.backend;

import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDate;
import java.math.BigDecimal;

@RestController
public class DemoController {
    private final JdbcTemplate jdbc;
    private final ProductRepository products;
    private final SectionRepository sections;
    private final AppUserRepository users;
    private final TaskRepository tasks;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    public DemoController(JdbcTemplate jdbc, ProductRepository products, SectionRepository sections,
            AppUserRepository users, TaskRepository tasks, PasswordEncoder encoder, AuditService audit) {
        this.jdbc=jdbc; this.products=products; this.sections=sections; this.users=users;
        this.tasks=tasks; this.encoder=encoder; this.audit=audit;
    }
    public record Result(String message, int products, int tasks) {}
    @PostMapping("/api/demo/seed") @Transactional public Result seed() {
        jdbc.execute("SELECT pg_advisory_xact_lock(771809)");
        if (jdbc.queryForObject("SELECT count(*) FROM demo_imports WHERE name='store-demo-v1'", Integer.class)>0)
            return new Result("Demo data is already loaded. Your existing records were kept.",0,0);
        String[] areas={"Grocery","Dairy","Household","Personal Care","Pet Care","Drinks"};
        for(String area:areas) if(sections.findByNameIgnoreCase(area).isEmpty()) sections.save(new SectionEntity(area));
        String[] names={"Whole Milk","Greek Yogurt","Cheddar Cheese","Wheat Bread","Brown Rice","Pasta","Tomato Soup","Oat Cereal","Paper Towels","Dish Soap","Laundry Detergent","Trash Bags","Shampoo","Toothpaste","Hand Soap","Dog Food","Cat Treats","Sparkling Water","Orange Juice","Ground Coffee","Butter","Eggs","Olive Oil","Peanut Butter"};
        int[] section={1,1,1,0,0,0,0,0,2,2,2,2,3,3,3,4,4,5,5,0,1,1,0,0};
        int[] capacities={24,36,20,30,18,40,48,24,12,20,8,16,18,24,30,6,20,48,24,16,24,36,12,20};
        String[] prices={"3.49","1.29","4.59","2.79","3.99","1.89","2.19","4.29","7.49","3.29","12.99","6.49","5.99","3.49","2.49","18.99","4.99","0.99","4.49","8.99","4.29","3.99","9.49","3.79"};
        for(int i=0;i<names.length;i++) {
            int capacity=capacities[i]; int floor=i%4==0 ? Math.max(0,capacity/10) : Math.max(1,capacity*(i%3+1)/4);
            var p=new ProductEntity(names[i],floor); p.setCategory(areas[section[i]]); p.setFloorCapacity(capacity);
            p.setBackroomQuantity(i%5==0 ? 0 : capacity*2); p.setPrice(new BigDecimal(prices[i]));
            if(section[i]==1 || i==3 || i==18) p.setExpirationDate(LocalDate.now().plusDays(i%9-2));
            var saved=products.saveAndFlush(p);
            jdbc.update("INSERT INTO stock_batches(product_id,floor_quantity,backroom_quantity,expiration_date) VALUES (?,?,?,?)",saved.getId(),saved.getQuantity(),saved.getBackroomQuantity(),saved.getExpirationDate());
            audit.record("PRODUCT_CREATED","PRODUCT",saved.getId(),"Fictional demo inventory received");
        }
        String[] staff={"alex.demo@example.test","sam.demo@example.test","jordan.demo@example.test"};
        Long[] ids=new Long[3];
        for(int i=0;i<staff.length;i++) {
            String email=staff[i];
            var account=users.findByEmail(email).orElseGet(() -> users.save(new AppUserEntity(email,encoder.encode(java.util.UUID.randomUUID().toString()))));
            if(account.getBirthday()==null){account.setBirthday(LocalDate.of(1995,6,15));users.save(account);}
            ids[i]=account.getId();
        }
        String[] titles={"Check dairy dates","Face the grocery shelves","Refill hand soap display","Review tomorrow's delivery","Count pet food stock","Check shelf price labels","Clear receiving area","Rotate juice stock","Check damaged packaging","Clean checkout counters","Review low-stock products","Organize backroom locations"};
        for(int i=0;i<titles.length;i++) {
            var task=new TaskEntity(titles[i]); task.setDueDate(LocalDate.now().plusDays(i%6-2));
            task.setPriority(TaskPriority.values()[i%3]); task.setStatus(TaskStatus.values()[i%3]); task.setAssigneeId(ids[i%3]);
            var saved=tasks.saveAndFlush(task); audit.record("TASK_CREATED","TASK",saved.getId(),"Fictional demo task added");
        }
        jdbc.update("INSERT INTO demo_imports(name) VALUES ('store-demo-v1')");
        return new Result("Added fictional demo inventory, sections, employees, and tasks. Existing records were kept.",names.length,titles.length);
    }
}
