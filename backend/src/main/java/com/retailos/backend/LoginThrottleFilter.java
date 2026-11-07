package com.retailos.backend;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
public class LoginThrottleFilter extends OncePerRequestFilter {
 private final LoginThrottle throttle;public LoginThrottleFilter(LoginThrottle throttle){this.throttle=throttle;}
 protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException{
  String path=request.getRequestURI().substring(request.getContextPath().length());
  if(request.getMethod().equals("POST")&&(path.equals("/api/auth/login")||path.equals("/api/auth/activate"))&&!throttle.allow(request.getRemoteAddr(),path.endsWith("login")?request.getParameter("username"):"activation:"+request.getRemoteAddr())){
   response.setStatus(429);response.setHeader("Retry-After","900");response.setContentType("application/problem+json");response.getWriter().write("{\"detail\":\"Too many attempts. Try again in 15 minutes.\"}");return;
  }chain.doFilter(request,response);
 }
}
