package com.foodfenzy.auth;

import com.foodfenzy.config.Db;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RateLimiter {
  private final Db db;

  public RateLimiter(Db db) {
    this.db = db;
  }

  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void check(String key, int limit, int seconds) {
    int n =
        db.jdbc.queryForObject(
            "insert into rate_limits(key,hits,expires_at) values(?,1,now()+?*interval '1 second')"
                + " on conflict(key) do update set hits=case when rate_limits.expires_at<now() then"
                + " 1 else rate_limits.hits+1 end, expires_at=case when"
                + " rate_limits.expires_at<now() then excluded.expires_at else"
                + " rate_limits.expires_at end returning hits",
            Integer.class,
            key,
            seconds);
    if (n > limit)
      throw new ResponseStatusException(
          HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please try again later.");
  }
}
