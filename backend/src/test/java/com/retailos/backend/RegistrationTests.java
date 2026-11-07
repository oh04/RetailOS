package com.retailos.backend;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import com.jayway.jsonpath.JsonPath;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
@SpringBootTest @AutoConfigureMockMvc
class RegistrationTests extends DatabaseTests {
 @Autowired MockMvc mvc;@Autowired AppUserRepository users;@Autowired PasswordEncoder encoder;
 @Test void rejectsUnprovisionedActivation()throws Exception{
  mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"employeeId\":\"0000001\",\"activationCode\":\"unknown\",\"password\":\"FictionalPass123!\"}")).andExpect(status().isBadRequest());assertEquals(0,users.count());
 }
 @Test void validatesActivationInput()throws Exception{
  for(String body:new String[]{"{}","{\"employeeId\":\"bad\",\"activationCode\":\"code\",\"password\":\"short\"}"})mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
 }
 @Test void rejectsLongUtf8Password()throws Exception{
  String body=mvc.perform(post("/api/users/provision").with(onDuty("boss","BOSS")).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Alex\",\"role\":\"EMPLOYEE\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
  mvc.perform(post("/api/auth/activate").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"employeeId\":\""+JsonPath.read(body,"$.employeeId")+"\",\"activationCode\":\""+JsonPath.read(body,"$.activationCode")+"\",\"password\":\""+"é".repeat(40)+"\"}")).andExpect(status().isBadRequest());
 }
 @Test void saltsPasswords(){String password="FictionalPass123!",first=encoder.encode(password),second=encoder.encode(password);assertNotEquals(first,second);assertTrue(encoder.matches(password,first));assertTrue(encoder.matches(password,second));assertFalse(encoder.matches("wrong",first));}
}
