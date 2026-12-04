package com.rodic.site;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HttpRegressionTest {
  @LocalServerPort int port;
  final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  final ObjectMapper json = new ObjectMapper();
  static final Path files;

  static {
    try {
      files = Files.createTempDirectory("rodic-http-evidence");
    } catch (Exception e) {
      throw new RuntimeException(e);
    }
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("rodic.storage", () -> files.toString());
  }

  String auth(String user) {
    return "Basic "
        + Base64.getEncoder()
            .encodeToString((user + ":RodicDemo!2026").getBytes(StandardCharsets.UTF_8));
  }

  HttpResponse<String> request(String method, String path, String body, String user)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api" + path))
            .timeout(Duration.ofSeconds(15))
            .header("X-Rodic-Client", "test")
            .header("Content-Type", "application/json");
    if (user != null) builder.header("Authorization", auth(user));
    return client.send(
        builder
            .method(
                method,
                body == null
                    ? HttpRequest.BodyPublishers.noBody()
                    : HttpRequest.BodyPublishers.ofString(body))
            .build(),
        HttpResponse.BodyHandlers.ofString());
  }

  JsonNode fixture() throws Exception {
    var created =
        request(
            "POST",
            "/rfis",
            "{\"packageName\":\"HTTP"
                + " regression\",\"chainageFrom\":100,\"chainageTo\":200,\"layer\":\"WMM\",\"description\":\"Test"
                + " evidence\",\"revision\":0}",
            "contractor");
    assertEquals(200, created.statusCode(), created.body());
    var id = json.readTree(created.body()).get("id").asText();
    assertEquals(200, request("POST", "/rfis/" + id + "/submit", "{}", "contractor").statusCode());
    return json.readTree(
        request("POST", "/rfis/" + id + "/assign", "[\"engineer\"]", "admin").body());
  }

  com.fasterxml.jackson.databind.node.ObjectNode manifest(JsonNode r) {
    var m =
        json.createObjectNode()
            .put("id", UUID.randomUUID().toString())
            .put("rfiId", r.get("id").asText())
            .put("revision", r.get("revision").asInt())
            .put("round", r.get("round").asInt())
            .put("assignmentVersion", r.get("assignment_version").asInt())
            .put("decision", "Approved")
            .put("deviceTime", Instant.now().toString())
            .put("timezone", "Asia/Kolkata")
            .put("gpsReason", "Synthetic test");
    m.putArray("photos");
    return m;
  }

  @Test
  void variantDHttpLifecycleClosesAfterThirdRejection() throws Exception {
    var r = fixture();
    String id = r.get("id").asText();
    for (int round = 1; round <= 3; round++) {
      var m = manifest(r).put("decision", "Rejected").put("reason", "Layer failed inspection");
      assertEquals(200, request("POST", "/inspections", m.toString(), "engineer").statusCode());
      String path = "/inspections/" + m.get("id").asText() + "/finalize";
      var accepted = request("POST", path, "{}", "engineer");
      assertEquals(200, accepted.statusCode());
      assertEquals("ACCEPTED", json.readTree(accepted.body()).get("outcome").asText());
      assertEquals(
          json.readTree(accepted.body()),
          json.readTree(request("POST", path, "{}", "engineer").body()));
      var edit =
          json.createObjectNode()
              .put("packageName", "Variant D HTTP")
              .put("chainageFrom", 100)
              .put("chainageTo", 200)
              .put("layer", "WMM")
              .put("description", "Corrected")
              .put("revision", r.get("revision").asInt());
      var corrected = request("PUT", "/rfis/" + id, edit.toString(), "contractor");
      if (round < 3) {
        assertEquals(200, corrected.statusCode());
        var submitted = request("POST", "/rfis/" + id + "/submit", "{}", "contractor");
        assertEquals(200, submitted.statusCode());
        r = json.readTree(submitted.body());
        assertEquals(round + 1, r.get("round").asInt());
      } else {
        assertEquals(409, corrected.statusCode());
        assertEquals(Policy.CLOSED_MESSAGE, json.readTree(accepted.body()).get("message").asText());
        assertEquals(
            409, request("POST", "/rfis/" + id + "/submit", "{}", "contractor").statusCode());
      }
    }
    var list = json.readTree(request("GET", "/rfis", null, "contractor").body());
    JsonNode closed = null;
    for (var row : list) if (row.get("id").asText().equals(id)) closed = row;
    assertNotNull(closed);
    assertEquals("Closed", closed.get("status").asText());
    assertEquals(3, closed.get("round").asInt());
    assertFalse(closed.get("overdue").asBoolean());
  }

  @Test
  void authenticationRoleAndBrowserMutationProtection() throws Exception {
    assertEquals(401, request("GET", "/rfis", null, null).statusCode());
    assertEquals(403, request("GET", "/users", null, "contractor").statusCode());
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/rfis"))
            .header("Authorization", auth("contractor"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{}"))
            .build();
    assertEquals(403, client.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
  }

  @Test
  void malformedInputReturnsValidationErrorsInsteadOfServerErrors() throws Exception {
    String draft =
        "{\"packageName\":\"Validation\",\"chainageFrom\":0,\"chainageTo\":10,\"description\":\"Missing"
            + " layer\",\"revision\":0}";
    assertEquals(400, request("POST", "/rfis", draft, "contractor").statusCode());
    var r = fixture();
    for (String field : List.of("id", "decision", "timezone")) {
      var m = manifest(r);
      m.putNull(field);
      assertEquals(
          400, request("POST", "/inspections", m.toString(), "engineer").statusCode(), field);
    }
    var m = manifest(r).put("latitude", 200).put("longitude", 50);
    assertEquals(400, request("POST", "/inspections", m.toString(), "engineer").statusCode());
    m = manifest(r).put("decision", "Rejected").put("reason", " ");
    assertEquals(400, request("POST", "/inspections", m.toString(), "engineer").statusCode());
    assertEquals(
        409,
        request("POST", "/rfis/" + r.get("id").asText() + "/submit", "{}", "contractor")
            .statusCode());
  }

  @Test
  void interruptedTcpPhotoUploadRetriesExactlyOnce() throws Exception {
    var r = fixture();
    var image =
        new java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_RGB);
    var random = new Random(17);
    for (int y = 0; y < 256; y++)
      for (int x = 0; x < 256; x++) image.setRGB(x, y, random.nextInt());
    var output = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(image, "jpg", output);
    byte[] bytes = output.toByteArray();
    var m = manifest(r);
    String id = m.get("id").asText(), photo = UUID.randomUUID().toString();
    ((com.fasterxml.jackson.databind.node.ArrayNode) m.get("photos"))
        .addObject()
        .put("id", photo)
        .put("sha256", Api.hash(bytes))
        .put("bytes", bytes.length);
    assertEquals(200, request("POST", "/inspections", m.toString(), "engineer").statusCode());
    String path = "/api/inspections/" + id + "/photos/" + photo;
    var multipart = new java.io.ByteArrayOutputStream();
    multipart.write(
        "--test-boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"image.jpg\"\r\nContent-Type: image/jpeg\r\n\r\n"
            .getBytes(StandardCharsets.UTF_8));
    multipart.write(bytes);
    multipart.write("\r\n--test-boundary--\r\n".getBytes(StandardCharsets.UTF_8));
    byte[] body = multipart.toByteArray();
    try (var socket = new Socket("127.0.0.1", port)) {
      var stream = socket.getOutputStream();
      String headers =
          "PUT "
              + path
              + " HTTP/1.1\r\nHost: localhost\r\nAuthorization: "
              + auth("engineer")
              + "\r\n"
              + "X-Rodic-Client: test\r\n"
              + "Content-Type: multipart/form-data; boundary=test-boundary\r\n"
              + "Content-Length: "
              + body.length
              + "\r\nConnection: close\r\n\r\n";
      stream.write(headers.getBytes(StandardCharsets.UTF_8));
      stream.write(body, 0, body.length / 2);
      stream.flush();
    }
    assertEquals(
        0,
        json.readTree(request("GET", "/inspections/" + id, null, "engineer").body())
            .get("photos")
            .size());
    var upload =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
            .timeout(Duration.ofSeconds(15))
            .header("Authorization", auth("engineer"))
            .header("X-Rodic-Client", "test")
            .header("Content-Type", "multipart/form-data; boundary=test-boundary")
            .PUT(HttpRequest.BodyPublishers.ofByteArray(body))
            .build();
    for (int n = 0; n < 2; n++)
      assertEquals(200, client.send(upload, HttpResponse.BodyHandlers.ofString()).statusCode());
    assertEquals(403, request("GET", "/photos/" + photo, null, "engineer2").statusCode());
    assertEquals(401, request("GET", "/photos/" + photo, null, null).statusCode());
    assertEquals(200, request("GET", "/photos/" + photo, null, "contractor").statusCode());
    var first =
        json.readTree(request("POST", "/inspections/" + id + "/finalize", "{}", "engineer").body());
    var replay =
        json.readTree(request("POST", "/inspections/" + id + "/finalize", "{}", "engineer").body());
    assertEquals("ACCEPTED", first.get("outcome").asText());
    assertEquals(1, replay.get("photos").size());
    assertEquals(first, replay);
    assertArrayEquals(bytes, Files.readAllBytes(files.resolve(photo + "-" + Api.hash(bytes))));
  }

  @Test
  void unassignedEngineerCannotReadEvidenceOrChangeAssignments() throws Exception {
    var r = fixture();
    String id = r.get("id").asText();
    assertEquals(403, request("GET", "/rfis/" + id + "/history", null, "engineer2").statusCode());
    assertEquals(403, request("GET", "/rfis/" + id + "/photos", null, "engineer2").statusCode());
    assertEquals(
        403,
        request("POST", "/rfis/" + id + "/start", "{\"revision\":1}", "engineer2").statusCode());
    assertEquals(
        403, request("POST", "/inspections", manifest(r).toString(), "engineer2").statusCode());
    assertEquals(
        403,
        request("POST", "/rfis/" + id + "/assign", "[\"engineer2\"]", "engineer").statusCode());
    var m = manifest(r);
    assertEquals(200, request("POST", "/inspections", m.toString(), "engineer").statusCode());
    String inspection = m.get("id").asText();
    assertEquals(403, request("GET", "/inspections/" + inspection, null, "engineer2").statusCode());
    assertEquals(
        403,
        request("POST", "/inspections/" + inspection + "/finalize", "{}", "contractor")
            .statusCode());
    var list = json.readTree(request("GET", "/rfis", null, "engineer2").body());
    for (var row : list) assertNotEquals(id, row.get("id").asText());
  }
}
