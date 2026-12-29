package com.foodfenzy.auth;

import com.foodfenzy.config.Db;
import com.foodfenzy.mail.MailService;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
  private final Db db;
  private final MailService mail;
  private final PasswordEncoder passwords;
  private final String url;
  private final int signupMinutes, resetMinutes;

  public AuthService(
      Db db,
      MailService mail,
      PasswordEncoder passwords,
      @Value("${app.public-url}") String url,
      @Value("${app.signup-minutes}") int signup,
      @Value("${app.reset-minutes}") int reset) {
    this.db = db;
    this.mail = mail;
    this.passwords = passwords;
    this.url = url;
    signupMinutes = signup;
    resetMinutes = reset;
  }

  public static String normalize(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }

  public static String hash(String raw) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @Transactional
  public void request(String email, String purpose) {
    requestFor(email, purpose, "CUSTOMER");
  }

  @Transactional
  public void requestOwner(String email) {
    requestFor(email, "SIGNUP", "RESTAURANT_OWNER");
  }

  private void requestFor(String email, String purpose, String role) {
    email = normalize(email);
    boolean exists = !db.rows("select id from users where email=?", email).isEmpty();
    if ((purpose.equals("SIGNUP") && exists) || (purpose.equals("RESET") && !exists)) return;
    byte[] bytes = new byte[32];
    new SecureRandom().nextBytes(bytes);
    String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    db.jdbc.update(
        "insert into email_tokens(email,purpose,token_hash,expires_at,signup_role)"
            + " values(?,?,?,now()+?*interval '1 minute',?)",
        email,
        purpose,
        hash(token),
        purpose.equals("SIGNUP") ? signupMinutes : resetMinutes,
        role);
    String path = purpose.equals("SIGNUP") ? "verify" : "reset-password";
    mail.queue(
        email,
        purpose.equals("SIGNUP")
            ? "Finish your Food Fenzy signup"
            : "Reset your Food Fenzy password",
        "Open this link to "
            + (purpose.equals("SIGNUP")
                ? "verify your email and set your password"
                : "set a new password")
            + ":\n\n"
            + url
            + "/"
            + path
            + "#token="
            + token
            + "\n\nThis link expires in "
            + (purpose.equals("SIGNUP") ? signupMinutes : resetMinutes)
            + " minutes and can be used once. If you did not request it, ignore this email.");
  }

  @Transactional
  public void complete(String token, String purpose, String name, String password) {
    var tokens =
        db.rows(
            "select * from email_tokens where token_hash=? and purpose=? and used=false and"
                + " expires_at>now() for update",
            hash(token),
            purpose);
    Db.require(!tokens.isEmpty(), "This link is invalid or expired. Request a new email.");
    var t = tokens.getFirst();
    String email = t.get("email").toString();
    if (purpose.equals("SIGNUP")) {
      Db.require(
          db.rows("select id from users where email=?", email).isEmpty(),
          "Account already exists. Please log in.");
      db.jdbc.update(
          "insert into users(email,name,password_hash,role) values(?,?,?,?)",
          email,
          name,
          passwords.encode(password),
          t.get("signup_role"));
    } else {
      db.jdbc.update(
          "update users set password_hash=?,auth_version=auth_version+1 where email=?",
          passwords.encode(password),
          email);
      invalidate(email);
      mail.queue(
          email,
          "Your password has changed",
          "Your Food Fenzy password was changed. If this was not you, reset your password"
              + " immediately.");
    }
    db.jdbc.update("update email_tokens set used=true where email=? and purpose=?", email, purpose);
  }

  public void invalidate(String email) {
    db.jdbc.update("delete from spring_session where principal_name=?", email);
  }

  @Transactional
  public void change(String email, String current, String next) {
    var u = db.one("select password_hash from users where email=? for update", email);
    Db.require(
        passwords.matches(current, u.get("password_hash").toString()),
        "Current password is incorrect.");
    db.jdbc.update(
        "update users set password_hash=?,auth_version=auth_version+1 where email=?",
        passwords.encode(next),
        email);
    invalidate(email);
    db.jdbc.update("update email_tokens set used=true where email=? and purpose='RESET'", email);
    mail.queue(
        email, "Your password has changed", "Your password was changed. Please log in again.");
  }
}
