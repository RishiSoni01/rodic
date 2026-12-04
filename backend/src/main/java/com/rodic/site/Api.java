package com.rodic.site;

import com.fasterxml.jackson.databind.*;
import java.nio.file.*;
import java.security.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@Transactional
public class Api {
  final JdbcTemplate db;
  final Path storage;
  final ObjectMapper json = new ObjectMapper();

  Api(JdbcTemplate db, @Value("${rodic.storage}") String path) throws Exception {
    this.db = db;
    storage = Path.of(path);
    Files.createDirectories(storage);
  }

  static void require(boolean ok, int status, String message) {
    if (!ok) throw new ResponseStatusException(HttpStatusCode.valueOf(status), message);
  }

  String actor(Authentication a) {
    db.queryForObject("SELECT set_config('rodic.actor',?,true)", String.class, a.getName());
    return a.getName();
  }

  String role(Authentication a) {
    return a.getAuthorities().iterator().next().getAuthority().replace("ROLE_", "");
  }

  Map<String, Object> rfi(UUID id) {
    var rows =
        db.queryForList(
            "SELECT *,to_json(engineers)::text AS assigned FROM rfi WHERE id=? FOR UPDATE", id);
    require(!rows.isEmpty(), 404, "RFI not found");
    return rows.getFirst();
  }

  boolean assigned(Map<String, Object> r, Authentication a) {
    try {
      for (var engineer : json.readTree((String) r.get("assigned")))
        if (engineer.asText().equals(a.getName())) return true;
      return false;
    } catch (Exception e) {
      return false;
    }
  }

  void access(Map<String, Object> r, Authentication a) {
    require(
        role(a).equals("ADMIN") || r.get("owner").equals(a.getName()) || assigned(r, a),
        403,
        "Not assigned to this RFI");
  }

  void contractor(Map<String, Object> r, Authentication a) {
    require(
        role(a).equals("CONTRACTOR") && r.get("owner").equals(a.getName()),
        403,
        "Contractor ownership required");
  }

  String encode(Object o) {
    try {
      return json.writeValueAsString(o);
    } catch (Exception e) {
      throw new IllegalArgumentException(e);
    }
  }

  static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  @GetMapping("/health")
  Map<String, String> health() {
    return Map.of("status", "up");
  }

  @GetMapping("/api/me")
  Map<String, Object> me(Authentication a) {
    return db.queryForMap("SELECT id,name,role FROM app_user WHERE id=?", a.getName());
  }

  @GetMapping("/api/rfis")
  List<Map<String, Object>> all(Authentication a) {
    return db.queryForList(
        "SELECT"
            + " id,number,owner,package_name,chainage_from,chainage_to,layer,description,status,revision,round,assignment_version,to_json(engineers)::text"
            + " AS assigned,locked,submitted_at,updated_at,latitude,longitude,(status='Submitted'"
            + " AND submitted_at < now()-interval '48 hours') AS overdue FROM rfi WHERE ?='ADMIN'"
            + " OR owner=? OR ?=ANY(engineers) ORDER BY number DESC",
        role(a),
        a.getName(),
        a.getName());
  }

  @GetMapping("/api/users")
  List<Map<String, Object>> users(Authentication a) {
    require(role(a).equals("ADMIN"), 403, "Administrator required");
    return db.queryForList("SELECT id,name FROM app_user WHERE role='ENGINEER'");
  }

  record RfiInput(
      String packageName,
      int chainageFrom,
      int chainageTo,
      String layer,
      String description,
      Double latitude,
      Double longitude,
      int revision) {}

  void valid(RfiInput b) {
    require(
        b.packageName() != null
            && !b.packageName().isBlank()
            && b.description() != null
            && !b.description().isBlank()
            && b.chainageFrom() >= 0
            && b.chainageTo() >= b.chainageFrom(),
        400,
        "Package, description and valid chainage required");
    require(
        b.layer() != null
            && List.of("Embankment", "Subgrade", "GSB", "WMM", "DBM", "BC").contains(b.layer()),
        400,
        "Invalid layer");
    validCoordinates(b.latitude(), b.longitude());
    require(
        b.packageName().length() <= 200 && b.description().length() <= 10000,
        400,
        "Package or description is too long");
  }

