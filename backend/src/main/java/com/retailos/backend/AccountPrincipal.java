package com.retailos.backend;

public class AccountPrincipal extends org.springframework.security.core.userdetails.User {
    private final long accountId;
    private final long sessionVersion;
    public AccountPrincipal(AppUserEntity user) {
        super(user.getEmail(), user.getPasswordHash(), user.isActive()&&!user.isPendingActivation(), true, true, true,
            java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+user.getRole().name())));
        accountId=user.getId();sessionVersion=user.getSessionVersion();
    }
    public long sessionVersion(){return sessionVersion;}
    public long accountId() { return accountId; }
}
