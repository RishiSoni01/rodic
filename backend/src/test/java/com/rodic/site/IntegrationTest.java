package com.rodic.site;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
class IntegrationTest {
  @Autowired Api api;
  @Autowired JdbcTemplate db;
  static Path evidence;

  static {
    try {
      evidence = Files.createTempDirectory("rodic-evidence-test");
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("rodic.storage", () -> evidence.toString());
  }

  Authentication auth(String id, String role) {
    return new UsernamePasswordAuthenticationToken(
        id, "", List.of(new SimpleGrantedAuthority("ROLE_" + role)));
  }

  Authentication contractor() {
    return auth("contractor", "CONTRACTOR");
  }

  Authentication engineer() {
    return auth("engineer", "ENGINEER");
  }

  Authentication admin() {
    return auth("admin", "ADMIN");
  }

  UUID fixture() {
    var r =
        api.create(
            new Api.RfiInput("Test", 100, 200, "WMM", "Test compaction", null, null, 0),
            contractor());
    var id = (UUID) r.get("id");
    api.submit(id, contractor());
    api.assign(id, List.of("engineer", "engineer2"), admin());
    return id;
  }

  Api.Manifest manifest(UUID rfi, String decision, List<Api.PhotoSpec> photos) {
    return new Api.Manifest(
        UUID.randomUUID(),
        rfi,
        1,
        1,
        2,
        Instant.now().minusSeconds(20).toString(),
        "Asia/Kolkata",
        decision,
        "Test notes",
        decision.equals("Rejected") ? "Surface failed" : "",
        28.1,
        77.2,
        10.0,
        null,
        "",
        photos);
  }

  Api.Manifest currentManifest(UUID id, String decision, List<Api.PhotoSpec> photos) {
    var r = db.queryForMap("SELECT revision,round,assignment_version FROM rfi WHERE id=?", id);
    return new Api.Manifest(
        UUID.randomUUID(),
        id,
        (int) r.get("revision"),
        (int) r.get("round"),
        (int) r.get("assignment_version"),
        Instant.now().toString(),
        "Asia/Kolkata",
        decision,
        "Variant D test",
        decision.equals("Rejected") ? "Compaction failed" : "",
        28.1,
        77.2,
        10.0,
        Instant.now().toString(),
        "",
        photos);
  }

  void correctAndResubmit(UUID id) {
    int revision = db.queryForObject("SELECT revision FROM rfi WHERE id=?", Integer.class, id);
    api.edit(
        id,
        new Api.RfiInput("Variant D", 100, 200, "WMM", "Corrected work", null, null, revision),
        contractor());
    api.submit(id, contractor());
  }

  @Test
  void variantDThirdRejectionClosesWithExactlyThreePhotosDespiteConcurrentRetries()
      throws Exception {
    var id = fixture();
    for (int round = 1; round <= 2; round++) {
      var rejected = currentManifest(id, "Rejected", List.of());
      api.manifest(rejected, engineer());
      api.finish(rejected.id(), engineer());
      api.finish(rejected.id(), engineer());
      assertEquals(
          "Rejected", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
      assertEquals(round, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
      correctAndResubmit(id);
    }
    byte[] bytes = jpeg();
    var photos = new ArrayList<Api.PhotoSpec>();
    for (int n = 0; n < 3; n++)
      photos.add(new Api.PhotoSpec(UUID.randomUUID(), Api.hash(bytes), bytes.length));
    var last = currentManifest(id, "Rejected", photos);
    var competing = currentManifest(id, "Approved", List.of());
    api.manifest(last, engineer());
    api.manifest(competing, auth("engineer2", "ENGINEER"));
    for (var photo : photos) {
      var file = new MockMultipartFile("file", "e.jpg", "image/jpeg", bytes);
      api.upload(last.id(), photo.id(), file, engineer());
      api.upload(last.id(), photo.id(), file, engineer());
    }
    try (var pool = Executors.newFixedThreadPool(4)) {
      var calls = new ArrayList<Callable<Object>>();
      for (int n = 0; n < 6; n++) calls.add(() -> api.finish(last.id(), engineer()));
      for (var result : pool.invokeAll(calls)) result.get();
    }
    assertEquals(
        "Closed", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
    assertEquals(3, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
    assertEquals(Policy.CLOSED_MESSAGE, api.finish(last.id(), engineer()).get("message"));
    assertEquals("ACCEPTED", api.manifest(last, engineer()).get("outcome"));
    assertEquals(
        "CONFLICT", api.finish(competing.id(), auth("engineer2", "ENGINEER")).get("outcome"));
    assertEquals(
        3,
        db.queryForObject(
            "SELECT count(*) FROM inspection WHERE rfi_id=? AND outcome='ACCEPTED'",
            Integer.class,
            id));
    assertEquals(
        3,
        db.queryForObject(
            "SELECT count(*) FROM photo WHERE inspection_id=?", Integer.class, last.id()));
    assertEquals(
        1,
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=? AND"
                + " new_value->>'status'='Closed'",
            Integer.class,
            id.toString()));
    assertEquals(
        3,
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=? AND"
                + " new_value->>'status'='Rejected'",
            Integer.class,
            id.toString()));
    assertEquals(
        3,
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=? AND"
                + " new_value->>'status'='Inspected'",
            Integer.class,
            id.toString()));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class, () -> correctAndResubmit(id));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.submit(id, contractor()));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.assign(id, List.of("engineer"), admin()));
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.start(id, Map.of("revision", last.revision()), engineer()));
    assertThrows(Exception.class, () -> db.update("UPDATE rfi SET status='Draft' WHERE id=?", id));
  }

  @Test
  void variantDApprovalAllowedOnEveryPermittedSubmission() {
    for (int approvedRound = 1; approvedRound <= 3; approvedRound++) {
      var id = fixture();
      for (int round = 1; round <= approvedRound; round++) {
        var m = currentManifest(id, round == approvedRound ? "Approved" : "Rejected", List.of());
        api.manifest(m, engineer());
        assertEquals("ACCEPTED", api.finish(m.id(), engineer()).get("outcome"));
        if (round < approvedRound) correctAndResubmit(id);
      }
      assertEquals(
          "Approved", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
      assertEquals(
          approvedRound, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
    }
  }

  @Test
  void variantDConcurrentResubmissionsConsumeOnlyOneOpportunity() throws Exception {
    var id = fixture();
    var m = currentManifest(id, "Rejected", List.of());
    api.manifest(m, engineer());
    api.finish(m.id(), engineer());
    api.edit(
        id,
        new Api.RfiInput("Variant D", 100, 200, "WMM", "Corrected", null, null, 1),
        contractor());
    try (var pool = Executors.newFixedThreadPool(4)) {
      var calls = new ArrayList<Callable<Boolean>>();
      for (int n = 0; n < 6; n++)
        calls.add(
            () -> {
              try {
                api.submit(id, contractor());
                return true;
              } catch (org.springframework.web.server.ResponseStatusException e) {
                assertEquals(409, e.getStatusCode().value());
                return false;
              }
            });
      int successful = 0;
      for (var f : pool.invokeAll(calls)) if (f.get()) successful++;
      assertEquals(1, successful);
    }
    assertEquals(2, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
  }

  @Test
  void variantDExhaustedLegacyDraftCannotBypassSubmitLimit() {
    var id = fixture();
    db.update("UPDATE rfi SET status='Draft',round=3 WHERE id=?", id);
    var error =
        assertThrows(
            org.springframework.web.server.ResponseStatusException.class,
            () -> api.submit(id, contractor()));
    assertEquals(409, error.getStatusCode().value());
    assertEquals(3, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
  }

  byte[] jpeg() throws Exception {
    var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(
        new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB),
        "jpg",
        out);
    return out.toByteArray();
  }

  @Test
  void threePhotosLostResponseAndRepeatedFinalize() throws Exception {
    var id = fixture();
    byte[] bytes = jpeg();
    var photos = new ArrayList<Api.PhotoSpec>();
    for (int n = 0; n < 3; n++)
      photos.add(new Api.PhotoSpec(UUID.randomUUID(), Api.hash(bytes), bytes.length));
    var m = manifest(id, "Approved", photos);
    api.manifest(m, engineer());
    assertThrows(Exception.class, () -> api.finish(m.id(), engineer()));
    for (var p : photos) {
      api.upload(
          m.id(), p.id(), new MockMultipartFile("file", "e.jpg", "image/jpeg", bytes), engineer());
      api.upload(
          m.id(), p.id(), new MockMultipartFile("file", "e.jpg", "image/jpeg", bytes), engineer());
    }
    assertEquals("ACCEPTED", api.finish(m.id(), engineer()).get("outcome"));
    int audit = db.queryForObject("SELECT count(*) FROM audit", Integer.class);
    api.manifest(m, engineer());
    api.finish(m.id(), engineer());
    assertEquals(audit, db.queryForObject("SELECT count(*) FROM audit", Integer.class));
    assertEquals(
        1, db.queryForObject("SELECT count(*) FROM inspection WHERE id=?", Integer.class, m.id()));
    assertEquals(
        3,
        db.queryForObject(
            "SELECT count(*) FROM photo WHERE inspection_id=?", Integer.class, m.id()));
  }

  @Test
  void concurrentRetryCommitsOnce() throws Exception {
    var m = manifest(fixture(), "Approved", List.of());
    try (var pool = Executors.newFixedThreadPool(4)) {
      var calls = new ArrayList<Callable<Object>>();
      for (int i = 0; i < 8; i++)
        calls.add(
            () -> {
              api.manifest(m, engineer());
              return api.finish(m.id(), engineer());
            });
      for (var f : pool.invokeAll(calls)) f.get();
    }
    assertEquals(
        1,
        db.queryForObject(
            "SELECT count(*) FROM inspection WHERE id=? AND outcome='ACCEPTED'",
            Integer.class,
            m.id()));
  }

  @Test
  void changedPayloadCannotReuseId() {
    var m = manifest(fixture(), "Approved", List.of());
    api.manifest(m, engineer());
    var altered =
        new Api.Manifest(
            m.id(),
            m.rfiId(),
            m.revision(),
            m.round(),
            m.assignmentVersion(),
            m.deviceTime(),
            m.timezone(),
            "Rejected",
            m.notes(),
            "Changed",
            m.latitude(),
            m.longitude(),
            m.accuracy(),
            m.gpsTime(),
            "",
            m.photos());
    assertThrows(Exception.class, () -> api.manifest(altered, engineer()));
    assertThrows(Exception.class, () -> api.getInspection(m.id(), auth("engineer2", "ENGINEER")));
  }

  @Test
  void staleContractorRevisionRetainsEvidence() {
    var id = fixture();
    var m = manifest(id, "Approved", List.of());
    api.edit(
        id, new Api.RfiInput("Test", 100, 300, "WMM", "Changed work", null, null, 1), contractor());
    api.manifest(m, engineer());
    assertEquals("CONFLICT", api.finish(m.id(), engineer()).get("outcome"));
    assertEquals(
        "Submitted", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
  }

  @Test
  void firstEngineerWinsAndRejectionCanBeCorrected() {
    var id = fixture();
    var first = manifest(id, "Rejected", List.of());
    var second = manifest(id, "Approved", List.of());
    api.manifest(first, engineer());
    api.manifest(second, auth("engineer2", "ENGINEER"));
    api.finish(first.id(), engineer());
    assertEquals("CONFLICT", api.finish(second.id(), auth("engineer2", "ENGINEER")).get("outcome"));
    api.edit(
        id,
        new Api.RfiInput("Test", 100, 200, "WMM", "Corrected compaction", null, null, 1),
        contractor());
    api.submit(id, contractor());
    assertEquals(2, db.queryForObject("SELECT round FROM rfi WHERE id=?", Integer.class, id));
    assertEquals(
        2, db.queryForObject("SELECT count(*) FROM inspection WHERE rfi_id=?", Integer.class, id));
  }

  @Test
  void lockingAndAuthorization() {
    var id = fixture();
    api.start(id, Map.of("revision", 1), engineer());
    assertThrows(
        Exception.class,
        () ->
            api.edit(
                id,
                new Api.RfiInput("Test", 100, 200, "WMM", "Changed", null, null, 1),
                contractor()));
    assertThrows(Exception.class, () -> api.submit(id, engineer()));
    assertThrows(Exception.class, () -> db.update("UPDATE audit SET actor='tamper'"));
    assertThrows(Exception.class, () -> db.update("DELETE FROM audit"));
    assertThrows(Exception.class, () -> db.execute("TRUNCATE audit"));
  }

  @Test
  void corruptEvidenceCannotFinalizeAndRetryRepairsSamePhoto() throws Exception {
    byte[] bytes = jpeg();
    var photo = new Api.PhotoSpec(UUID.randomUUID(), Api.hash(bytes), bytes.length);
    var m = manifest(fixture(), "Approved", List.of(photo));
    api.manifest(m, engineer());
    var upload = new MockMultipartFile("file", "test.jpg", "image/jpeg", bytes);
    api.upload(m.id(), photo.id(), upload, engineer());
    Files.write(evidence.resolve(photo.id() + "-" + photo.sha256()), new byte[] {1, 2, 3});
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.finish(m.id(), engineer()));
    assertTrue(((List<?>) api.getInspection(m.id(), engineer()).get("photos")).isEmpty());
    api.upload(m.id(), photo.id(), upload, engineer());
    assertEquals("ACCEPTED", api.finish(m.id(), engineer()).get("outcome"));
    assertEquals(
        1,
        db.queryForObject(
            "SELECT count(*) FROM photo WHERE inspection_id=?", Integer.class, m.id()));
    assertArrayEquals(
        bytes, Files.readAllBytes(evidence.resolve(photo.id() + "-" + photo.sha256())));
  }

  @Test
  void reassignmentBeforeFinalizePreservesConflict() {
    var rfi = fixture();
    var m = manifest(rfi, "Approved", List.of());
    api.manifest(m, engineer());
    api.assign(rfi, List.of("engineer2"), admin());
    assertEquals("CONFLICT", api.finish(m.id(), engineer()).get("outcome"));
    assertEquals(
        "Submitted", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, rfi));
    assertEquals("CONFLICT", api.manifest(m, engineer()).get("outcome"));
  }

  @Test
  void contractorPhotoRetryKeepsRevisionAndPngContentType() throws Exception {
    var rfi = fixture();
    var out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(4, 4, 1), "png", out);
    byte[] bytes = out.toByteArray();
    UUID id = UUID.randomUUID();
    var file = new MockMultipartFile("file", "test.png", "image/png", bytes);
    api.contractorPhoto(rfi, id, file, contractor());
    int revision = db.queryForObject("SELECT revision FROM rfi WHERE id=?", Integer.class, rfi);
    api.contractorPhoto(rfi, id, file, contractor());
    assertEquals(
        revision, db.queryForObject("SELECT revision FROM rfi WHERE id=?", Integer.class, rfi));
    assertEquals(
        org.springframework.http.MediaType.IMAGE_PNG,
        api.photo(id, contractor()).getHeaders().getContentType());
    assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.photo(id, auth("another-contractor", "CONTRACTOR")));
  }

  @Test
  void unchangedAssignmentDoesNotInvalidateOfflineInspectionOrNotifyAgain() {
    var id = fixture();
    var offline = manifest(id, "Approved", List.of());
    int notices =
        db.queryForObject("SELECT count(*) FROM notification WHERE rfi_id=?", Integer.class, id);
    int events =
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=?",
            Integer.class,
            id.toString());
    var unchanged = api.assign(id, List.of("engineer2", "engineer"), admin());
    assertEquals(2, unchanged.get("assignment_version"));
    assertEquals(
        notices,
        db.queryForObject("SELECT count(*) FROM notification WHERE rfi_id=?", Integer.class, id));
    assertEquals(
        events,
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=?",
            Integer.class,
            id.toString()));
    api.manifest(offline, engineer());
    assertEquals("ACCEPTED", api.finish(offline.id(), engineer()).get("outcome"));
  }

  @Test
  void rejectionCorrectionApprovalPreservesBothRoundsAndRejectsStaleWork() throws Exception {
    var id = fixture();
    var rejected = manifest(id, "Rejected", List.of());
    var stale = manifest(id, "Approved", List.of());
    api.manifest(rejected, engineer());
    api.manifest(stale, auth("engineer2", "ENGINEER"));
    api.finish(rejected.id(), engineer());
    var draft =
        api.edit(
            id,
            new Api.RfiInput("Test", 100, 200, "WMM", "Corrected", null, null, 1),
            contractor());
    assertEquals("Draft", draft.get("status"));
    assertEquals(false, draft.get("locked"));
    var submitted = api.submit(id, contractor());
    assertEquals(2, submitted.get("round"));
    assertEquals("CONFLICT", api.finish(stale.id(), auth("engineer2", "ENGINEER")).get("outcome"));
    var next =
        new Api.Manifest(
            UUID.randomUUID(),
            id,
            2,
            2,
            2,
            Instant.now().toString(),
            "Asia/Kolkata",
            "Approved",
            "Corrected work approved",
            "",
            28.1,
            77.2,
            8.0,
            Instant.now().toString(),
            "",
            List.of());
    api.manifest(next, engineer());
    assertEquals("ACCEPTED", api.finish(next.id(), engineer()).get("outcome"));
    assertEquals(
        "Approved", db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
    assertEquals(
        2,
        db.queryForObject(
            "SELECT count(*) FROM inspection WHERE rfi_id=? AND outcome='ACCEPTED'",
            Integer.class,
            id));
    assertEquals(
        "Surface failed",
        db.queryForObject(
            "SELECT manifest->>'reason' FROM inspection WHERE id=?", String.class, rejected.id()));
    assertEquals(
        2,
        db.queryForObject(
            "SELECT count(*) FROM audit WHERE entity='rfi' AND entity_id=? AND"
                + " new_value->>'status'='Inspected'",
            Integer.class,
            id.toString()));
  }

  @Test
  void simultaneousEngineersProduceOneWinnerAndOneRetainedConflict() throws Exception {
    var id = fixture();
    var approval = manifest(id, "Approved", List.of());
    var rejection = manifest(id, "Rejected", List.of());
    var second = auth("engineer2", "ENGINEER");
    api.manifest(approval, engineer());
    api.manifest(rejection, second);
    var barrier = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var a =
          pool.submit(
              () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return api.finish(approval.id(), engineer());
              });
      var b =
          pool.submit(
              () -> {
                barrier.await(5, TimeUnit.SECONDS);
                return api.finish(rejection.id(), second);
              });
      assertEquals(
          Set.of("ACCEPTED", "CONFLICT"),
          Set.of(
              a.get(15, TimeUnit.SECONDS).get("outcome"),
              b.get(15, TimeUnit.SECONDS).get("outcome")));
    }
    String winner =
        db.queryForObject(
            "SELECT manifest->>'decision' FROM inspection WHERE rfi_id=? AND outcome='ACCEPTED'",
            String.class,
            id);
    assertEquals(winner, db.queryForObject("SELECT status FROM rfi WHERE id=?", String.class, id));
    api.finish(rejection.id(), second);
    api.finish(approval.id(), engineer());
    assertEquals(
        1,
        db.queryForObject(
            "SELECT count(*) FROM inspection WHERE rfi_id=? AND outcome='ACCEPTED'",
            Integer.class,
            id));
  }

  @Test
  void changedRequestPreservesActualConflictPhotoAndExposesPhotoAudit() throws Exception {
    var id = fixture();
    var bytes = jpeg();
    var photo = new Api.PhotoSpec(UUID.randomUUID(), Api.hash(bytes), bytes.length);
    var m = manifest(id, "Approved", List.of(photo));
    api.edit(
        id, new Api.RfiInput("Test", 100, 300, "WMM", "Office edit", null, null, 1), contractor());
    api.manifest(m, engineer());
    api.upload(
        m.id(),
        photo.id(),
        new MockMultipartFile("file", "test.jpg", "image/jpeg", bytes),
        engineer());
    assertEquals("CONFLICT", api.finish(m.id(), engineer()).get("outcome"));
    assertArrayEquals(bytes, api.photo(photo.id(), contractor()).getBody());
    var history = api.history(id, admin());
    var audit = (List<Map<String, Object>>) history.get("audit");
    assertTrue(
        audit.stream()
            .anyMatch(
                a ->
                    "photo".equals(a.get("entity"))
                        && photo.id().toString().equals(a.get("entity_id"))
                        && "engineer".equals(a.get("actor"))),
        "Photo upload must be visible in request audit history");
  }

  @Test
  void timestampFlagsAndServerOverdueQuerySurviveReplay() {
    for (long offset : new long[] {-90000, 600}) {
      var id = fixture();
      db.update("UPDATE rfi SET submitted_at=now()-interval '49 hours' WHERE id=?", id);
      assertEquals(
          true,
          api.all(admin()).stream()
              .filter(r -> id.equals(r.get("id")))
              .findFirst()
              .orElseThrow()
              .get("overdue"));
      var m =
          new Api.Manifest(
              UUID.randomUUID(),
              id,
              1,
              1,
              2,
              Instant.now().plusSeconds(offset).toString(),
              "Asia/Kolkata",
              "Approved",
              "Clock test",
              "",
              null,
              null,
              null,
              null,
              "No fix in synthetic test",
              List.of());
      var first = api.manifest(m, engineer());
      var done = api.finish(m.id(), engineer());
      assertEquals(offset < 0, done.get("late"));
      assertEquals(offset > 0, done.get("clock_suspect"));
      assertEquals(first.get("received_at"), done.get("received_at"));
      assertEquals(done, api.finish(m.id(), engineer()));
      assertEquals(
          false,
          api.all(admin()).stream()
              .filter(r -> id.equals(r.get("id")))
              .findFirst()
              .orElseThrow()
              .get("overdue"));
    }
  }
}