  void validCoordinates(Double latitude, Double longitude) {
    require(
        (latitude == null && longitude == null)
            || (latitude != null
                && longitude != null
                && Double.isFinite(latitude)
                && Double.isFinite(longitude)
                && latitude >= -90
                && latitude <= 90
                && longitude >= -180
                && longitude <= 180),
        400,
        "Provide valid latitude and longitude together");
  }

  @PostMapping("/api/rfis")
  Map<String, Object> create(@RequestBody RfiInput b, Authentication a) {
    require(role(a).equals("CONTRACTOR"), 403, "Contractor required");
    valid(b);
    actor(a);
    UUID id = UUID.randomUUID();
    db.update(
        "INSERT INTO"
            + " rfi(id,owner,package_name,chainage_from,chainage_to,layer,description,latitude,longitude)"
            + " VALUES(?,?,?,?,?,?,?,?,?)",
        id,
        a.getName(),
        b.packageName(),
        b.chainageFrom(),
        b.chainageTo(),
        b.layer(),
        b.description(),
        b.latitude(),
        b.longitude());
    return clean(rfi(id));
  }

  Map<String, Object> clean(Map<String, Object> r) {
    var out = new LinkedHashMap<>(r);
    out.remove("engineers");
    return out;
  }

  @PutMapping("/api/rfis/{id}")
  Map<String, Object> edit(@PathVariable UUID id, @RequestBody RfiInput b, Authentication a) {
    var r = rfi(id);
    contractor(r, a);
    valid(b);
    require(!r.get("status").equals("Closed"), 409, Policy.CLOSED_MESSAGE);
    require(b.revision() == (int) r.get("revision"), 409, "RFI changed; reload before editing");
    require(
        List.of("Draft", "Submitted", "Rejected").contains(r.get("status"))
            && (!((boolean) r.get("locked")) || r.get("status").equals("Rejected")),
        409,
        "Inspection started; request is locked");
    actor(a);
    db.update(
        "UPDATE rfi SET"
            + " package_name=?,chainage_from=?,chainage_to=?,layer=?,description=?,latitude=?,longitude=?,revision=revision+1,status=CASE"
            + " WHEN status='Rejected' THEN 'Draft' ELSE status END,locked=false,updated_at=now()"
            + " WHERE id=?",
        b.packageName(),
        b.chainageFrom(),
        b.chainageTo(),
        b.layer(),
        b.description(),
        b.latitude(),
        b.longitude(),
        id);
    return clean(rfi(id));
  }

  @PostMapping("/api/rfis/{id}/submit")
  Map<String, Object> submit(@PathVariable UUID id, Authentication a) {
    var r = rfi(id);
    contractor(r, a);
    require((int) r.get("round") < Policy.MAX_SUBMISSIONS, 409, Policy.CLOSED_MESSAGE);
    require(r.get("status").equals("Draft"), 409, "Only a draft can be submitted");
    actor(a);
    db.update(
        "UPDATE rfi SET"
            + " status='Submitted',round=round+1,locked=false,submitted_at=now(),updated_at=now()"
            + " WHERE id=?",
        id);
    return clean(rfi(id));
  }

