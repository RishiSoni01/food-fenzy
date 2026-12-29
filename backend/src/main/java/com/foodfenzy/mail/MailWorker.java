package com.foodfenzy.mail;

import com.foodfenzy.config.Db;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

@Component
public class MailWorker {
  private final Db db;
  private final JavaMailSender sender;
  private final String from;

  public MailWorker(Db db, JavaMailSender sender, @Value("${app.mail-from}") String from) {
    this.db = db;
    this.sender = sender;
    this.from = from;
  }

  @Scheduled(fixedDelay = 5000)
  @Transactional
  public void deliver() {
    for (var m :
        db.rows(
            "select * from mail_outbox where sent_at is null and attempts<5 and next_attempt<=now()"
                + " order by id limit 10 for update skip locked")) {
      try {
        var message = sender.createMimeMessage();
        var h = new MimeMessageHelper(message, true, "UTF-8");
        h.setFrom(from);
        h.setTo(m.get("recipient").toString());
        h.setSubject(m.get("subject").toString());
        String text = m.get("body").toString();
        h.setText(
            text,
            "<div style='font-family:Arial;max-width:560px;margin:auto;padding:32px;background:#fff8ef;color:#25251e'><h1"
                + " style='color:#c74b24'>Food Fenzy</h1><p"
                + " style='white-space:pre-wrap;line-height:1.7'>"
                + HtmlUtils.htmlEscape(text)
                    .replaceAll(
                        "(https?://[^\\s<]+)",
                        "<a href=\"$1\" style=\"color:#c74b24\">Open secure link</a>")
                + "</p><p>Good food. A little closer.</p></div>");
        sender.send(message);
        db.jdbc.update("update mail_outbox set sent_at=now(),body='' where id=?", m.get("id"));
      } catch (Exception e) {
        db.jdbc.update(
            "update mail_outbox set attempts=attempts+1,next_attempt=now()+interval '1"
                + " minute'*power(2,attempts) where id=?",
            m.get("id"));
      }
    }
    db.jdbc.update("delete from rate_limits where expires_at<now()-interval '1 day'");
    db.jdbc.update("delete from email_tokens where expires_at<now()-interval '1 day'");
    db.jdbc.update(
        "update mail_outbox set body='' where attempts>=5 and next_attempt<now()-interval '1 day'");
  }
}
