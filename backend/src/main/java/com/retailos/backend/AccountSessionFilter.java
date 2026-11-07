package com.retailos.backend;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

public class AccountSessionFilter extends OncePerRequestFilter {
    private final AppUserRepository users;
    public AccountSessionFilter(AppUserRepository users) { this.users=users; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        var context=SecurityContextHolder.getContext(); var auth=context.getAuthentication();
        if(auth!=null && auth.getPrincipal() instanceof AccountPrincipal principal) {
            var user=users.findById(principal.accountId()).orElse(null);
            if(user==null || !user.isActive()||user.isPendingActivation()||user.getSessionVersion()!=principal.sessionVersion()) {
                SecurityContextHolder.clearContext(); var session=request.getSession(false); if(session!=null) session.invalidate();
                response.setStatus(401); response.setContentType("application/problem+json");
                response.getWriter().write("{\"detail\":\"Your account is no longer active\",\"status\":401}"); return;
            }
            String path=request.getRequestURI().substring(request.getContextPath().length());
            if(!user.isSetupComplete()&&path.startsWith("/api/")&&!java.util.Set.of("/api/auth/me","/api/auth/logout","/api/auth/logout-all","/api/auth/csrf","/api/account/onboarding").contains(path)){
                response.setStatus(403);response.setContentType("application/problem+json");response.getWriter().write("{\"code\":\"SETUP_REQUIRED\",\"detail\":\"Complete your account setup first\"}");return;
            }
            var fresh=new AccountPrincipal(user);
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(fresh,null,fresh.getAuthorities()));
        }
        chain.doFilter(request,response);
    }
}