  @PostMapping("/api/rfis/{id}/assign")
  Map<String, Object> assign(
      @PathVariable UUID id, @RequestBody List<String> engineers, Authentication a) {
    require(role(a).equals("ADMIN"), 403, "Administrator required");
    var current = rfi(id);
    require(!current.get("status").equals("Closed"), 409, Policy.CLOSED_MESSAGE);
    require(
        !engineers.isEmpty() && new HashSet<>(engineers).size() == engineers.size(),
        400,
        "Choose engineers");
    for (String e : engineers)
      require(
          db.queryForObject(
                  "SELECT count(*) FROM app_user WHERE id=? AND role='ENGINEER'", Integer.class, e)
              == 1,
          400,
          "Unknown engineer");
    var previous = new HashSet<String>();
    try {
      for (var e : json.readTree((String) current.get("assigned"))) previous.add(e.asText());
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    if (previous.equals(new HashSet<>(engineers))) return clean(current);
    actor(a);
    db.update(
        c -> {
          var p =
              c.prepareStatement(
                  "UPDATE rfi SET"
                      + " engineers=?,assignment_version=assignment_version+1,updated_at=now()"
                      + " WHERE id=?");
          p.setArray(1, c.createArrayOf("text", engineers.toArray()));
          p.setObject(2, id);
          return p;
        });
    for (String e : engineers)
      db.update("INSERT INTO notification(actor,rfi_id) VALUES(?,?)", e, id);
    return clean(rfi(id));
  }

  @PostMapping("/api/rfis/{id}/start")
  Map<String, Object> start(
      @PathVariable UUID id, @RequestBody Map<String, Integer> version, Authentication a) {
    var r = rfi(id);
    require(role(a).equals("ENGINEER") && assigned(r, a), 403, "Assigned engineer required");
    require(
        r.get("status").equals("Submitted") && r.get("revision").equals(version.get("revision")),
        409,
        "Request changed");
    actor(a);
    if (!(boolean) r.get("locked"))
      db.update("UPDATE rfi SET locked=true,updated_at=now() WHERE id=?", id);
    return clean(rfi(id));
  }

  record PhotoSpec(UUID id, String sha256, long bytes) {}

  record Manifest(
      UUID id,
      UUID rfiId,
      int revision,
      int round,
      int assignmentVersion,
      String deviceTime,
      String timezone,
      String decision,
      String notes,
      String reason,
      Double latitude,
      Double longitude,
      Double accuracy,
      String gpsTime,
      String gpsReason,
      List<PhotoSpec> photos) {}

  @PostMapping("/api/inspections")
  Map<String, Object> manifest(@RequestBody Manifest m, Authentication a) {
    require(
        m.id() != null && m.rfiId() != null && m.photos() != null && m.photos().size() <= 20,
        400,
        "Invalid manifest");
    var r = rfi(m.rfiId());
    require(role(a).equals("ENGINEER"), 403, "Engineer required");
    require(
        assigned(r, a)
            || db.queryForObject(
                    "SELECT count(*) FROM inspection WHERE id=? AND actor=?",
                    Integer.class,
                    m.id(),
                    a.getName())
                > 0,
        403,
        "Not assigned");
    require(
        m.id() != null && m.photos() != null && m.photos().size() <= 20, 400, "Invalid manifest");
    require(
        m.decision() != null && Set.of("Approved", "Rejected").contains(m.decision()),
        400,
        "Invalid decision");
    require(
        !m.decision().equals("Rejected") || (m.reason() != null && !m.reason().isBlank()),
        400,
        "Rejection reason required");
    require(
        m.latitude() != null && m.longitude() != null
            || (m.gpsReason() != null && !m.gpsReason().isBlank()),
        400,
        "GPS or unavailable reason required");
    validCoordinates(m.latitude(), m.longitude());
    require(
        m.accuracy() == null || (Double.isFinite(m.accuracy()) && m.accuracy() >= 0),
        400,
        "GPS accuracy must be non-negative");
    require(m.revision() > 0 && m.round() > 0 && m.assignmentVersion() > 0, 400, "Invalid version");
    try {
      ZoneId.of(m.timezone());
      if (m.gpsTime() != null) Instant.parse(m.gpsTime());
    } catch (Exception invalidTime) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid timezone or GPS time");
    }
    var ids = new HashSet<UUID>();
    for (var p : m.photos())
      require(
          p != null
              && p.id() != null
              && ids.add(p.id())
              && p.bytes() > 0
              && p.bytes() <= 5 * 1024 * 1024
              && p.sha256() != null
              && p.sha256().matches("[0-9a-f]{64}"),
          400,
          "Invalid photo manifest");
    Instant time;
    try {
      time = Instant.parse(m.deviceTime());
    } catch (Exception e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid device time");
    }
    String payload = encode(m),
        fingerprint = hash(payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    actor(a);
    db.update(
        "INSERT INTO"
            + " inspection(id,rfi_id,actor,fingerprint,manifest,round,device_time,late,clock_suspect)"
            + " VALUES(?,?,?,?,?::jsonb,?,?,?,?) ON CONFLICT DO NOTHING",
        m.id(),
        m.rfiId(),
        a.getName(),
        fingerprint,
        payload,
        m.round(),
        Timestamp.from(time),
        Policy.late(time, Instant.now()),
        Policy.suspicious(time, Instant.now()));
    var row = db.queryForMap("SELECT * FROM inspection WHERE id=? FOR UPDATE", m.id());
    require(row.get("actor").equals(a.getName()), 403, "Operation belongs to another user");
    require(
        row.get("fingerprint").equals(fingerprint),
        409,
        "Identifier reused with a different payload");
    return result(m.id());
  }

  Map<String, Object> inspection(UUID id, Authentication a) {
    var rows = db.queryForList("SELECT * FROM inspection WHERE id=?", id);
    require(!rows.isEmpty(), 404, "Inspection not found");
    var i = rows.getFirst();
    require(i.get("actor").equals(a.getName()), 403, "Inspection belongs to another user");
    return i;
  }

  Manifest read(Map<String, Object> i) {
    try {
      return json.readValue(i.get("manifest").toString(), Manifest.class);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  Map<String, Object> result(UUID id) {
    var r =
        db.queryForMap(
            "SELECT id,outcome,message,received_at,finalized_at,late,clock_suspect FROM inspection"
                + " WHERE id=?",
            id);
    r.put(
        "photos",
        db
            .queryForList("SELECT id,sha256,bytes FROM photo WHERE inspection_id=? ORDER BY id", id)
            .stream()
            .filter(
                p ->
                    validStoredPhoto(
                        new PhotoSpec(
                            (UUID) p.get("id"),
                            (String) p.get("sha256"),
                            ((Number) p.get("bytes")).longValue())))
            .toList());
    return r;
  }

  @GetMapping("/api/inspections/{id}")
  Map<String, Object> getInspection(@PathVariable UUID id, Authentication a) {
    inspection(id, a);
    return result(id);
  }

  @PutMapping("/api/inspections/{id}/photos/{photoId}")
  Map<String, Object> upload(
      @PathVariable UUID id,
      @PathVariable UUID photoId,
      @RequestParam("file") MultipartFile file,
      Authentication a)
      throws Exception {
    var initial = inspection(id, a);
    rfi((UUID) initial.get("rfi_id"));
    var i = db.queryForMap("SELECT * FROM inspection WHERE id=? FOR UPDATE", id);
    var spec =
        read(i).photos().stream()
            .filter(p -> p.id().equals(photoId))
            .findFirst()
            .orElseThrow(
                () -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Photo not in manifest"));
    byte[] data = file.getBytes();
    require(
        data.length == spec.bytes() && hash(data).equals(spec.sha256()),
        422,
        "Photo integrity check failed");
    writePhoto(photoId, data);
    actor(a);
    db.update(
        "INSERT INTO photo(id,inspection_id,sha256,bytes) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
        photoId,
        id,
        spec.sha256(),
        spec.bytes());
    var p = db.queryForMap("SELECT * FROM photo WHERE id=?", photoId);
    require(
        id.equals(p.get("inspection_id")) && spec.sha256().equals(p.get("sha256")),
        409,
        "Photo identifier reused");
    return result(id);
  }

  void writePhoto(UUID id, byte[] data) throws Exception {
    require(data.length <= 5 * 1024 * 1024, 413, "Photo too large");
    try (var stream =
        javax.imageio.ImageIO.createImageInputStream(new java.io.ByteArrayInputStream(data))) {
      var readers = javax.imageio.ImageIO.getImageReaders(stream);
      require(readers.hasNext(), 400, "Invalid image");
      var reader = readers.next();
      try {
        reader.setInput(stream);
        require(
            Set.of("JPEG", "PNG").contains(reader.getFormatName().toUpperCase(Locale.ROOT)),
            400,
            "Only JPEG and PNG evidence is supported");
        require(
            reader.getWidth(0) <= 4096 && reader.getHeight(0) <= 4096,
            400,
            "Resize photo before upload");
      } finally {
        reader.dispose();
      }
    }
    Path target = storage.resolve(id.toString() + "-" + hash(data));
    if (Files.exists(target) && Arrays.equals(Files.readAllBytes(target), data)) return;
    Path temp = Files.createTempFile(storage, "upload-", ".tmp");
    try {
      try (var out = new java.io.FileOutputStream(temp.toFile())) {
        out.write(data);
        out.getFD().sync();
      }
      Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      try (var directory = java.nio.channels.FileChannel.open(storage, StandardOpenOption.READ)) {
        directory.force(true);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  @PostMapping("/api/inspections/{id}/finalize")
  Map<String, Object> finish(@PathVariable UUID id, Authentication a) {
    var initial = inspection(id, a);
    var r = rfi((UUID) initial.get("rfi_id"));
    var i = db.queryForMap("SELECT * FROM inspection WHERE id=? FOR UPDATE", id);
    if (!i.get("outcome").equals("STAGING")) return result(id);
    var m = read(i);
    for (var p : m.photos()) {
      require(
          db.queryForObject(
                      "SELECT count(*) FROM photo WHERE id=? AND inspection_id=? AND sha256=? AND"
                          + " bytes=?",
                      Integer.class,
                      p.id(),
                      id,
                      p.sha256(),
                      p.bytes())
                  == 1
              && validStoredPhoto(p),
          409,
          "Photos missing or corrupt; retry the saved upload");
    }
    String conflict =
        Policy.conflict(
            m.revision(),
            m.round(),
            m.assignmentVersion(),
            (int) r.get("revision"),
            (int) r.get("round"),
            (int) r.get("assignment_version"),
            (String) r.get("status"));
    if (!assigned(r, a)) conflict = "Assignment changed. Evidence retained for review.";
    String finalStatus = Policy.finalStatus(m.decision(), (int) r.get("round"));
    actor(a);
    db.update(
        "UPDATE inspection SET outcome=?,message=?,finalized_at=now(),late=late OR device_time <"
            + " now()-interval '24 hours' WHERE id=?",
        conflict == null ? "ACCEPTED" : "CONFLICT",
        conflict != null ? conflict : finalStatus.equals("Closed") ? Policy.CLOSED_MESSAGE : null,
        id);
    if (conflict == null) {
      db.update(
          "UPDATE rfi SET status='Inspected',locked=true,updated_at=now() WHERE id=?", m.rfiId());
      db.update("UPDATE rfi SET status=?,updated_at=now() WHERE id=?", m.decision(), m.rfiId());
      if (finalStatus.equals("Closed"))
        db.update("UPDATE rfi SET status='Closed',updated_at=now() WHERE id=?", m.rfiId());
    }
    return result(id);
  }

  boolean validStoredPhoto(PhotoSpec photo) {
    try {
      Path path = storage.resolve(photo.id() + "-" + photo.sha256());
      return Files.size(path) == photo.bytes()
          && hash(Files.readAllBytes(path)).equals(photo.sha256());
    } catch (java.io.IOException missing) {
      return false;
    }
  }

  @GetMapping("/api/rfis/{id}/history")
  Map<String, Object> history(@PathVariable UUID id, Authentication a) {
    access(rfi(id), a);
    return Map.of(
        "inspections",
        db.queryForList(
            "SELECT id,actor,manifest::text,"
                + " outcome,message,device_time,received_at,finalized_at,late,clock_suspect FROM"
                + " inspection WHERE rfi_id=? ORDER BY received_at",
            id),
        "audit",
        db.queryForList(
            "SELECT * FROM audit WHERE (entity='rfi' AND entity_id=?) OR (entity='inspection' AND"
                + " entity_id IN(SELECT id::text FROM inspection WHERE rfi_id=?))"
                + " OR (entity='photo' AND entity_id IN(SELECT id::text FROM photo WHERE rfi_id=?"
                + " OR inspection_id IN(SELECT id FROM inspection WHERE rfi_id=?))) ORDER BY id",
            id.toString(),
            id,
            id,
            id));
  }

  @GetMapping("/api/rfis/{id}/photos")
  List<Map<String, Object>> photos(@PathVariable UUID id, Authentication a) {
    access(rfi(id), a);
    return db.queryForList("SELECT id,sha256,bytes FROM photo WHERE rfi_id=?", id);
  }

  @PutMapping("/api/rfis/{id}/photos/{photoId}")
  Map<String, Object> contractorPhoto(
      @PathVariable UUID id,
      @PathVariable UUID photoId,
      @RequestParam("file") MultipartFile file,
      Authentication a)
      throws Exception {
    var r = rfi(id);
    contractor(r, a);
    require(
        !((boolean) r.get("locked")) && List.of("Draft", "Submitted").contains(r.get("status")),
        409,
        "Request is locked");
    byte[] bytes = file.getBytes();
    writePhoto(photoId, bytes);
    actor(a);
    int inserted =
        db.update(
            "INSERT INTO photo(id,rfi_id,sha256,bytes) VALUES(?,?,?,?) ON CONFLICT DO NOTHING",
            photoId,
            id,
            hash(bytes),
            bytes.length);
    var p = db.queryForMap("SELECT * FROM photo WHERE id=?", photoId);
    require(
        id.equals(p.get("rfi_id")) && hash(bytes).equals(p.get("sha256")), 409, "Photo ID reused");
    if (inserted > 0)
      db.update("UPDATE rfi SET revision=revision+1,updated_at=now() WHERE id=?", id);
    return Map.of("id", photoId);
  }

  @GetMapping("/api/photos/{id}")
  ResponseEntity<byte[]> photo(@PathVariable UUID id, Authentication a) throws Exception {
    var rows = db.queryForList("SELECT * FROM photo WHERE id=?", id);
    require(!rows.isEmpty(), 404, "Photo not found");
    var p = rows.getFirst();
    UUID rid = (UUID) p.get("rfi_id");
    if (rid == null)
      rid =
          db.queryForObject(
              "SELECT rfi_id FROM inspection WHERE id=?", UUID.class, p.get("inspection_id"));
    access(rfi(rid), a);
    var bytes = Files.readAllBytes(storage.resolve(id + "-" + p.get("sha256")));
    return ResponseEntity.ok()
        .contentType(
            bytes.length > 0 && bytes[0] == (byte) 0x89
                ? MediaType.IMAGE_PNG
                : MediaType.IMAGE_JPEG)
        .body(bytes);
  }

  @PostMapping("/api/devices")
  Map<String, String> token(@RequestBody Map<String, String> b, Authentication a) {
    require(role(a).equals("ENGINEER"), 403, "Engineer required");
    require(
        b.get("token") != null && !b.get("token").isBlank() && b.get("token").length() <= 4096,
        400,
        "Valid token required");
    db.update(
        "INSERT INTO device_token VALUES(?,?) ON CONFLICT(token) DO UPDATE SET"
            + " actor=EXCLUDED.actor",
        a.getName(),
        b.get("token"));
    return Map.of("status", "registered");
  }
}
