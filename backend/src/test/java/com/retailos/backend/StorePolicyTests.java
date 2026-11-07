package com.retailos.backend;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @AutoConfigureMockMvc
class StorePolicyTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;
 @Test void bossDefaults()throws Exception{
  mvc.perform(put("/api/store-policy").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"defaultWeeklyHours\":400,\"slowSalesDays\":14}")).andExpect(status().isOk());
  mvc.perform(get("/api/scheduling/week?week=2030-06-03").with(onDuty("boss","BOSS"))).andExpect(jsonPath("$.budgetMinutes").value(24000));
  mvc.perform(put("/api/store-policy").with(onDuty("manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"defaultWeeklyHours\":1,\"slowSalesDays\":1}")).andExpect(status().isForbidden());
 }
 @Test void saleVsCorrection()throws Exception{
  jdbc.update("INSERT INTO sections(name) VALUES ('Uncategorized')");
  mvc.perform(patch("/api/products/1/field").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"field\":\"quantity\",\"value\":\"20\"}")).andExpect(status().isOk());
  assertNull(jdbc.queryForObject("SELECT last_sold_at FROM products WHERE id=1",java.sql.Timestamp.class));
  mvc.perform(post("/api/products/1/adjustments").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"change\":-1}")).andExpect(status().isOk());
  assertNotNull(jdbc.queryForObject("SELECT last_sold_at FROM products WHERE id=1",java.sql.Timestamp.class));
 }
 @Test void slowReport()throws Exception{
  jdbc.update("UPDATE products SET sales_tracking_since=CURRENT_TIMESTAMP-INTERVAL '40 days'");
  jdbc.update("UPDATE products SET last_sold_at=CURRENT_TIMESTAMP WHERE id=2");
  jdbc.update("UPDATE products SET quantity=0,backroom_quantity=0 WHERE id=3");
  mvc.perform(get("/api/inventory/slow-selling").with(onDuty("manager","MANAGER"))).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].id").value(1));
  mvc.perform(get("/api/inventory/slow-selling").with(onDuty("worker","EMPLOYEE"))).andExpect(status().isForbidden());
 }
 @Test void guardedInlineEdit()throws Exception{
  mvc.perform(patch("/api/products/1/field").with(onDuty("worker","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"field\":\"price\",\"value\":\"0\"}")).andExpect(status().isForbidden());
  jdbc.update("INSERT INTO sections(name) VALUES ('Uncategorized')");
  mvc.perform(patch("/api/products/1/field").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"field\":\"quantity\",\"value\":\"-5\"}")).andExpect(status().isBadRequest());
  assertEquals(24,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
 }
 @Test void bossNoRequest()throws Exception{
  mvc.perform(post("/api/scheduling/time-off").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"startsOn\":\"2030-06-03\",\"endsOn\":\"2030-06-03\"}")).andExpect(status().isBadRequest());
 }
 @Test void dailyScoped()throws Exception{
  var request=onDuty("manager","MANAGER");mvc.perform(get("/api/products").with(request));
  jdbc.update("INSERT INTO app_users(email,password_hash,birthday) VALUES ('team','test','1995-01-01'),('outsider','test','1995-01-01')");
  jdbc.update("INSERT INTO departments(name,manager_id) SELECT 'Dept',id FROM app_users WHERE email='manager'");
  jdbc.update("INSERT INTO employee_departments SELECT u.id,d.id FROM app_users u CROSS JOIN departments d WHERE u.email='team'");
  mvc.perform(get("/api/scheduling/daily-status?week=2030-06-03").with(request)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
 }
 @Test void projectedHoursExcludeUnpaidMeals()throws Exception{
  mvc.perform(get("/api/products").with(onDuty("boss","BOSS")));
  jdbc.update("INSERT INTO app_users(email,password_hash,birthday) VALUES ('projection','test','1995-01-01')");
  jdbc.update("INSERT INTO departments(name) VALUES ('Projection')");
  jdbc.update("INSERT INTO employee_departments SELECT u.id,d.id FROM app_users u CROSS JOIN departments d WHERE u.email='projection'");
  jdbc.update("INSERT INTO shifts(user_id,department_id,starts_at,ends_at) SELECT u.id,d.id,TIMESTAMPTZ '2030-06-03 09:00:00-07',TIMESTAMPTZ '2030-06-03 13:30:00-07' FROM app_users u CROSS JOIN departments d WHERE u.email='projection'");
  jdbc.update("INSERT INTO shift_breaks(shift_id,kind,starts_at,ends_at) SELECT id,'MEAL',TIMESTAMPTZ '2030-06-03 12:00:00-07',TIMESTAMPTZ '2030-06-03 12:30:00-07' FROM shifts");
  mvc.perform(get("/api/scheduling/daily-status?week=2030-06-03").with(onDuty("boss","BOSS"))).andExpect(status().isOk()).andExpect(jsonPath("$[0].projectedHours").value(4.0));
 }

}
