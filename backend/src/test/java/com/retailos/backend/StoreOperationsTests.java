package com.retailos.backend;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
@WithMockUser(username="manager@example.test",roles="MANAGER")
class StoreOperationsTests extends DatabaseTests {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AppUserRepository users;
    @Autowired BackroomService backroom;
    @BeforeEach void account() { users.saveAndFlush(new AppUserEntity("manager@example.test","not-a-login-hash")); }
    private void configure(int quantity,int capacity,int back,int percent) {
        jdbc.update("UPDATE products SET quantity=?,floor_capacity=?,backroom_quantity=?,alert_percent=? WHERE id=1",quantity,capacity,back,percent);
        jdbc.update("UPDATE stock_batches SET floor_quantity=?,backroom_quantity=? WHERE product_id=1",quantity,back);
    }
    @Test void roundsAlerts() throws Exception {
        configure(1,5,10,20);
        mvc.perform(get("/api/backroom/priorities")).andExpect(status().isOk()).andExpect(jsonPath("$[0].alertAt").value(1)).andExpect(jsonPath("$[0].pullQuantity").value(4));
        configure(20,100,120,20);
        mvc.perform(get("/api/backroom/priorities")).andExpect(jsonPath("$[0].alertAt").value(20)).andExpect(jsonPath("$[0].pullQuantity").value(80));
        configure(1,3,2,20);
        mvc.perform(get("/api/products/page").param("lowStock","true")).andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1));
    }
    @Test void pullsOnlyAvailableStock() throws Exception {
        configure(2,20,7,20);
        var result=mvc.perform(post("/api/backroom/priorities/1/pull").with(csrf()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.quantity").value(7)).andExpect(jsonPath("$.status").value("STARTED")).andReturn();
        long id=((Number)com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(),"$.id")).longValue();
        assertEquals(2,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
        mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":7}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COMPLETED"));
        assertEquals(9,jdbc.queryForObject("SELECT quantity+backroom_quantity FROM products WHERE id=1",Integer.class));
        assertEquals(0,jdbc.queryForObject("SELECT backroom_quantity FROM products WHERE id=1",Integer.class));
        assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM backroom_pulls",Integer.class));
        mvc.perform(post("/api/backroom/priorities/1/pull").with(csrf())).andExpect(status().isConflict());
    }
    @Test void ignoresStockWithoutBackroom() throws Exception {
        configure(0,100,0,20);
        mvc.perform(get("/api/backroom/priorities")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/backroom/summary")).andExpect(jsonPath("$.lowStockCount").value(1)).andExpect(jsonPath("$.priorityCount").value(0));
    }
    @Test void competingPullsDoNotDuplicateStock() throws Exception {
        configure(0,100,200,20);
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var start=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Long> work=() -> {
                var context=org.springframework.security.core.context.SecurityContextHolder.createEmptyContext();
                context.setAuthentication(org.springframework.security.authentication.UsernamePasswordAuthenticationToken.authenticated("manager@example.test",null,java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_MANAGER"))));
                org.springframework.security.core.context.SecurityContextHolder.setContext(context);
                try { start.await(); return backroom.start(1).id(); }
                catch(org.springframework.web.server.ResponseStatusException expected) { return null; }
                finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
            };
            var first=pool.submit(work);var second=pool.submit(work);start.countDown();
            Long a=first.get(10,java.util.concurrent.TimeUnit.SECONDS),b=second.get(10,java.util.concurrent.TimeUnit.SECONDS);
            assertTrue((a==null)!=(b==null));
            assertEquals(0,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
            backroom.finish(a==null?b:a,100,false);
            assertEquals(100,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
            assertEquals(100,jdbc.queryForObject("SELECT backroom_quantity FROM products WHERE id=1",Integer.class));
            assertEquals(1,jdbc.queryForObject("SELECT count(*) FROM backroom_pulls",Integer.class));
        } finally { pool.shutdownNow(); }
    }
    @Test void savesOnlyOwnSettings() throws Exception {
        users.saveAndFlush(new AppUserEntity("other@example.test","not-a-login-hash"));
        String settings="{\"birthday\":\"1995-06-15\",\"displayName\":\"Omar\",\"phone\":\"555-010-1234\",\"theme\":\"DARK\",\"textScale\":130,\"pageSize\":50}";
        mvc.perform(put("/api/account/settings").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(settings)).andExpect(status().isOk()).andExpect(jsonPath("$.theme").value("DARK"));
        mvc.perform(get("/api/account/settings")).andExpect(jsonPath("$.textScale").value(130)).andExpect(jsonPath("$.pageSize").value(50));
        mvc.perform(get("/api/account/settings").with(onDuty("other@example.test","EMPLOYEE"))).andExpect(jsonPath("$.theme").value("SYSTEM"));
    }
    @Test void rejectsInvalidPreferences() throws Exception {
        mvc.perform(put("/api/account/settings").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"birthday\":\"1995-06-15\",\"displayName\":\"\",\"phone\":\"\",\"theme\":\"DARK\",\"textScale\":300,\"pageSize\":50}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/account/settings").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"birthday\":\"1995-06-15\",\"displayName\":\"\",\"phone\":\"\",\"theme\":\"DARK\",\"textScale\":100,\"pageSize\":200}")).andExpect(status().isBadRequest());
    }
    @Test void managerCreatesSections() throws Exception {
        mvc.perform(post("/api/sections").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" Dairy \"}")).andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Dairy"));
        mvc.perform(post("/api/sections").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"dairy\"}")).andExpect(status().isConflict());
        mvc.perform(post("/api/sections").with(csrf()).with(onDuty("employee@example.test","EMPLOYEE")).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Other\"}")).andExpect(status().isForbidden());
    }
    @Test void storesPriceAndFloorSettings() throws Exception {
        mvc.perform(post("/api/products").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Apples\",\"quantity\":3,\"floorCapacity\":20,\"backroomQuantity\":30,\"alertPercent\":25,\"price\":2.49}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.price").value(2.49)).andExpect(jsonPath("$.floorCapacity").value(20));
        mvc.perform(post("/api/products").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Invalid\",\"quantity\":10,\"floorCapacity\":5}")).andExpect(status().isBadRequest());
        assertEquals(4,jdbc.queryForObject("SELECT count(*) FROM products",Integer.class));
        mvc.perform(post("/api/products").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Invalid price\",\"quantity\":0,\"price\":-1}")).andExpect(status().isBadRequest());
    }
    @Test void seedsOnceWithoutReplacingRecords() throws Exception {
        mvc.perform(post("/api/demo/seed").with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.products").value(24));
        mvc.perform(post("/api/demo/seed").with(csrf())).andExpect(jsonPath("$.products").value(0));
        assertEquals(27,jdbc.queryForObject("SELECT count(*) FROM products",Integer.class));
        assertEquals("Whole Milk",jdbc.queryForObject("SELECT name FROM products WHERE id=1",String.class));
        assertEquals(12,jdbc.queryForObject("SELECT count(*) FROM tasks",Integer.class));
        mvc.perform(post("/api/demo/seed").with(csrf()).with(onDuty("employee@example.test","EMPLOYEE"))).andExpect(status().isForbidden());
    }
    @Test void deletingSectionKeepsProducts() throws Exception {
        jdbc.update("INSERT INTO sections(name) VALUES ('Dairy')");
        long id=jdbc.queryForObject("SELECT id FROM sections WHERE name='Dairy'",Long.class);
        jdbc.update("UPDATE products SET category='dAiRy' WHERE id=1");
        mvc.perform(delete("/api/sections/{id}",id).with(csrf()).with(onDuty("employee@example.test","EMPLOYEE"))).andExpect(status().isForbidden());
        mvc.perform(delete("/api/sections/{id}",id).with(csrf())).andExpect(status().isNoContent());
        assertEquals("Uncategorized",jdbc.queryForObject("SELECT category FROM products WHERE id=1",String.class));
        assertEquals(3,jdbc.queryForObject("SELECT count(*) FROM products",Integer.class));
        long fallback=jdbc.queryForObject("SELECT id FROM sections WHERE name='Uncategorized'",Long.class);
        mvc.perform(delete("/api/sections/{id}",fallback).with(csrf())).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/sections/{id}",id).with(csrf())).andExpect(status().isNotFound());
    }
    @Test void requiresPhoneInSettings() throws Exception {
        for(String phone:new String[]{"", "   ", "-------", "abc123", "5551234", "55512345678"}) {
            mvc.perform(put("/api/account/settings").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"birthday\":\"1995-06-15\",\"displayName\":\"Omar\",\"phone\":\""+phone+"\",\"theme\":\"DARK\",\"textScale\":100,\"pageSize\":20}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.phone").isString());
        }
    }
}
