package com.retailos.backend;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;

public class ClockAccessFilter extends OncePerRequestFilter {
 private final CurrentActor actor;
 public ClockAccessFilter(CurrentActor actor){this.actor=actor;}
 @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
  var auth=SecurityContextHolder.getContext().getAuthentication();String path=request.getRequestURI().substring(request.getContextPath().length());
  if(auth==null||!auth.isAuthenticated()||auth instanceof AnonymousAuthenticationToken||!path.startsWith("/api/")||actor.isWorking()||personal(request.getMethod(),path)){chain.doFilter(request,response);return;}
  response.setStatus(403);response.setContentType("application/problem+json");response.setCharacterEncoding("UTF-8");response.setHeader("Cache-Control","no-store");
  response.getWriter().write("{\"status\":403,\"code\":\"CLOCK_REQUIRED\",\"detail\":\"Clock in to access store operations. Your personal schedule, hours, availability, time off and settings remain available.\"}");
 }
 private boolean personal(String method,String path){
  if(path.startsWith("/api/auth/")||path.equals("/api/health")||(path.equals("/api/account/settings")||path.equals("/api/account/onboarding")))return true;
  if(Set.of("/api/workforce/access","/api/workforce/clock-window","/api/workforce/clock","/api/workforce/pay-period","/api/workforce/hours","/api/workforce/shifts","/api/scheduling/configuration","/api/scheduling/week","/api/scheduling/callouts","/api/scheduling/availability-requests").contains(path))return method.equals("GET");
  if(Set.of("/api/workforce/clock-in","/api/workforce/clock-out").contains(path))return method.equals("POST");
  if(path.equals("/api/scheduling/time-off"))return method.equals("GET")||method.equals("POST");
  if(path.matches("/api/scheduling/time-off/[0-9]+/cancel")||path.matches("/api/scheduling/shifts/[0-9]+/callout"))return method.equals("POST");
  return method.equals("PUT")&&actor.id()!=null&&(path.equals("/api/scheduling/people/"+actor.id()+"/availability")||path.equals("/api/scheduling/people/"+actor.id()+"/school-hours"));
 }
}
