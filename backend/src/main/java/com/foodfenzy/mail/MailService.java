package com.foodfenzy.mail;

import com.foodfenzy.config.Db;
import org.springframework.stereotype.Service;

@Service
public class MailService {
  private final Db db;

  public MailService(Db db) {
    this.db = db;
  }

  public void queue(String email, String subject, String body) {
    db.jdbc.update(
        "insert into mail_outbox(recipient,subject,body) values(?,?,?)", email, subject, body);
  }
}
