package com.retailos.backend;
import java.time.*;
import java.util.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.http.HttpStatus;

@RestController
public class AccountEnrollmentController {
 private final AppUserRepository users;private final CurrentActor actor;private final SchedulingSetup setup;private final PasswordEncoder encoder;
 public AccountEnrollmentController(AppUserRepository users,CurrentActor actor,SchedulingSetup setup,PasswordEncoder encoder){this.users=users;this.actor=actor;this.setup=setup;this.encoder=encoder;}
 public record NewUser(@NotBlank @Size(max=100) String displayName,@NotNull UserRole role){}
 public record Invitation(String employeeId,String activationCode,Instant expiresAt){}
 static String digest(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
 private Invitation invite(AppUserEntity u){byte[] bytes=new byte[24];new SecureRandom().nextBytes(bytes);String code=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);Instant expires=Instant.now().plus(Duration.ofDays(7));setup.jdbc().update("UPDATE app_users SET activation_hash=?,activation_expires_at=? WHERE id=?",digest(code),java.sql.Timestamp.from(expires),u.getId());return new Invitation(u.employeeId(),code,expires);}
 @PostMapping("/api/users/provision") @Transactional public Invitation create(@Valid @RequestBody NewUser input){
  setup.requireBoss();setup.lock();if(input.role()==UserRole.BOSS)throw setup.bad("Create an employee or manager, then use the boss promotion flow if needed");
  var u=new AppUserEntity("pending-"+UUID.randomUUID()+"@retailos.invalid",encoder.encode(UUID.randomUUID().toString()));u.provision();u.setRole(input.role());u.updateSettings(input.displayName().strip(),"","SYSTEM",100,20);users.saveAndFlush(u);
  if(u.getId()>9999999)throw setup.bad("Employee ID range exhausted");setup.audit().record("ACCOUNT_PROVISIONED","USER",u.getId(),"Boss created pending account");return invite(u);
 }
 @PostMapping("/api/users/{id}/activation-code") @Transactional public Invitation reissue(@PathVariable long id){setup.requireBoss();setup.lock();var u=users.findById(id).orElseThrow(()->setup.missing("Account not found"));if(!u.isActive()||!u.isPendingActivation())throw setup.bad("This account cannot be activated again");setup.audit().record("ACTIVATION_REISSUED","USER",id,"Previous code invalidated");return invite(u);}
 public record Activation(@NotBlank @Pattern(regexp="[0-9]{7}") String employeeId,@NotBlank @Size(max=128) String activationCode,@NotBlank @Size(min=12,max=72) String password){}
 @PostMapping("/api/auth/activate") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional public void activate(@Valid @RequestBody Activation input){
  setup.lock();var u=users.findById(Long.parseLong(input.employeeId())).orElse(null);
  String hash=u==null?null:setup.jdbc().queryForObject("SELECT activation_hash FROM app_users WHERE id=?",String.class,u.getId());
  Instant expiry=u==null?null:setup.jdbc().query("SELECT activation_expires_at FROM app_users WHERE id=?",(r,n)->r.getTimestamp(1)==null?null:r.getTimestamp(1).toInstant(),u.getId()).getFirst();
  if(u==null||!u.isActive()||!u.isPendingActivation()||hash==null||expiry==null||!expiry.isAfter(Instant.now())||!MessageDigest.isEqual(hash.getBytes(StandardCharsets.UTF_8),digest(input.activationCode().strip()).getBytes(StandardCharsets.UTF_8)))throw setup.bad("Employee ID or activation code is invalid or expired");
  if(input.password().getBytes(StandardCharsets.UTF_8).length>72)throw setup.bad("Password must be at most 72 UTF-8 bytes");
  u.activate(encoder.encode(input.password()));setup.jdbc().update("UPDATE app_users SET activation_hash=NULL,activation_expires_at=NULL WHERE id=?",u.getId());setup.audit().record("ACCOUNT_ACTIVATED","USER",u.getId(),"One-time code consumed");
 }
 public record Onboarding(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=100) String displayName,@NotBlank @Pattern(regexp=PhoneNumbers.PATTERN) String phone,@NotNull @Past LocalDate birthday,@NotNull @Pattern(regexp="LIGHT|DARK|SYSTEM") String theme,@Min(80) @Max(150) int textScale,@Min(5) @Max(100) int pageSize){}
 @PutMapping("/api/account/onboarding") @Transactional public UserResponse onboard(@Valid @RequestBody Onboarding input){
  setup.lock();var u=users.findById(actor.requireId()).orElseThrow();if(u.isSetupComplete())throw setup.bad("Account setup is already complete");
  if(input.birthday().isBefore(LocalDate.of(1900,1,1))||!Set.of(5,10,20,50,100).contains(input.pageSize()))throw setup.bad("Choose a valid birthday and page size");
  String email=input.email().strip().toLowerCase(Locale.ROOT);if(users.findByEmail(email).filter(other->!other.getId().equals(u.getId())).isPresent())throw setup.bad("Email is already in use");
  u.completeSetup(email);u.setBirthday(input.birthday());u.updateSettings(input.displayName().strip(),PhoneNumbers.format(input.phone()),input.theme(),input.textScale(),input.pageSize());setup.audit().record("ACCOUNT_SETUP_COMPLETED","USER",u.getId(),"Required profile and preferences saved");return UserResponse.from(u);
 }
 @PostMapping("/api/auth/logout-all") @ResponseStatus(HttpStatus.NO_CONTENT) @Transactional public void logoutAll(HttpServletRequest request){var u=users.findById(actor.requireId()).orElseThrow();u.revokeSessions();setup.audit().record("ALL_SESSIONS_REVOKED","USER",u.getId(),"Account owner signed out all devices");var session=request.getSession(false);if(session!=null)session.invalidate();org.springframework.security.core.context.SecurityContextHolder.clearContext();}
}
