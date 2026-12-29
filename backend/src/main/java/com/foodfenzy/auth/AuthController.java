package com.foodfenzy.auth;

import com.foodfenzy.config.Db;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
  private final AuthService auth;
  private final RateLimiter limits;
  private final Db db;
  private final PasswordEncoder passwords;
  private final HttpSessionSecurityContextRepository contexts;
  private final String dummy;
  private final ClientAddress clients;

  public AuthController(
      AuthService a,
      RateLimiter l,
      Db d,
      PasswordEncoder p,
      HttpSessionSecurityContextRepository c,
      ClientAddress clients) {
    auth = a;
    limits = l;
    db = d;
    passwords = p;
    contexts = c;
    this.clients = clients;
    dummy = p.encode(UUID.randomUUID().toString());
  }

  public record Email(
      @NotBlank @jakarta.validation.constraints.Email @Size(max = 254) String email) {}

  public record Login(
      @NotBlank @jakarta.validation.constraints.Email @Size(max = 254) String email,
      @NotBlank @Size(max = 128) String password,
      @NotBlank @Pattern(regexp = "CUSTOMER|RESTAURANT_OWNER|ADMIN") String role) {}

  public record Complete(
      @NotBlank @Size(max = 100) String token,
      @Size(min = 2, max = 100) String name,
      @NotBlank @Size(min = 12, max = 128) String password) {}

  public record Change(
      @NotBlank @Size(max = 128) String currentPassword,
      @NotBlank @Size(min = 12, max = 128) String password) {}

  @GetMapping("/csrf")
  public Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
  }

  @PostMapping({"/signup", "/resend"})
  public Map<String, String> signup(@Valid @RequestBody Email e, HttpServletRequest q) {
    limited(e.email(), q, "signup", 3);
    auth.request(e.email(), "SIGNUP");
    return message();
  }

  @PostMapping("/owner-signup")
  public Map<String, String> ownerSignup(@Valid @RequestBody Email e, HttpServletRequest q) {
    limited(e.email(), q, "signup", 3);
    auth.requestOwner(e.email());
    return message();
  }

  @PostMapping("/forgot-password")
  public Map<String, String> forgot(@Valid @RequestBody Email e, HttpServletRequest q) {
    limited(e.email(), q, "reset", 3);
    auth.request(e.email(), "RESET");
    return message();
  }

  private void limited(String email, HttpServletRequest q, String action, int count) {
    limits.check(action + ":ip:" + clients.resolve(q), 30, 900);
    limits.check(action + ":email:" + AuthService.hash(AuthService.normalize(email)), count, 900);
    limits.check(action + ":cooldown:" + AuthService.hash(AuthService.normalize(email)), 1, 60);
  }

  private Map<String, String> message() {
    return Map.of(
        "message", "If this email is eligible, a link will arrive shortly. Check your inbox.");
  }

  @PostMapping("/verify")
  public Map<String, String> verify(@Valid @RequestBody Complete c) {
    Db.require(c.name() != null && !c.name().isBlank(), "Name is required");
    auth.complete(c.token(), "SIGNUP", c.name(), c.password());
    return Map.of("message", "Email verified. You can now log in.");
  }

  @PostMapping("/reset-password")
  public Map<String, String> reset(@Valid @RequestBody Complete c) {
    auth.complete(c.token(), "RESET", null, c.password());
    return Map.of("message", "Password reset. Please log in.");
  }

  @PostMapping("/login")
  public Map<String, Object> login(
      @Valid @RequestBody Login l, HttpServletRequest q, HttpServletResponse s) {
    String email = AuthService.normalize(l.email());
    limits.check("login:ip:" + clients.resolve(q), 50, 900);
    limits.check("login:email:" + AuthService.hash(email), 10, 900);
    var rows = db.rows("select * from users where email=?", email);
    String hash = rows.isEmpty() ? dummy : rows.getFirst().get("password_hash").toString();
    boolean valid = passwords.matches(l.password(), hash);
    if (!valid || rows.isEmpty())
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
    String actualRole = rows.getFirst().get("role").toString();
    if (!actualRole.equals(l.role())) {
      String label =
          switch (actualRole) {
            case "ADMIN" -> "Admin Login";
            case "RESTAURANT_OWNER" -> "Restaurant Owner Login";
            default -> "Customer Login";
          };
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "This account uses " + label + ". Choose that login option.");
    }
    q.getSession();
    q.changeSessionId();
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
        new UsernamePasswordAuthenticationToken(
            email,
            null,
            List.of(new SimpleGrantedAuthority("ROLE_" + rows.getFirst().get("role")))));
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, q, s);
    q.getSession().setAttribute("loginAt", System.currentTimeMillis());
    q.getSession().setAttribute("authEmail", email);
    q.getSession()
        .setAttribute("authVersion", ((Number) rows.getFirst().get("auth_version")).intValue());
    new org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository()
        .saveToken(null, q, s);
    return me(context.getAuthentication());
  }

  @GetMapping("/me")
  public Map<String, Object> me(Authentication a) {
    if (a == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please log in.");
    return db.one("select id,email,name,role from users where email=?", a.getName());
  }

  @PostMapping("/change-password")
  public Map<String, String> change(@Valid @RequestBody Change c, Authentication a) {
    if (a == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    auth.change(a.getName(), c.currentPassword(), c.password());
    return Map.of("message", "Password changed. Please log in again.");
  }
}
