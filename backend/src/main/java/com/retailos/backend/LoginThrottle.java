package com.retailos.backend;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.util.Locale;
@Service
public class LoginThrottle {
 private final JdbcTemplate jdbc;public LoginThrottle(JdbcTemplate jdbc){this.jdbc=jdbc;}
 @Transactional public boolean allow(String ip,String identifier){
  jdbc.update("DELETE FROM auth_attempts WHERE window_start<CURRENT_TIMESTAMP-INTERVAL '30 minutes'");
  boolean address=take("ip:"+ip,100);
  boolean account=identifier==null||identifier.length()>254?false:take("account:"+identifier.strip().toLowerCase(Locale.ROOT),10);
  return address&&account;
 }
 private boolean take(String value,int limit){int attempts=jdbc.queryForObject("INSERT INTO auth_attempts(bucket,window_start,attempts) VALUES (?,CURRENT_TIMESTAMP,1) ON CONFLICT(bucket) DO UPDATE SET attempts=CASE WHEN auth_attempts.window_start<CURRENT_TIMESTAMP-INTERVAL '15 minutes' THEN 1 ELSE LEAST(auth_attempts.attempts+1,1000) END,window_start=CASE WHEN auth_attempts.window_start<CURRENT_TIMESTAMP-INTERVAL '15 minutes' THEN CURRENT_TIMESTAMP ELSE auth_attempts.window_start END RETURNING attempts",Integer.class,AccountEnrollmentController.digest(value));return attempts<=limit;}
}
