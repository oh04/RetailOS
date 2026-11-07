package com.retailos.backend;

import org.junit.jupiter.api.extension.*;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;

// Existing operational tests explicitly represent staff who are at work.
// Clock-access tests use ordinary users and opt out of this fixture.
public class WorkingFixture implements BeforeTestExecutionCallback {
 @Override public void beforeTestExecution(ExtensionContext context){
  if(context.getRequiredTestClass().getSimpleName().equals("RegistrationTests")||context.getRequiredTestClass().getSimpleName().equals("OffDutyAccessTests"))return;
  var auth=SecurityContextHolder.getContext().getAuthentication();if(auth==null||!auth.isAuthenticated())return;
  var jdbc=SpringExtension.getApplicationContext(context).getBean(JdbcTemplate.class);
  String role=auth.getAuthorities().stream().map(a->a.getAuthority()).filter(a->a.startsWith("ROLE_")).map(a->a.substring(5)).findFirst().orElse("EMPLOYEE");
  DatabaseTests.clockFixture(jdbc,auth.getName(),role);
 }
}
