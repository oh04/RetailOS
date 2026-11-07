package com.retailos.backend;
public record UserResponse(long id,String email,UserRole role,boolean setupRequired,String employeeId){
 public UserResponse(long id,String email,UserRole role){this(id,email,role,false,String.format("%07d",id));}
 public static UserResponse from(AppUserEntity u){return new UserResponse(u.getId(),u.getEmail(),u.getRole(),!u.isSetupComplete(),u.employeeId());}
}
