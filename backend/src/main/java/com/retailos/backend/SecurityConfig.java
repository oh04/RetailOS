package com.retailos.backend;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import jakarta.servlet.DispatcherType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AppUserRepository users, CurrentActor actor, LoginThrottle throttle, @org.springframework.beans.factory.annotation.Value("${retailos.require-https:false}") boolean requireHttps)
            throws Exception {

        if(requireHttps)http.redirectToHttps(Customizer.withDefaults());
        http.addFilterBefore(new LoginThrottleFilter(throttle),org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
        http.addFilterAfter(new AccountSessionFilter(users), org.springframework.security.web.context.SecurityContextHolderFilter.class);
        http.addFilterAfter(new ClockAccessFilter(actor),AccountSessionFilter.class);
        http
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(
                                "/api/health",
                                "/api/auth/register",
                                "/api/auth/activate",
                                "/api/auth/csrf")
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/sections", "/api/demo/seed", "/api/products", "/api/products/*/adjustments", "/api/tasks").hasAnyRole("MANAGER", "BOSS")
                        .requestMatchers(HttpMethod.PUT, "/api/products/*", "/api/tasks/*").hasAnyRole("MANAGER", "BOSS")
                        .requestMatchers(HttpMethod.DELETE, "/api/sections/*", "/api/products/*", "/api/tasks/*").hasAnyRole("MANAGER", "BOSS")
                        .requestMatchers(HttpMethod.PATCH, "/api/tasks/*/assignment").hasAnyRole("MANAGER", "BOSS")
                        .requestMatchers("/api/users", "/api/users/**", "/api/audit/**").hasAnyRole("MANAGER", "BOSS")
                        .anyRequest().authenticated())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(
                                (request, response, exception) -> problem(response, 401))
                        .accessDeniedHandler((request, response, exception) -> problem(response, 403)))
                .formLogin(login -> login
                        .loginProcessingUrl("/api/auth/login")
                        .successHandler((request, response, authentication) -> response.setStatus(204))
                        .failureHandler((request, response, exception) -> problem(response, 401))
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204))
                        .deleteCookies("JSESSIONID"))
                .requestCache(cache -> cache.disable())
                .csrf(Customizer.withDefaults());

        return http.build();
    }

    private void problem(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType("application/problem+json");
        response.getWriter().write(status == 401
                ? "{\"title\":\"Unauthorized\",\"status\":401,\"detail\":\"Authentication required or invalid credentials\"}"
                : "{\"title\":\"Forbidden\",\"status\":403,\"detail\":\"You do not have permission for this operation\"}");
    }
}