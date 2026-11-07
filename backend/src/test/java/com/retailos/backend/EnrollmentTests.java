package com.retailos.backend;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
import com.jayway.jsonpath.JsonPath;
@SpringBootTest @AutoConfigureMockMvc
class EnrollmentTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired AppUserRepository users;@Autowired PasswordEncoder encoder;@Autowired JdbcTemplate jdbc;
 String create()throws Exception{return mvc.perform(post("/api/users/provision").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Alex\",\"role\":\"EMPLOYEE\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();}
 void activate(String id,String code)throws Exception{mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"employeeId\":\""+id+"\",\"activationCode\":\""+code+"\",\"password\":\"FictionalPass123!\"}")).andExpect(status().isNoContent());}
 MockHttpSession login(String id)throws Exception{return (MockHttpSession)mvc.perform(post("/api/auth/login").with(csrf()).param("username",id).param("password","FictionalPass123!")).andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);}
 @Test void activationAndRequiredSetup()throws Exception{
  String invitation=create(),id=JsonPath.read(invitation,"$.employeeId"),code=JsonPath.read(invitation,"$.activationCode");assertTrue(id.matches("[0-9]{7}"));long value=Long.parseLong(id);
  mvc.perform(post("/api/auth/login").with(csrf()).param("username",id).param("password","FictionalPass123!")).andExpect(status().isUnauthorized());
  assertNotEquals(code,jdbc.queryForObject("SELECT activation_hash FROM app_users WHERE id=?",String.class,value));
  activate(id,code);assertTrue(encoder.matches("FictionalPass123!",users.findById(value).orElseThrow().getPasswordHash()));assertNull(jdbc.queryForObject("SELECT activation_hash FROM app_users WHERE id=?",String.class,value));
  mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"employeeId\":\""+id+"\",\"activationCode\":\""+code+"\",\"password\":\"FictionalPass123!\"}")).andExpect(status().isBadRequest());
  var session=login(id);mvc.perform(get("/api/auth/me").session(session)).andExpect(jsonPath("$.setupRequired").value(true));
  mvc.perform(get("/api/scheduling/week?week=2030-06-03").session(session)).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("SETUP_REQUIRED"));
  mvc.perform(put("/api/account/onboarding").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"alex@example.test\",\"displayName\":\"Alex Rivera\",\"phone\":\"4155550101\",\"birthday\":\"1995-06-15\",\"theme\":\"DARK\",\"textScale\":110,\"pageSize\":20}")).andExpect(status().isOk()).andExpect(jsonPath("$.setupRequired").value(false));
  mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.email").value("alex@example.test"));
 }
 @Test void bossOnlyAndCodeRotation()throws Exception{
  mvc.perform(post("/api/users/provision").with(onDuty("manager","MANAGER")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Alex\",\"role\":\"EMPLOYEE\"}")).andExpect(status().isForbidden());
  String invitation=create(),id=JsonPath.read(invitation,"$.employeeId"),old=JsonPath.read(invitation,"$.activationCode");
  String replacement=mvc.perform(post("/api/users/"+Long.parseLong(id)+"/activation-code").with(onDuty("boss","BOSS")).with(csrf())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();String code=JsonPath.read(replacement,"$.activationCode");assertNotEquals(old,code);assertEquals(AccountEnrollmentController.digest(code),jdbc.queryForObject("SELECT activation_hash FROM app_users WHERE id=?",String.class,Long.parseLong(id)));
  jdbc.update("UPDATE app_users SET activation_expires_at=CURRENT_TIMESTAMP-INTERVAL '1 second' WHERE id=?",Long.parseLong(id));
  mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"employeeId\":\""+id+"\",\"activationCode\":\""+code+"\",\"password\":\"FictionalPass123!\"}")).andExpect(status().isBadRequest());
 }
 @Test void rateLimits()throws Exception{for(int i=0;i<10;i++)mvc.perform(post("/api/auth/login").with(csrf()).param("username","0000001").param("password","wrong")).andExpect(status().isUnauthorized());mvc.perform(post("/api/auth/login").with(csrf()).param("username","0000001").param("password","wrong")).andExpect(status().isTooManyRequests()).andExpect(header().string("Retry-After","900"));}
 @Test void revokesAllSessions()throws Exception{
  var u=users.saveAndFlush(new AppUserEntity("alex@example.test",encoder.encode("FictionalPass123!")));String id=u.employeeId();var first=login(id);var second=login(id);
  mvc.perform(post("/api/auth/logout-all").session(first).with(csrf())).andExpect(status().isNoContent());
  mvc.perform(get("/api/auth/me").session(second)).andExpect(status().isUnauthorized());
 }
 @Test void cannotRegisterWithoutProvisioning()throws Exception{mvc.perform(post("/api/auth/register").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"new@example.test\",\"password\":\"FictionalPass123!\",\"displayName\":\"Alex\",\"phone\":\"4155550101\",\"birthday\":\"1995-01-01\"}")).andExpect(status().isForbidden());assertEquals(0,users.count());}
}
