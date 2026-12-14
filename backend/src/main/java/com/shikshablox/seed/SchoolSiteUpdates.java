package com.shikshablox.seed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.shikshablox.modules.website.ContentService;
import com.shikshablox.modules.website.NavigationService;
import com.shikshablox.modules.website.PageService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.config.ConfigService;
import com.shikshablox.platform.files.MediaService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * One-time content updates to a live school website, from {@code seed/<slug>/updates/<id>.json}.
 * {@link SchoolSiteSeeder} builds a site only once, so later changes the school asked us to make
 * are applied here, on top of whatever the site holds now.
 *
 * <p>An update runs once per school: when it finishes, an audit entry {@code
 * website.content_update} with the update id is written, and the update is never run again (so a
 * later change made in Studio is not undone). Each step also checks whether it is already done, so
 * an update that stopped half way can safely run again.
 *
 * <p>Steps: remove staff entries by name; upload photos; change staff cards and news pictures; add
 * photo albums; edit pages (replace text, set block properties, insert blocks after a block);
 * create pages; add footer links; set school settings. Photos are named {@code @img:<file>} in
 * blocks and resolved to the uploaded media.
 */
@Component
@Order(21)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class SchoolSiteUpdates implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(SchoolSiteUpdates.class);

  /** Updates per school slug, applied in order. */
  static final Map<String, List<String>> UPDATES =
      Map.of(
          "moriah",
          List.of(
              "2026-12-07-handbook-gallery",
              "2026-12-08-teachers",
              "2026-12-08-premalatha-closeup",
              "2026-12-11-teachers-prayer",
              "2026-12-14-home-children",
              "2026-12-14-teachers-year",
              "2026-12-14-training-news-photo"));

  static final String DONE_ACTION = "website.content_update";

  /** Same advisory lock as the site seeder: one instance at a time. */
  private static final long LOCK_KEY = 0x5B_4D_4F_52_49_41_48L;

  private final OrganizationService organizations;
  private final PageService pages;
  private final ContentService content;
  private final MediaService media;
  private final NavigationService navigation;
  private final ConfigService config;
  private final AuditService audit;
  private final JdbcClient jdbc;
  private final DataSource dataSource;
  private final ObjectMapper json;

  SchoolSiteUpdates(
      OrganizationService organizations,
      PageService pages,
      ContentService content,
      MediaService media,
      NavigationService navigation,
      ConfigService config,
      AuditService audit,
      JdbcClient jdbc,
      DataSource dataSource,
      ObjectMapper json) {
    this.organizations = organizations;
    this.pages = pages;
    this.content = content;
    this.media = media;
    this.navigation = navigation;
    this.config = config;
    this.audit = audit;
    this.jdbc = jdbc;
    this.dataSource = dataSource;
    this.json = json;
  }

  @Override
  public void run(ApplicationArguments args) {
    try (Connection c = dataSource.getConnection();
        Statement st = c.createStatement()) {
      st.execute("select pg_advisory_lock(" + LOCK_KEY + ")");
      try {
        UPDATES.forEach((slug, ids) -> ids.forEach(id -> applyOnce(slug, id)));
      } finally {
        st.execute("select pg_advisory_unlock(" + LOCK_KEY + ")");
      }
    } catch (SQLException e) {
      log.error("School website updates could not take their lock", e);
    }
  }

  private void applyOnce(String slug, String updateId) {
    Organization org = organizations.findBySlug(slug).orElse(null);
    if (org == null) {
      return;
    }
    try {
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (done(updateId)) {
              return null;
            }
            boolean seeded = jdbc.sql("select count(*) from page").query(Long.class).single() > 0;
            if (!seeded) {
              return null; // the site has not been built yet; try again on the next start
            }
            String base = "seed/" + slug + "/updates/";
            try {
              apply(base, json.readTree(read(base + updateId + ".json")));
            } catch (IOException e) {
              throw new java.io.UncheckedIOException(e);
            }
            audit.record(DONE_ACTION, "site", updateId, null, Map.of("update", updateId));
            return null;
          });
      log.info("Website update {} applied for {}", updateId, slug);
    } catch (Exception e) {
      log.error("Website update {} failed for {}", updateId, slug, e);
    }
  }

  private boolean done(String updateId) {
    return jdbc.sql("select exists(select 1 from audit_log where action = ? and entity_id = ?)")
        .params(DONE_ACTION, updateId)
        .query(Boolean.class)
        .single();
  }

  void apply(String base, JsonNode spec) throws IOException {
    // 1. Staff who have left.
    Set<String> leaving = new HashSet<>();
    spec.path("removeStaff").forEach(n -> leaving.add(n.asText()));
    for (ContentService.Item it : content.list("staff")) {
      if (leaving.contains(it.data().path("title").asText())) {
        content.delete("staff", it.id());
      }
    }

    // 2. Photos (reused when a photo of that name was already uploaded by an earlier run).
    Map<String, UUID> images = new HashMap<>();
    Iterator<Map.Entry<String, JsonNode>> it = spec.path("images").fields();
    while (it.hasNext()) {
      var e = it.next();
      String file = e.getKey();
      UUID existing =
          jdbc.sql(
                  "select id from media_asset where original_filename = ? and folder = ?"
                      + " order by created_at limit 1")
              .params(file, spec.path("id").asText())
              .query(UUID.class)
              .optional()
              .orElse(null);
      if (existing == null) {
        existing =
            media
                .upload(
                    new MediaService.Upload(
                        file,
                        read(base + file),
                        MediaService.Visibility.PUBLIC,
                        e.getValue().path("alt").asText(null),
                        null,
                        spec.path("id").asText(),
                        e.getValue().path("students").asBoolean(false)))
                .id();
      }
      images.put(file, existing);
    }

    // 2b. Staff cards, by name: an existing card gets the new role / photo, a new one is added
    // (published) after the card named in "after", or at the end. "renameFrom" gives the card of
    // that name the new title; "imageAlt" rewrites the description of the card's photo.
    for (JsonNode st : spec.path("staff")) {
      String title = st.path("title").asText();
      List<ContentService.Item> staff = content.list("staff");
      ContentService.Item existing = staffCard(staff, st);
      ObjectNode data =
          existing == null ? json.createObjectNode() : (ObjectNode) existing.data().deepCopy();
      data.put("title", title);
      if (st.hasNonNull("role")) {
        data.put("role", st.path("role").asText());
      }
      if (st.hasNonNull("image")) {
        data.put("imageId", image(images, st.path("image").asText()).toString());
      }
      if (st.hasNonNull("imageAlt") && data.hasNonNull("imageId")) {
        media.update(
            UUID.fromString(data.path("imageId").asText()),
            new MediaService.MetadataUpdate(
                st.path("imageAlt").asText(), null, null, null, null, false));
      }
      if (existing != null) {
        content.update("staff", existing.id(), data);
        continue;
      }
      UUID created = content.create("staff", data, true).id();
      String after = st.path("after").asText(null);
      if (after != null) {
        List<UUID> order = new ArrayList<>();
        for (ContentService.Item i : staff) {
          order.add(i.id());
          if (after.equals(i.data().path("title").asText())) {
            order.add(created);
          }
        }
        if (order.contains(created)) {
          content.reorder("staff", order);
        }
      }
    }

    // 2c. News stories, by title: a new picture.
    for (JsonNode story : spec.path("news")) {
      String title = story.path("title").asText();
      for (ContentService.Item i : content.list("news")) {
        if (title.equals(i.data().path("title").asText())) {
          ObjectNode data = (ObjectNode) i.data().deepCopy();
          data.put("imageId", image(images, story.path("image").asText()).toString());
          content.update("news", i.id(), data);
        }
      }
    }

    // 3. Albums, by title.
    Set<String> albums = new HashSet<>();
    content.list("albums").forEach(a -> albums.add(a.data().path("title").asText()));
    for (JsonNode a : spec.path("albums")) {
      if (albums.contains(a.path("title").asText())) {
        continue;
      }
      ObjectNode data = json.createObjectNode();
      data.put("title", a.path("title").asText());
      if (a.hasNonNull("summary")) {
        data.put("summary", a.path("summary").asText());
      }
      if (a.hasNonNull("date")) {
        data.put("date", a.path("date").asText());
      }
      ArrayNode ids = data.putArray("imageIds");
      a.path("images").forEach(n -> ids.add(image(images, n.asText()).toString()));
      content.create("albums", data, true);
    }

    // 4. Changes to existing pages (standard pages by template key, others by slug).
    Map<String, UUID> pageIds = new HashMap<>();
    for (PageService.PageSummary p : pages.list("en")) {
      pageIds.put(p.slug(), p.id());
      if (p.templateKey() != null) {
        pageIds.put(p.templateKey(), p.id());
      }
    }
    Iterator<Map.Entry<String, JsonNode>> pi = spec.path("pages").fields();
    while (pi.hasNext()) {
      var e = pi.next();
      UUID id = pageIds.get(e.getKey());
      if (id == null) {
        log.warn("Website update: no page {}", e.getKey());
        continue;
      }
      editPage(id, e.getKey(), e.getValue(), images);
    }

    // 5. New pages.
    Iterator<Map.Entry<String, JsonNode>> np = spec.path("newPages").fields();
    while (np.hasNext()) {
      var e = np.next();
      if (pages.idBySlug(e.getKey()).isPresent()) {
        pageIds.put(e.getKey(), pages.idBySlug(e.getKey()).get());
        continue;
      }
      JsonNode page = e.getValue();
      PageService.PageDetail d = pages.createCustom(e.getKey(), page.path("title").asText(), "en");
      ObjectNode doc = json.createObjectNode().put("schemaVersion", 1);
      doc.set("blocks", resolve(page.path("blocks").deepCopy(), images));
      JsonNode seo = page.has("seo") ? page.get("seo") : d.seo();
      pages.saveDraft(d.id(), "en", d.title(), seo, doc, true);
      pages.publish(d.id(), "en", "Content update");
      pageIds.put(e.getKey(), d.id());
    }

    // 6. Footer links (added at the end, once per page).
    if (spec.path("footerAdd").isArray() && !spec.path("footerAdd").isEmpty()) {
      ArrayNode footer = (ArrayNode) navigation.menu("footer").deepCopy();
      Set<String> linked = new HashSet<>();
      footer.forEach(n -> linked.add(n.path("pageId").asText()));
      boolean changed = false;
      for (JsonNode add : spec.path("footerAdd")) {
        UUID page = pageIds.get(add.path("page").asText());
        if (page == null) {
          throw new IllegalStateException("Unknown footer page " + add.path("page").asText());
        }
        if (linked.add(page.toString())) {
          ObjectNode o = footer.addObject();
          o.putObject("label").put("en", add.path("label").asText());
          o.put("pageId", page.toString());
          changed = true;
        }
      }
      if (changed) {
        navigation.saveMenu("footer", footer);
      }
    }

    // 7. School settings.
    Iterator<Map.Entry<String, JsonNode>> ci = spec.path("config").fields();
    while (ci.hasNext()) {
      var e = ci.next();
      config.setForSchool(e.getKey(), e.getValue());
    }
  }

  /** The card with the entry's title, else the one still under its "renameFrom" name. */
  static ContentService.Item staffCard(List<ContentService.Item> staff, JsonNode entry) {
    for (String name :
        new String[] {entry.path("title").asText(), entry.path("renameFrom").asText(null)}) {
      for (ContentService.Item i : staff) {
        if (name != null && name.equals(i.data().path("title").asText())) {
          return i;
        }
      }
    }
    return null;
  }

  /** Applies replaceText, setProps and insertAfter to the published page, then republishes it. */
  private void editPage(UUID id, String name, JsonNode change, Map<String, UUID> images) {
    PageService.PageDetail d = pages.get(id, "en");
    JsonNode published = d.publishedDocument();
    if (published == null || !published.path("blocks").isArray()) {
      log.warn("Website update: page {} is not published, left alone", name);
      return;
    }
    ObjectNode doc = (ObjectNode) published.deepCopy();
    ArrayNode blocks = (ArrayNode) doc.get("blocks");
    boolean changed = false;

    for (JsonNode pair : change.path("replaceText")) {
      String from = pair.get(0).asText();
      String to = pair.get(1).asText();
      if (replaceText(blocks, from, to)) {
        changed = true;
      }
    }

    Iterator<Map.Entry<String, JsonNode>> sp = change.path("setProps").fields();
    while (sp.hasNext()) {
      var e = sp.next();
      ObjectNode block = block(blocks, e.getKey());
      if (block == null) {
        log.warn("Website update: page {} has no block {}", name, e.getKey());
        continue;
      }
      ObjectNode props = block.with("props");
      Iterator<Map.Entry<String, JsonNode>> pv = e.getValue().fields();
      while (pv.hasNext()) {
        var v = pv.next();
        JsonNode value = resolve(v.getValue().deepCopy(), images);
        if (!value.equals(props.get(v.getKey()))) {
          props.set(v.getKey(), value);
          changed = true;
        }
      }
    }

    Iterator<Map.Entry<String, JsonNode>> ia = change.path("insertAfter").fields();
    while (ia.hasNext()) {
      var e = ia.next();
      int at = index(blocks, e.getKey());
      if (at < 0) {
        log.warn("Website update: page {} has no block {}, inserting at the end", name, e.getKey());
        at = blocks.size() - 1;
      }
      for (JsonNode add : e.getValue()) {
        if (block(blocks, add.path("id").asText()) != null) {
          continue; // already there
        }
        blocks.insert(++at, resolve(add.deepCopy(), images));
        changed = true;
      }
    }

    if (!changed) {
      return;
    }
    if (d.draftDocument() != null && !d.draftDocument().equals(published)) {
      log.warn("Website update: page {} had unpublished draft changes; they are replaced", name);
    }
    pages.saveDraft(id, "en", d.title(), d.seo(), doc, true);
    pages.publish(id, "en", "Content update");
  }

  private static boolean replaceText(JsonNode node, String from, String to) {
    boolean changed = false;
    if (node.isObject()) {
      ObjectNode o = (ObjectNode) node;
      Iterator<Map.Entry<String, JsonNode>> f = o.fields();
      while (f.hasNext()) {
        var e = f.next();
        if (e.getValue().isTextual() && e.getValue().asText().contains(from)) {
          e.setValue(TextNode.valueOf(e.getValue().asText().replace(from, to)));
          changed = true;
        } else if (e.getValue().isContainerNode()) {
          changed |= replaceText(e.getValue(), from, to);
        }
      }
    } else if (node.isArray()) {
      ArrayNode a = (ArrayNode) node;
      for (int i = 0; i < a.size(); i++) {
        if (a.get(i).isTextual() && a.get(i).asText().contains(from)) {
          a.set(i, TextNode.valueOf(a.get(i).asText().replace(from, to)));
          changed = true;
        } else if (a.get(i).isContainerNode()) {
          changed |= replaceText(a.get(i), from, to);
        }
      }
    }
    return changed;
  }

  private static int index(ArrayNode blocks, String id) {
    for (int i = 0; i < blocks.size(); i++) {
      if (id.equals(blocks.get(i).path("id").asText())) {
        return i;
      }
    }
    return -1;
  }

  private static ObjectNode block(ArrayNode blocks, String id) {
    int i = index(blocks, id);
    return i < 0 ? null : (ObjectNode) blocks.get(i);
  }

  private static UUID image(Map<String, UUID> images, String file) {
    UUID id = images.get(file);
    if (id == null) {
      throw new IllegalStateException("Unknown update image " + file);
    }
    return id;
  }

  /** Replaces "@img:<file>" strings anywhere in the tree with the uploaded media id. */
  private JsonNode resolve(JsonNode node, Map<String, UUID> images) {
    if (node.isTextual() && node.asText().startsWith("@img:")) {
      return TextNode.valueOf(image(images, node.asText().substring(5)).toString());
    }
    if (node.isObject()) {
      ObjectNode o = (ObjectNode) node;
      o.fieldNames().forEachRemaining(k -> o.set(k, resolve(o.get(k), images)));
    } else if (node.isArray()) {
      ArrayNode a = (ArrayNode) node;
      for (int i = 0; i < a.size(); i++) {
        a.set(i, resolve(a.get(i), images));
      }
    }
    return node;
  }

  private static byte[] read(String name) throws IOException {
    try (InputStream in = new ClassPathResource(name).getInputStream()) {
      return in.readAllBytes();
    }
  }
}
