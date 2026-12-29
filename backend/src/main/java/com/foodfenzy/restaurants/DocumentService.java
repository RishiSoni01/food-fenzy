package com.foodfenzy.restaurants;

import com.foodfenzy.config.Db;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class DocumentService {
  public static final long MAX = 10 * 1024 * 1024;
  private final Db db;
  private final RestaurantService restaurants;
  private final Path root;

  public DocumentService(
      Db db, RestaurantService r, @Value("${app.upload-dir:.tooling/uploads}") String dir)
      throws IOException {
    this.db = db;
    restaurants = r;
    root = Path.of(dir).toAbsolutePath().normalize();
    Files.createDirectories(root);
  }

  public List<Map<String, Object>> list(String email, long rid) {
    access(email, rid);
    return db.rows(
        "select id,restaurant_id,original_name,media_type,byte_size,fssai_number,created_at from"
            + " restaurant_documents where restaurant_id=? order by created_at desc",
        rid);
  }

  private void access(String email, long rid) {
    var role = db.one("select role from users where email=?", email).get("role");
    if (role.equals("ADMIN")) db.one("select id from restaurants where id=?", rid);
    else restaurants.owned(email, rid);
  }

  @Transactional
  public Object upload(String email, long rid, String number, MultipartFile file)
      throws IOException {
    restaurants.owned(email, rid);
    Db.require(
        number != null && number.matches("[0-9]{14}"),
        "Enter a 14-digit FSSAI registration/licence number.");
    Db.require(
        file != null && !file.isEmpty() && file.getSize() <= MAX,
        "Choose a non-empty PDF, JPG or PNG up to 10 MB.");
    var r = db.one("select * from restaurants where id=? for update", rid);
    Db.require(
        ((Number)
                    db.one(
                            "select count(*) as n from restaurant_documents where restaurant_id=?",
                            rid)
                        .get("n"))
                .intValue()
            < 20,
        "Document version limit reached. Contact the platform operator.");
    String raw = Optional.ofNullable(file.getOriginalFilename()).orElse("");
    String name = raw.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^a-zA-Z0-9 ._()-]", "_");
    Db.require(!name.isBlank() && name.length() <= 160, "Use a filename up to 160 characters.");
    String ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    String type =
        switch (ext) {
          case "pdf" -> "application/pdf";
          case "png" -> "image/png";
          case "jpg", "jpeg" -> "image/jpeg";
          default -> "";
        };
    Db.require(
        !type.isEmpty() && type.equalsIgnoreCase(file.getContentType()),
        "The filename and file type must match a PDF, JPG or PNG.");
    byte[] bytes;
    try (var in = file.getInputStream()) {
      bytes = in.readNBytes((int) MAX + 1);
    }
    Db.require(bytes.length > 0 && bytes.length <= MAX, "Maximum document size is 10 MB.");
    if (type.equals("application/pdf")) {
      Db.require(
          bytes.length >= 12
              && new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")
              && new String(
                      bytes,
                      Math.max(0, bytes.length - 1024),
                      Math.min(1024, bytes.length),
                      StandardCharsets.ISO_8859_1)
                  .contains("%%EOF"),
          "The PDF signature is invalid or the file is incomplete.");
    } else {
      boolean signature =
          type.equals("image/png")
              ? bytes.length > 8
                  && Arrays.equals(
                      Arrays.copyOf(bytes, 8), new byte[] {(byte) 137, 80, 78, 71, 13, 10, 26, 10})
              : bytes.length > 3
                  && (bytes[0] & 255) == 255
                  && (bytes[1] & 255) == 216
                  && (bytes[2] & 255) == 255;
      Db.require(signature, "The file content does not match its image type.");
      try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
        var readers = ImageIO.getImageReaders(stream);
        Db.require(readers.hasNext(), "This image could not be read.");
        var reader = readers.next();
        try {
          reader.setInput(stream);
          long width = reader.getWidth(0), height = reader.getHeight(0);
          Db.require(
              width > 0 && height > 0 && width * height <= 16000000,
              "Use an image with at most 16 million pixels.");
          Db.require(reader.read(0) != null, "This image is incomplete.");
        } finally {
          reader.dispose();
        }
      } catch (IOException e) {
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST, "This image is damaged or incomplete.");
      }
    }
    UUID id = UUID.randomUUID();
    String storage = id + ".bin";
    Path path = root.resolve(storage);
    // The database transaction owns the file: failed transactions remove their new upload.
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            if (status != STATUS_COMMITTED)
              try {
                Files.deleteIfExists(path);
              } catch (IOException ignored) {
                /* Daily orphan cleanup retries. */
              }
          }
        });
    try {
      Files.write(path, bytes, StandardOpenOption.CREATE_NEW);
    } catch (IOException e) {
      throw new ResponseStatusException(
          HttpStatus.SERVICE_UNAVAILABLE, "Document storage is unavailable. Please retry.");
    }
    String digest;
    try {
      digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    db.jdbc.update(
        "insert into"
            + " restaurant_documents(id,restaurant_id,uploaded_by,fssai_number,original_name,storage_name,media_type,byte_size,sha256)"
            + " values(?,?,?,?,?,?,?,?,?)",
        id,
        rid,
        db.user(email),
        number,
        name,
        storage,
        type,
        bytes.length,
        digest);
    // A suspension survives replacement; all other states return to draft until resubmitted.
    db.jdbc.update(
        "update restaurants set current_document_id=?,fssai_number=?,status=case when"
            + " status='SUSPENDED' then 'SUSPENDED' else 'DRAFT' end,review_note='Document updated;"
            + " submit for review before accepting new orders.' where id=?",
        id,
        number,
        rid);
    restaurants.history(
        email,
        rid,
        id,
        "DOCUMENT_UPLOADED",
        "Document version uploaded; previous review does not approve this version.");
    return Map.of("id", id);
  }

  @Transactional
  public ResponseEntity<byte[]> read(String email, UUID id, boolean preview) throws IOException {
    var d = db.one("select * from restaurant_documents where id=?", id);
    access(email, ((Number) d.get("restaurant_id")).longValue());
    var profile =
        db.one(
            "select profile_version from restaurants where id=? for share", d.get("restaurant_id"));
    Path p = root.resolve(d.get("storage_name").toString()).normalize();
    if (!p.getParent().equals(root) || !Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "Document file is unavailable. Ask the owner to upload it again.");
    byte[] body = Files.readAllBytes(p);
    if (db.one("select role from users where email=?", email).get("role").equals("ADMIN"))
      db.jdbc.update(
          "insert into document_views(document_id,actor_id,profile_version) values(?,?,?) on"
              + " conflict(document_id,actor_id) do update set"
              + " viewed_at=now(),profile_version=excluded.profile_version",
          id,
          db.user(email),
          profile.get("profile_version"));
    String type = d.get("media_type").toString();
    boolean inline = preview && type.startsWith("image/");
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(type))
        .header(
            "Content-Disposition",
            (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(d.get("original_name").toString(), StandardCharsets.UTF_8)
                .build()
                .toString())
        .header("Cache-Control", "no-store, private")
        .header("X-Content-Type-Options", "nosniff")
        .header("Content-Security-Policy", "default-src 'none'; sandbox; frame-ancestors 'none'")
        .body(body);
  }

  @Scheduled(initialDelay = 60000, fixedDelay = 86400000)
  public void cleanOrphans() throws IOException {
    try (var files = Files.list(root)) {
      for (Path p :
          files.filter(x -> x.getFileName().toString().matches("[a-f0-9-]{36}\\.bin")).toList()) {
        if (Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)
            && Files.getLastModifiedTime(p).toInstant().isBefore(Instant.now().minusSeconds(86400))
            && db.rows(
                    "select id from restaurant_documents where storage_name=?",
                    p.getFileName().toString())
                .isEmpty()) Files.deleteIfExists(p);
      }
    }
  }
}
