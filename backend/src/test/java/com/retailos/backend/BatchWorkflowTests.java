package com.retailos.backend;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class BatchWorkflowTests extends DatabaseTests {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired AppUserRepository users;
    @BeforeEach void setup() {
        users.saveAndFlush(new AppUserEntity("employee@example.test","not-a-login-hash"));
        users.saveAndFlush(new AppUserEntity("other@example.test","not-a-login-hash"));
        users.saveAndFlush(new AppUserEntity("manager@example.test","not-a-login-hash"));
        jdbc.update("UPDATE products SET quantity=2,floor_capacity=20,backroom_quantity=30 WHERE id=1");
        jdbc.update("UPDATE stock_batches SET floor_quantity=2,backroom_quantity=30,expiration_date=? WHERE product_id=1",LocalDate.now().plusDays(1));
    }
    private org.springframework.test.web.servlet.request.RequestPostProcessor employee() {return onDuty("employee@example.test","EMPLOYEE");}
    private org.springframework.test.web.servlet.request.RequestPostProcessor manager() {return onDuty("manager@example.test","MANAGER");}
    private long start() throws Exception {
        var result=mvc.perform(post("/api/backroom/priorities/1/pull").with(employee()).with(csrf())).andExpect(status().isOk()).andReturn();
        return ((Number)com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(),"$.id")).longValue();
    }
    @Test void reservesWithoutMovingAndFinishesOnce() throws Exception {
        long id=start();
        assertEquals(2,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
        mvc.perform(get("/api/backroom/priorities").with(employee())).andExpect(jsonPath("$.length()").value(0));
        for(int n=0;n<2;n++)mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(employee()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":18}")).andExpect(status().isOk());
        assertEquals(20,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
        assertEquals(12,jdbc.queryForObject("SELECT backroom_quantity FROM products WHERE id=1",Integer.class));
        assertEquals(20,jdbc.queryForObject("SELECT sum(floor_quantity) FROM stock_batches WHERE product_id=1",Integer.class));
    }
    @Test void supportsPartialPlacementAndCancellation() throws Exception {
        long id=start();
        mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(employee()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":5}")).andExpect(status().isOk()).andExpect(jsonPath("$.completedQuantity").value(5));
        assertEquals(7,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
        assertEquals(25,jdbc.queryForObject("SELECT backroom_quantity FROM products WHERE id=1",Integer.class));
    }
    @Test void cancellationLeavesQuantitiesUnchanged() throws Exception {
        long id=start();
        mvc.perform(post("/api/backroom/pulls/{id}/cancel",id).with(employee()).with(csrf())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertEquals(2,jdbc.queryForObject("SELECT quantity FROM products WHERE id=1",Integer.class));
        mvc.perform(get("/api/backroom/priorities").with(employee())).andExpect(jsonPath("$.length()").value(1));
    }
    @Test void protectsOtherWorkersAndReservedStock() throws Exception {
        long id=start();
        mvc.perform(get("/api/backroom/pulls").with(onDuty("other@example.test","EMPLOYEE"))).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(onDuty("other@example.test","EMPLOYEE")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":18}")).andExpect(status().isForbidden());
        mvc.perform(delete("/api/products/1").with(manager()).with(csrf())).andExpect(status().isConflict());
        mvc.perform(post("/api/products/1/adjustments").with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"change\":1}")).andExpect(status().isConflict());
        mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(employee()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":19}")).andExpect(status().isBadRequest());
    }
    @Test void receivesSeparateDatesAndSkipsExpiredStock() throws Exception {
        jdbc.update("UPDATE stock_batches SET expiration_date=? WHERE product_id=1",LocalDate.now().minusDays(1));
        mvc.perform(post("/api/products/1/batches").with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"floorQuantity\":0,\"backroomQuantity\":20,\"expirationDate\":\""+LocalDate.now().plusDays(7)+"\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        long id=start();
        mvc.perform(post("/api/backroom/pulls/{id}/complete",id).with(employee()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"quantity\":18}")).andExpect(status().isOk());
        assertEquals(30,jdbc.queryForObject("SELECT backroom_quantity FROM stock_batches WHERE product_id=1 AND expiration_date<?",Integer.class,LocalDate.now()));
        assertEquals(2,jdbc.queryForObject("SELECT backroom_quantity FROM stock_batches WHERE product_id=1 AND expiration_date>?",Integer.class,LocalDate.now()));
    }
    @Test void inlineExpirationRequiresManager() throws Exception {
        long id=jdbc.queryForObject("SELECT id FROM stock_batches WHERE product_id=1",Long.class);
        String body="{\"expirationDate\":\"2035-01-01\"}";
        mvc.perform(patch("/api/inventory/batches/{id}/expiration",id).with(employee()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/inventory/batches/{id}/expiration",id).with(manager()).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        mvc.perform(get("/api/inventory/expiration-batches").with(employee()).param("through","2035-01-01")).andExpect(status().isOk()).andExpect(jsonPath("$[0].expirationDate").value("2035-01-01"));
    }
}
