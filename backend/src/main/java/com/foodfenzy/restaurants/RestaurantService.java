package com.foodfenzy.restaurants;

import com.foodfenzy.config.Db;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RestaurantService {
  private final Db db;

  public RestaurantService(Db db) {
    this.db = db;
  }

  public record Profile(
      @NotBlank @Size(max = 120) String name,
      @NotBlank @Size(max = 2000) String description,
      @NotBlank @Size(max = 100) String cuisine,
      @NotBlank @Size(max = 100) String city,
      @NotBlank @Size(max = 250) String address,
      @NotBlank @Pattern(regexp = "[6-9][0-9]{9}") String phone,
      @NotBlank @Size(max = 2000) @Pattern(regexp = "(/images/[^\\s]+|https://[^\\s]+)")
          String imageUrl,
      @NotNull LocalTime openingTime,
      @NotNull LocalTime closingTime,
      boolean allDay,
      @NotBlank @Pattern(regexp = "[1-7](,[1-7]){0,6}") String openDays,
      boolean acceptingOrders) {}

  public Map<String, Object> decorate(Map<String, Object> r) {
    r.put("open_now", isOpen(r, ZonedDateTime.now(ZoneId.of("Asia/Kolkata"))));
    r.put("timezone", "Asia/Kolkata");
    return r;
  }

  public static boolean isOpen(Map<String, Object> r, ZonedDateTime now) {
    if (!"APPROVED".equals(r.get("status")) || !Boolean.TRUE.equals(r.get("accepting_orders")))
      return false;
    Set<String> days = new HashSet<>(Arrays.asList(r.get("open_days").toString().split(",")));
    var time = now.toLocalTime();
    var start = LocalTime.parse(r.get("opening_time").toString());
    var end = LocalTime.parse(r.get("closing_time").toString());
    int day = now.getDayOfWeek().getValue();
    if (Boolean.TRUE.equals(r.get("all_day"))) return days.contains("" + day);
    if (start.isBefore(end))
      return days.contains("" + day) && !time.isBefore(start) && time.isBefore(end);
    // Overnight service belongs to the day on which the kitchen opened.
    return (!time.isBefore(start) && days.contains("" + day))
        || (time.isBefore(end) && days.contains("" + (day == 1 ? 7 : day - 1)));
  }

  public Map<String, Object> available(long id) {
    // Shared row lock coordinates checkout with suspension and opening-hours edits.
    var r = decorate(db.one("select * from restaurants where id=? for share", id));
    Db.require(
        Boolean.TRUE.equals(r.get("open_now")),
        "This restaurant is not accepting orders right now.");
    return r;
  }

  public Map<String, Object> owned(String email, long id) {
    requireRole(email, "RESTAURANT_OWNER");
    return db.one("select * from restaurants where id=? and owner_id=?", id, db.user(email));
  }

  public List<Map<String, Object>> mine(String email) {
    requireRole(email, "RESTAURANT_OWNER");
    return db.rows("select * from restaurants where owner_id=?", db.user(email)).stream()
        .map(this::decorate)
        .toList();
  }

  public List<Map<String, Object>> publicList(String search, String city) {
    return db
        .rows(
            "select"
                + " id,is_demo,name,description,cuisine,city,image_url,status,opening_time,closing_time,all_day,open_days,accepting_orders"
                + " from restaurants where status='APPROVED' and (name ilike ? or cuisine ilike ?)"
                + " and city ilike ? order by id",
            "%" + search + "%",
            "%" + search + "%",
            "%" + city + "%")
        .stream()
        .map(this::decorate)
        .toList();
  }

  public Map<String, Object> publicDetail(long id) {
    return decorate(
        db.one(
            "select"
                + " id,is_demo,name,description,cuisine,city,address,phone,image_url,status,opening_time,closing_time,all_day,open_days,accepting_orders"
                + " from restaurants where id=? and status='APPROVED'",
            id));
  }

  private void validate(Profile x) {
    Db.require(
        x.allDay() || !x.openingTime().equals(x.closingTime()),
        "Choose different opening and closing times, or select open all day.");
    Db.require(
        new HashSet<>(Arrays.asList(x.openDays().split(","))).size()
            == x.openDays().split(",").length,
        "Choose each opening day only once.");
  }

  @Transactional
  public Object apply(String email, Profile x) {
    requireRole(email, "RESTAURANT_OWNER");
    validate(x);
    long uid = db.user(email);
    db.one("select id from users where id=? for update", uid);
    Db.require(
        mine(email).isEmpty(),
        "You already have a restaurant application. Open your restaurant dashboard.");
    var r =
        db.one(
            "insert into"
                + " restaurants(owner_id,name,description,cuisine,city,address,phone,image_url,opening_time,closing_time,all_day,open_days,accepting_orders)"
                + " values(?,?,?,?,?,?,?,?,?,?,?,?,?) returning id",
            uid,
            x.name().trim(),
            x.description(),
            x.cuisine(),
            x.city().trim(),
            x.address().trim(),
            x.phone(),
            x.imageUrl(),
            x.openingTime(),
            x.closingTime(),
            x.allDay(),
            x.openDays(),
            x.acceptingOrders());

    history(
        email,
        ((Number) r.get("id")).longValue(),
        null,
        "PROFILE_CREATED",
        "Initial restaurant profile saved.");
    db.audit(uid, "RESTAURANT_APPLY", r.get("id"));
    return r;
  }

  @Transactional
  public void update(String email, long id, Profile x) {
    validate(x);
    owned(email, id);
    var previous = db.one("select * from restaurants where id=? for update", id);
    boolean identityChanged =
        !Objects.equals(previous.get("name"), x.name().trim())
            || !Objects.equals(previous.get("address"), x.address().trim())
            || !Objects.equals(previous.get("city"), x.city().trim())
            || !Objects.equals(previous.get("phone"), x.phone());
    db.jdbc.update(
        "update restaurants set"
            + " name=?,description=?,cuisine=?,city=?,address=?,phone=?,image_url=?,opening_time=?,closing_time=?,all_day=?,open_days=?,accepting_orders=?"
            + " where id=?",
        x.name().trim(),
        x.description(),
        x.cuisine(),
        x.city().trim(),
        x.address().trim(),
        x.phone(),
        x.imageUrl(),
        x.openingTime(),
        x.closingTime(),
        x.allDay(),
        x.openDays(),
        x.acceptingOrders(),
        id);
    if (identityChanged) {
      db.jdbc.update(
          "update restaurants set profile_version=profile_version+1, status=case when"
              + " status='SUSPENDED' then status else 'DRAFT' end, review_note='Business details"
              + " changed. Submit for review before accepting new orders.' where id=?",
          id);
      history(
          email,
          id,
          (UUID) previous.get("current_document_id"),
          "PROFILE_CHANGED",
          "Name, address, city or phone changed; a new platform review is required.");
    }
    db.audit(db.user(email), "RESTAURANT_UPDATE", id);
  }

  public void requireRole(String email, String role) {
    if (!db.one("select role from users where email=?", email).get("role").equals(role))
      throw new org.springframework.web.server.ResponseStatusException(
          org.springframework.http.HttpStatus.FORBIDDEN,
          "This operation is not available for your account type.");
  }

  public void history(String email, long id, UUID document, String action, String note) {
    db.jdbc.update(
        "insert into"
            + " restaurant_reviews(restaurant_id,document_id,actor_id,action,note,profile_version,profile_snapshot)"
            + " select"
            + " id,?,?,?,?,profile_version,jsonb_build_object('name',name,'address',address,'city',city,'phone',phone)"
            + " from restaurants where id=?",
        document,
        db.user(email),
        action,
        note,
        id);
  }

  @Transactional
  public void submit(String email, long id) {
    owned(email, id);
    var r = db.one("select * from restaurants where id=? for update", id);
    Db.require(
        !r.get("status").equals("SUSPENDED"),
        "Only an administrator can reactivate a suspended restaurant.");
    Db.require(
        r.get("current_document_id") != null, "Upload your FSSAI document before submitting.");
    Db.require(!r.get("status").equals("APPROVED"), "This restaurant is already approved.");
    db.jdbc.update("update restaurants set status='PENDING',review_note='' where id=?", id);
    history(email, id, (UUID) r.get("current_document_id"), "SUBMITTED", "");
  }

  @Transactional
  public void review(
      String email, long id, String status, String note, UUID documentId, Long profileVersion) {
    requireRole(email, "ADMIN");
    Db.require(
        List.of("APPROVED", "REJECTED", "SUSPENDED").contains(status), "Invalid restaurant status");
    Db.require(
        status.equals("APPROVED") || !note.isBlank(),
        "Explain the rejection or suspension to the restaurant owner.");
    var r = db.one("select * from restaurants where id=? for update", id);
    Db.require(
        profileVersion != null
            && profileVersion.longValue() == ((Number) r.get("profile_version")).longValue()
            && Objects.equals(documentId, r.get("current_document_id")),
        "The application changed. Refresh and inspect the current details before reviewing.");
    String current = r.get("status").toString();
    Db.require(!current.equals("DRAFT"), "The owner must submit the application first.");
    if (status.equals("APPROVED")) {
      Db.require(
          List.of("PENDING", "SUSPENDED").contains(current),
          "Only pending or suspended restaurants can be approved.");
      Db.require(
          !Boolean.TRUE.equals(r.get("is_demo")),
          "Demo kitchens cannot receive document approval. An operator must assign an owner"
              + " first.");
      Db.require(
          documentId != null && documentId.equals(r.get("current_document_id")),
          "The document changed or is missing. Open the current document before approving.");
      Db.require(
          !db.rows(
                  "select 1 from document_views where document_id=? and actor_id=? and"
                      + " profile_version=?",
                  documentId,
                  db.user(email),
                  profileVersion)
              .isEmpty(),
          "Open the submitted document before approving.");
    }
    if (status.equals("REJECTED"))
      Db.require(current.equals("PENDING"), "Only pending applications can be rejected.");
    if (status.equals("SUSPENDED"))
      Db.require(current.equals("APPROVED"), "Only approved restaurants can be suspended.");
    db.jdbc.update("update restaurants set status=?,review_note=? where id=?", status, note, id);
    history(email, id, (UUID) r.get("current_document_id"), status, note);
    db.audit(db.user(email), "RESTAURANT_" + status, id);
  }

  @Transactional
  public void archive(String email, long rid, long pid) {
    owned(email, rid);
    db.one("select id from products where id=? and restaurant_id=? for update", pid, rid);
    db.jdbc.update("update products set archived=true where id=? and restaurant_id=?", pid, rid);
    db.audit(db.user(email), "PRODUCT_ARCHIVE", pid);
  }

  @Transactional
  public Object saveProduct(String email, long restaurantId, Long id, ProductInput x) {
    owned(email, restaurantId);
    var r = db.one("select status from restaurants where id=? for share", restaurantId);
    Db.require(
        !r.get("status").equals("SUSPENDED"),
        "This restaurant is suspended. Contact the platform administrator.");
    db.one("select id from categories where id=?", x.categoryId());
    if (id == null) {
      var row =
          db.one(
              "insert into"
                  + " products(restaurant_id,category_id,name,description,price,image_url,vegetarian,stock,archived)"
                  + " values(?,?,?,?,?,?,?,?,?) returning id",
              restaurantId,
              x.categoryId(),
              x.name(),
              x.description(),
              x.price(),
              x.imageUrl(),
              x.vegetarian(),
              x.stock(),
              x.archived());
      db.audit(db.user(email), "PRODUCT_CREATE", row.get("id"));
      return row;
    }
    db.one("select id from products where id=? and restaurant_id=? for update", id, restaurantId);
    db.jdbc.update(
        "update products set"
            + " category_id=?,name=?,description=?,price=?,image_url=?,vegetarian=?,stock=?,archived=?"
            + " where id=? and restaurant_id=?",
        x.categoryId(),
        x.name(),
        x.description(),
        x.price(),
        x.imageUrl(),
        x.vegetarian(),
        x.stock(),
        x.archived(),
        id,
        restaurantId);
    db.audit(db.user(email), "PRODUCT_UPDATE", id);
    return Map.of("id", id);
  }
}
