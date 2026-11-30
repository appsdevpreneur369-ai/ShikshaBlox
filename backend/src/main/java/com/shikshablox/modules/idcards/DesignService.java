package com.shikshablox.modules.idcards;

import static com.shikshablox.modules.idcards.CardSupport.oneOf;
import static com.shikshablox.modules.idcards.CardSupport.opt;
import static com.shikshablox.modules.idcards.CardSupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** What a card looks like, and the photographs that go on it. */
@Service
public class DesignService {

  private static final long MAX_PHOTO = 5L * 1024 * 1024;

  public record Design(
      String holderType,
      String heading,
      String accent,
      String layout,
      boolean showBirthDate,
      boolean showBloodGroup,
      boolean showPhone,
      String signatory,
      String footer,
      LocalDate validUntil,
      long replacementPaise) {}

  public record Uploaded(int saved, List<String> problems) {}

  public record Upload(String filename, byte[] content) {}

  private final JdbcClient jdbc;
  private final AuditService audit;
  private final CardSupport support;
  private final MediaService media;

  DesignService(JdbcClient jdbc, AuditService audit, CardSupport support, MediaService media) {
    this.jdbc = jdbc;
    this.audit = audit;
    this.support = support;
    this.media = media;
  }

  Design design(String type) {
    return jdbc.sql("select * from idcard_design where holder_type = ?")
        .param(type)
        .query((rs, i) ->
            new Design(
                type,
                rs.getString("heading"),
                rs.getString("accent"),
                rs.getString("layout"),
                rs.getBoolean("show_birth_date"),
                rs.getBoolean("show_blood_group"),
                rs.getBoolean("show_phone"),
                rs.getString("signatory"),
                rs.getString("footer"),
                rs.getObject("valid_until", LocalDate.class),
                rs.getLong("replacement_paise")))
        .optional()
        .orElseGet(() ->
            new Design(
                type,
                "STUDENT".equals(type) ? "Student identity card" : "Staff identity card",
                "#1f4e8c",
                "PORTRAIT",
                false,
                true,
                true,
                "Principal",
                "If found, please return this card to the school.",
                null,
                0));
  }

  public List<Design> designs() {
    support.require("id_design");
    return List.of(design("STUDENT"), design("STAFF"));
  }

  public Design save(String holderType, Design in) {
    support.require("id_design");
    String type = CardSupport.type(holderType);
    String accent = in.accent() == null ? "" : in.accent().trim();
    if (!accent.matches("^#[0-9a-fA-F]{6}$")) {
      throw ApiException.badRequest("invalid_value", "Choose a colour.");
    }
    if (in.replacementPaise() < 0 || in.replacementPaise() > 1_000_000) {
      throw ApiException.badRequest("invalid_value", "Enter a valid replacement charge.");
    }
    if (in.replacementPaise() > 0) {
      support.require("id_replacement");
    }
    jdbc.sql(
            "insert into idcard_design (organization_id, holder_type, heading, accent, layout, show_birth_date, show_blood_group, show_phone,"
                + " signatory, footer, valid_until, replacement_paise) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                + " on conflict (organization_id, holder_type) do update set heading = excluded.heading, accent = excluded.accent,"
                + " layout = excluded.layout, show_birth_date = excluded.show_birth_date, show_blood_group = excluded.show_blood_group,"
                + " show_phone = excluded.show_phone, signatory = excluded.signatory, footer = excluded.footer,"
                + " valid_until = excluded.valid_until, replacement_paise = excluded.replacement_paise")
        .params(
            TenantContext.requireOrganizationId(),
            type,
            req(in.heading(), 60, "Heading"),
            accent,
            oneOf(in.layout(), Set.of("PORTRAIT", "LANDSCAPE"), "layout"),
            in.showBirthDate(),
            in.showBloodGroup(),
            in.showPhone(),
            opt(in.signatory(), 60, "Signatory"),
            opt(in.footer(), 200, "Footer"),
            in.validUntil(),
            in.replacementPaise())
        .update();
    audit.record("idcards.design_saved", "idcard_design", type, null, null);
    return design(type);
  }

