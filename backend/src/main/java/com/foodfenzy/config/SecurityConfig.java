package com.foodfenzy.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.*;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
public class SecurityConfig {
  @Bean
  org.springframework.security.core.userdetails.UserDetailsService userDetails(
      com.foodfenzy.config.Db db) {
    return email -> {
      var rows =
          db.rows(
              "select email,password_hash,role from users where email=?",
              com.foodfenzy.auth.AuthService.normalize(email));
      if (rows.isEmpty())
        throw new org.springframework.security.core.userdetails.UsernameNotFoundException(
            "Account unavailable");
      var u = rows.getFirst();
      return org.springframework.security.core.userdetails.User.withUsername(
              u.get("email").toString())
          .password(u.get("password_hash").toString())
          .roles(u.get("role").toString())
          .build();
    };
  }

  @Bean
  PasswordEncoder passwords() {
    return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
  }

  @Bean
  HttpSessionSecurityContextRepository contextRepository() {
    return new HttpSessionSecurityContextRepository();
  }

  @Bean
  SecurityFilterChain security(
      HttpSecurity http,
      HttpSessionSecurityContextRepository repo,
      Db db,
      @Value("${app.session-hours}") long hours)
      throws Exception {
    http.authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/api/v1/auth/**",
                        "/api/v1/catalog/**",
                        "/actuator/health",
                        "/api/v1/payments/config",
                        "/api/v1/payments/webhook")
                    .permitAll()
                    .requestMatchers("/api/v1/admin/restaurants", "/api/v1/admin/restaurants/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api/v1/admin/**")
                    .denyAll()
                    .requestMatchers("/api/v1/owner/**")
                    .hasRole("RESTAURANT_OWNER")
                    .requestMatchers("/api/v1/documents/**")
                    .hasAnyRole("ADMIN", "RESTAURANT_OWNER")
                    .requestMatchers(
                        "/api/v1/cart/**",
                        "/api/v1/orders/**",
                        "/api/v1/groups/**",
                        "/api/v1/payments",
                        "/api/v1/payments/**")
                    .hasAnyRole("CUSTOMER", "RESTAURANT_OWNER")
                    .requestMatchers("/api/v1/openapi/**", "/api/v1/docs/**", "/swagger-ui/**")
                    .hasRole("ADMIN")
                    .anyRequest()
                    .authenticated())
        .securityContext(c -> c.securityContextRepository(repo))
        .csrf(
            c ->
                c.csrfTokenRepository(new HttpSessionCsrfTokenRepository())
                    .ignoringRequestMatchers("/api/v1/payments/webhook"))
        .requestCache(c -> c.disable())
        .formLogin(c -> c.disable())
        .httpBasic(c -> c.disable())
        .exceptionHandling(
            e ->
                e.authenticationEntryPoint(
                        (q, s, x) -> {
                          s.setStatus(401);
                          s.setContentType("application/problem+json");
                          s.getWriter().write("{\"detail\":\"Please log in.\"}");
                        })
                    .accessDeniedHandler(
                        (q, s, x) -> {
                          s.setStatus(403);
                          s.setContentType("application/problem+json");
                          s.getWriter()
                              .write(
                                  "{\"detail\":\"Request forbidden. Refresh the page and try"
                                      + " again.\"}");
                        }))
        .logout(
            l ->
                l.logoutUrl("/api/v1/auth/logout")
                    .logoutSuccessHandler((q, s, a) -> s.setStatus(204))
                    .invalidateHttpSession(true)
                    .deleteCookies("SESSION"))
        .headers(
            h ->
                h.referrerPolicy(
                        r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                    .contentSecurityPolicy(
                        c ->
                            c.policyDirectives(
                                "default-src 'self'; frame-ancestors 'none'; object-src 'none';"
                                    + " base-uri 'self'; style-src 'self' 'unsafe-inline'; img-src"
                                    + " 'self' data:")))
        .addFilterBefore(
            new OncePerRequestFilter() {
              protected void doFilterInternal(
                  HttpServletRequest q, HttpServletResponse s, FilterChain c)
                  throws ServletException, IOException {
                var session = q.getSession(false);
                if (session != null && session.getAttribute("authEmail") instanceof String email) {
                  var rows = db.rows("select auth_version from users where email=?", email);
                  boolean versionChanged =
                      rows.isEmpty()
                          || !java.util.Objects.equals(
                              session.getAttribute("authVersion"),
                              ((Number) rows.getFirst().get("auth_version")).intValue());
                  boolean expired =
                      session.getAttribute("loginAt") instanceof Long at
                          && System.currentTimeMillis() - at > hours * 3600000;
                  if (versionChanged || expired) session.invalidate();
                }
                c.doFilter(q, s);
              }
            },
            org.springframework.security.web.context.SecurityContextHolderFilter.class);
    return http.build();
  }
}
