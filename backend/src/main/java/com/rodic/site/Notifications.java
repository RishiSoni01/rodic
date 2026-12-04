package com.rodic.site;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@EnableScheduling
public class Notifications {
  private final JdbcTemplate db;

  enum Delivery {
    SENT,
    INVALID_TOKEN,
    RETRY
  }

  @FunctionalInterface
  interface Sender {
    Delivery send(String token, String rfi, String notification);
  }

  private final Sender sender;

  @org.springframework.beans.factory.annotation.Autowired
  public Notifications(JdbcTemplate db) throws Exception {
    this(db, configuredSender());
  }

  Notifications(JdbcTemplate db, Sender sender) {
    this.db = db;
    this.sender = sender;
  }

  static Sender configuredSender() throws Exception {
    if (System.getenv("GOOGLE_APPLICATION_CREDENTIALS") == null) return null;
    var app =
        FirebaseApp.initializeApp(
            FirebaseOptions.builder()
                .setCredentials(GoogleCredentials.getApplicationDefault())
                .build());
    var messaging = FirebaseMessaging.getInstance(app);
    return (token, rfi, notification) -> {
      try {
        messaging.send(
            Message.builder()
                .setToken(token)
                .setAndroidConfig(
                    AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                .putData("rfiId", rfi)
                .putData("notificationId", notification)
                .build());
        return Delivery.SENT;
      } catch (FirebaseMessagingException error) {
        return error.getMessagingErrorCode() == MessagingErrorCode.UNREGISTERED
            ? Delivery.INVALID_TOKEN
            : Delivery.RETRY;
      }
    };
  }

  @Scheduled(fixedDelay = 30000)
  @Transactional
  public void deliver() {
    if (sender == null) return;
    for (Map<String, Object> event :
        db.queryForList(
            "SELECT * FROM notification WHERE NOT sent AND attempts<100 AND EXISTS (SELECT 1 FROM"
                + " device_token WHERE actor=notification.actor) ORDER BY id LIMIT 20 FOR UPDATE"
                + " SKIP LOCKED")) {
      var tokens =
          db.queryForList(
              "SELECT token FROM device_token WHERE actor=?", String.class, event.get("actor"));
      if (tokens.isEmpty()) continue;
      boolean success = true;
      for (String token : tokens) {
        var outcome =
            sender.send(token, event.get("rfi_id").toString(), event.get("id").toString());
        if (outcome == Delivery.INVALID_TOKEN)
          db.update(
              "DELETE FROM device_token WHERE token=? AND actor=?", token, event.get("actor"));
        if (outcome == Delivery.RETRY) success = false;
      }
      db.update(
          "UPDATE notification SET sent=?,attempts=attempts+1 WHERE id=?",
          success,
          event.get("id"));
    }
  }
}
