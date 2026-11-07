package com.retailos.backend;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class CurrentActor {
    private final AppUserRepository users;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    public CurrentActor(AppUserRepository users,org.springframework.jdbc.core.JdbcTemplate jdbc) { this.users = users;this.jdbc=jdbc; }
    public String email() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth instanceof AnonymousAuthenticationToken ? "anonymous" : auth.getName();
    }
    public Long id() { var auth=SecurityContextHolder.getContext().getAuthentication(); if(auth!=null&&auth.getPrincipal() instanceof AccountPrincipal principal)return principal.accountId(); return users.findByEmail(email()).map(AppUserEntity::getId).orElse(null); }
    public boolean isManager() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return isWorking() && auth != null && auth.getAuthorities().stream()
                .anyMatch(authority -> (authority.getAuthority().equals("ROLE_MANAGER") || authority.getAuthority().equals("ROLE_BOSS")));
    }
    public boolean isBoss() {
        var auth=SecurityContextHolder.getContext().getAuthentication();
        return auth!=null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_BOSS"));
    }
    public boolean isClockedIn(){Long own=id();return own!=null&&jdbc.queryForObject("SELECT count(*) FROM time_entries WHERE user_id=? AND clock_out IS NULL",Integer.class,own)>0;}
    public boolean isWorking(){return isBoss()||isClockedIn();}
    public long requireId() {
        Long value=id();
        if(value==null) throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.UNAUTHORIZED,"Account not found");
        return value;
    }
}
