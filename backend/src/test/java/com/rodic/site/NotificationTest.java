package com.rodic.site;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class NotificationTest {
  @Autowired JdbcTemplate db;

  long event(String token) {
    String actor = "push-test-" + UUID.randomUUID();
    db.update("INSERT INTO app_user VALUES(?,?, 'ENGINEER','unused')", actor, "Push test");
    if (token != null) db.update("INSERT INTO device_token VALUES(?,?)", actor, token);
    UUID rfi = db.queryForObject("SELECT id FROM rfi ORDER BY number LIMIT 1", UUID.class);
    return db.queryForObject(
        "INSERT INTO notification(actor,rfi_id) VALUES(?,?) RETURNING id", Long.class, actor, rfi);
  }

  @Test
  void unconfiguredPushDoesNotClaimDelivery() {
    long id = event("unconfigured");
    new Notifications(db, null).deliver();
    assertFalse(db.queryForObject("SELECT sent FROM notification WHERE id=?", Boolean.class, id));
    assertEquals(
        0, db.queryForObject("SELECT attempts FROM notification WHERE id=?", Integer.class, id));
  }

  @Test
  void unregisteredTokenDoesNotBlockHealthyDevices() {
    long id = event("invalid");
    String actor = db.queryForObject("SELECT actor FROM notification WHERE id=?", String.class, id);
    db.update("INSERT INTO device_token VALUES(?,?)", actor, "valid");
    var sent = new ArrayList<String>();
    var worker =
        new Notifications(
            db,
            (token, rfi, notification) -> {
              sent.add(token);
              return token.equals("invalid")
                  ? Notifications.Delivery.INVALID_TOKEN
                  : Notifications.Delivery.SENT;
            });
    worker.deliver();
    assertTrue(db.queryForObject("SELECT sent FROM notification WHERE id=?", Boolean.class, id));
    assertEquals(
        0,
        db.queryForObject(
            "SELECT count(*) FROM device_token WHERE token='invalid'", Integer.class));
    assertTrue(sent.contains("valid"));
    int count = sent.size();
    worker.deliver();
    assertEquals(count, sent.size());
  }

  @Test
  void transientFailureRetriesAndEmptyDevicesDoNotStarveQueue() {
    for (int n = 0; n < 25; n++) event(null);
    long id = event("transient");
    new Notifications(db, (t, r, n) -> Notifications.Delivery.RETRY).deliver();
    assertEquals(
        1, db.queryForObject("SELECT attempts FROM notification WHERE id=?", Integer.class, id));
    assertFalse(db.queryForObject("SELECT sent FROM notification WHERE id=?", Boolean.class, id));
    new Notifications(db, (t, r, n) -> Notifications.Delivery.SENT).deliver();
    assertTrue(db.queryForObject("SELECT sent FROM notification WHERE id=?", Boolean.class, id));
  }
}
