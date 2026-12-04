package com.rodic.site;

import java.time.*;

public final class Policy {
  public static final int MAX_SUBMISSIONS = 3;
  public static final String CLOSED_MESSAGE =
      "Closed — resubmission limit reached. The third rejection is final.";

  public static String finalStatus(String decision, int round) {
    return "Rejected".equals(decision) && round >= MAX_SUBMISSIONS ? "Closed" : decision;
  }

  public static boolean overdue(String status, Instant submitted, Instant now) {
    return "Submitted".equals(status)
        && submitted != null
        && now.isAfter(submitted.plus(Duration.ofHours(48)));
  }

  public static String conflict(
      int revision,
      int round,
      int assignment,
      int actualRevision,
      int actualRound,
      int actualAssignment,
      String status) {
    if (revision != actualRevision || round != actualRound || assignment != actualAssignment)
      return "The request or assignment changed while you were offline. Evidence retained; inspect"
          + " the current revision. Inspected revision "
          + revision
          + ", round "
          + round
          + ", assignment "
          + assignment
          + "; current revision "
          + actualRevision
          + ", round "
          + actualRound
          + ", assignment "
          + actualAssignment
          + ".";
    if (!status.equals("Submitted"))
      return "Another inspection has already decided this submission. Your evidence is retained.";
    return null;
  }

  public static boolean late(Instant device, Instant received) {
    return Duration.between(device, received).compareTo(Duration.ofHours(24)) > 0;
  }

  public static boolean suspicious(Instant device, Instant received) {
    return device.isAfter(received.plusSeconds(300));
  }
}