  // ------------------------------------------------------------------ photographs

  String photoUrl(String key) {
    return key == null ? null : media.signedPrivateUrl(key, "photo");
  }

  /** Stores or replaces a person's card photograph (JPG or PNG, in the private store). */
  public void savePhoto(String type, UUID id, String filename, byte[] content) {
    support.require("id_design");
    CardSupport.Holder h = support.holder(type, id);
    if (content == null || content.length < 4) {
      throw ApiException.badRequest("empty_file", "Choose a photograph.");
    }
    boolean jpeg = (content[0] & 0xff) == 0xff && (content[1] & 0xff) == 0xd8;
    boolean png = (content[0] & 0xff) == 0x89 && content[1] == 'P' && content[2] == 'N';
    if (!jpeg && !png) {
      throw ApiException.badRequest("unsupported_type", "A photograph must be a JPG or PNG.");
    }
    String old = existing(h);
    MediaService.StoredFile f = media.storePrivate("id-photos", filename, content, MAX_PHOTO);
    try {
      jdbc.sql(
              "insert into idcard_photo (organization_id, "
                  + h.column()
                  + ", photo_key) values (?, ?, ?) on conflict ("
                  + h.column()
                  + ") do update set photo_key = excluded.photo_key, uploaded_at = now()")
          .params(TenantContext.requireOrganizationId(), id, f.storageKey())
          .update();
    } catch (RuntimeException e) {
      media.deletePrivate(List.of(f.storageKey()));
      throw e;
    }
    if (old != null) {
      media.deletePrivate(List.of(old));
    }
    audit.record(
        "idcards.photo_saved", h.student() ? "student" : "staff", id.toString(), null, null);
  }

  private String existing(CardSupport.Holder h) {
    return jdbc.sql("select photo_key from idcard_photo where " + h.column() + " = ?")
        .param(h.id())
        .query(String.class)
        .optional()
        .orElse(null);
  }

  public void removePhoto(String type, UUID id) {
    support.require("id_design");
    CardSupport.Holder h = support.holder(type, id);
    String old = existing(h);
    if (old == null) {
      return;
    }
    jdbc.sql("delete from idcard_photo where " + h.column() + " = ?").param(id).update();
    media.deletePrivate(List.of(old));
    audit.record(
        "idcards.photo_removed", h.student() ? "student" : "staff", id.toString(), null, null);
  }

  /**
   * Many photographs at once, each named after the admission number or employee code. Characters
   * that cannot be used in file names, such as "/", may be written as "-" or "_".
   */
  public Uploaded saveMany(String holderType, List<Upload> files) {
    support.require("id_design");
    String type = CardSupport.type(holderType);
    if (files.isEmpty() || files.size() > 100) {
      throw ApiException.badRequest("invalid_value", "Send from 1 to 100 photographs at a time.");
    }
    String sql =
        "STUDENT".equals(type)
            ? "select id from student where lower(regexp_replace(admission_no, '[^A-Za-z0-9]', '', 'g')) = ?"
            : "select id from staff where lower(regexp_replace(employee_code, '[^A-Za-z0-9]', '', 'g')) = ?";
    int saved = 0;
    List<String> problems = new java.util.ArrayList<>();
    for (Upload u : files) {
      String name = u.filename() == null ? "" : u.filename();
      int dot = name.lastIndexOf('.');
      String key =
          (dot > 0 ? name.substring(0, dot) : name)
              .replaceAll("[^A-Za-z0-9]", "")
              .toLowerCase(java.util.Locale.ROOT);
      List<UUID> ids =
          key.isEmpty() ? List.of() : jdbc.sql(sql).param(key).query(UUID.class).list();
      if (ids.size() != 1) {
        problems.add(
            name + (ids.isEmpty() ? ": no one has this number." : ": more than one match."));
        continue;
      }
      try {
        savePhoto(type, ids.get(0), name, u.content());
        saved++;
      } catch (ApiException e) {
        problems.add(name + ": " + e.getMessage());
      }
    }
    return new Uploaded(saved, problems);
  }
}
