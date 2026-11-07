package com.retailos.backend;

import java.time.Instant;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "app_users")
public class AppUserEntity {
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Id
    private Long id;
    @Column(nullable = false, columnDefinition = "text")
    private String email;
    @Column(name = "password_hash", nullable = false, columnDefinition = "text")
    private String passwordHash;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "text")
    private UserRole role = UserRole.EMPLOYEE;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(nullable = false, columnDefinition = "text") private String displayName = "";
    @Column(nullable = false, columnDefinition = "text") private String phone = "";
    @Column(nullable = false, columnDefinition = "text") private String theme = "SYSTEM";
    @Column(nullable = false) private int textScale = 100;
    @Column(nullable = false) private int pageSize = 20;
    public String getDisplayName() { return displayName; }
    public String getPhone() { return phone; }
    public String getTheme() { return theme; }
    public int getTextScale() { return textScale; }
    public int getPageSize() { return pageSize; }
    public void updateSettings(String name, String phone, String theme, int textScale, int pageSize) {
        this.displayName = name; this.phone = phone; this.theme = theme; this.textScale = textScale; this.pageSize = pageSize;
    }
    @Column private java.time.LocalDate birthday;
    public java.time.LocalDate getBirthday(){return birthday;}
    public void setBirthday(java.time.LocalDate value){birthday=value;}
    @Column(nullable=false) private boolean active=true;
    public boolean isActive() { return active; }
    public void setActive(boolean value) { active=value; }
    public void setRole(UserRole value) { role=value; }
    @Column(nullable=false) private boolean pendingActivation=false;
    @Column(nullable=false) private boolean setupComplete=true;
    @Column(nullable=false) private long sessionVersion=0;
    public boolean isPendingActivation(){return pendingActivation;}
    public boolean isSetupComplete(){return setupComplete;}
    public long getSessionVersion(){return sessionVersion;}
    public void provision(){pendingActivation=true;setupComplete=false;}
    public void activate(String hash){passwordHash=hash;pendingActivation=false;}
    public void completeSetup(String email){this.email=email;setupComplete=true;}
    public void revokeSessions(){sessionVersion++;}
    public String employeeId(){return String.format("%07d",id);}
    protected AppUserEntity() {
    }

    public AppUserEntity(String email, String passwordHash) {
        this.email = email;
        this.passwordHash = passwordHash;
    }

    static AppUserEntity manager(String email, String passwordHash) {
        AppUserEntity user = new AppUserEntity(email, passwordHash);
        user.role = UserRole.MANAGER;
        return user;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public UserRole getRole() {
        return role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
