package com.rodic.site;

import static org.junit.jupiter.api.Assertions.*;

import java.time.*;
import org.junit.jupiter.api.Test;

class PolicyTest {
  @Test
  void variantDClosesOnlyFinalRejection() {
    for (int round = 1; round <= 3; round++) {
      assertEquals("Approved", Policy.finalStatus("Approved", round));
      assertEquals(round == 3 ? "Closed" : "Rejected", Policy.finalStatus("Rejected", round));
    }
    assertEquals("Closed", Policy.finalStatus("Rejected", 4)); // legacy in-flight submission
    assertFalse(Policy.overdue("Closed", Instant.EPOCH, Instant.now()));
  }

  @Test
  void deadlinesAndClockFlags() {
    var now = Instant.parse("2026-12-02T10:00:00Z");
    assertFalse(Policy.overdue("Submitted", now.minusSeconds(172800), now));
    assertTrue(Policy.overdue("Submitted", now.minusSeconds(172801), now));
    assertFalse(Policy.overdue("Approved", now.minusSeconds(200000), now));
    assertFalse(Policy.late(now.minusSeconds(86400), now));
    assertTrue(Policy.late(now.minusSeconds(86401), now));
    assertTrue(Policy.suspicious(now.plusSeconds(301), now));
    assertFalse(Policy.suspicious(now.minusSeconds(200000), now));
  }

  @Test
  void staleContentAndCompetingDecisions() {
    assertNull(Policy.conflict(1, 1, 1, 1, 1, 1, "Submitted"));
    assertNotNull(Policy.conflict(1, 1, 1, 2, 1, 1, "Submitted"));
    assertNotNull(Policy.conflict(1, 1, 1, 1, 2, 1, "Submitted"));
    assertNotNull(Policy.conflict(1, 1, 1, 1, 1, 2, "Submitted"));
    assertNotNull(Policy.conflict(1, 1, 1, 1, 1, 1, "Approved"));
  }
}
