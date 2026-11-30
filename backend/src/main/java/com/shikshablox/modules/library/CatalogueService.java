package com.shikshablox.modules.library;

import static com.shikshablox.modules.library.LibrarySupport.oneOf;
import static com.shikshablox.modules.library.LibrarySupport.opt;
import static com.shikshablox.modules.library.LibrarySupport.range;
import static com.shikshablox.modules.library.LibrarySupport.req;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** The catalogue: titles, their copies and online resources. */
@Service
public class CatalogueService {

  private static final Set<String> KINDS = Set.of("BOOK", "PERIODICAL", "MEDIA", "ONLINE");
  private static final Set<String> CONDITIONS = Set.of("GOOD", "DAMAGED", "LOST", "WITHDRAWN");

  public record TitleInput(
      String kind,
      String title,
      String authors,
      String isbn,
      String publisher,
      Integer publishedYear,
      String category,
      String language,
      String shelf,
      String resourceUrl,
      Integer copies,
      Long pricePaise) {}

  public record Title(
      UUID id,
      String kind,
      String title,
      String authors,
      String isbn,
      String publisher,
      Integer publishedYear,
      String category,
      String language,
      String shelf,
      String resourceUrl,
      int copies,
      int available,
      int waiting) {}

  public record Copy(
      UUID id,
      String accessionNo,
      String condition,
      Long pricePaise,
      String state,
      String borrower,
      LocalDate dueOn) {}

  public record Hold(UUID id, String borrower, String status, LocalDate readyUntil) {}

  public record Detail(Title title, List<Copy> copies, List<Hold> reservations) {}

  public record Imported(int titles, int copies, List<String> errors) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final LibrarySupport support;
  private final Holds holds;

  CatalogueService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      LibrarySupport support,
      Holds holds) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.holds = holds;
  }

  /** A copy that is in good condition, not lent and not set aside for anyone. */
  static final String FREE =
      "c.condition = 'GOOD'"
          + " and not exists (select 1 from library_loan l where l.copy_id = c.id and l.returned_on is null)"
          + " and not exists (select 1 from library_reservation r where r.copy_id = c.id and r.status = 'READY')";

  private static final String TITLES =
      "select t.*, (select count(*) from library_copy c where c.title_id = t.id and c.condition <> 'WITHDRAWN') total,"
          + " (select count(*) from library_copy c where c.title_id = t.id and "
          + FREE
          + ") available,"
          + " (select count(*) from library_reservation r where r.title_id = t.id and r.status = 'WAITING') waiting"
          + " from library_title t";

  private static Title title(ResultSet rs, int i) throws SQLException {
    return new Title(
        rs.getObject("id", UUID.class),
        rs.getString("kind"),
        rs.getString("title"),
        rs.getString("authors"),
        rs.getString("isbn"),
        rs.getString("publisher"),
        rs.getObject("published_year", Integer.class),
        rs.getString("category"),
        rs.getString("language"),
        rs.getString("shelf"),
        rs.getString("resource_url"),
        rs.getInt("total"),
        rs.getInt("available"),
        rs.getInt("waiting"));
  }

  public List<Title> search(String q) {
    support.require("catalogue");
    holds.refresh();
    return find(q, 100);
  }

  List<Title> find(String q, int limit) {
    String term = q == null ? "" : q.trim();
    String like = LibrarySupport.like(term);
    return jdbc.sql(
            TITLES
                + " where ? or t.title ilike ? or coalesce(t.authors, '') ilike ? or coalesce(t.category, '') ilike ? or t.isbn = ?"
                + " or exists (select 1 from library_copy c where c.title_id = t.id and lower(c.accession_no) = lower(?))"
                + " order by lower(t.title) limit ?")
        .params(term.isEmpty(), like, like, like, term, term, limit)
        .query(CatalogueService::title)
        .list();
  }

  Title one(UUID id) {
    return jdbc.sql(TITLES + " where t.id = ?")
        .param(id)
        .query(CatalogueService::title)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Title"));
  }

  public Detail detail(UUID id) {
    support.require("catalogue");
    holds.refresh();
    return load(id);
  }

  private Detail load(UUID id) {
    Title t = one(id);
    List<Copy> copies =
        jdbc.sql(
                "select c.*, l.due_on, coalesce(st.name, sf.name) borrower,"
                    + " exists (select 1 from library_reservation r where r.copy_id = c.id and r.status = 'READY') held"
                    + " from library_copy c left join library_loan l on l.copy_id = c.id and l.returned_on is null"
                    + " left join student st on st.id = l.student_id left join staff sf on sf.id = l.staff_id"
                    + " where c.title_id = ? order by c.accession_no")
            .param(id)
            .query((rs, i) -> {
              String condition = rs.getString("condition");
              LocalDate due = rs.getObject("due_on", LocalDate.class);
              String state =
                  due != null
                      ? "OUT"
                      : !"GOOD".equals(condition)
                          ? condition
                          : rs.getBoolean("held") ? "HELD" : "AVAILABLE";
              return new Copy(
                  rs.getObject("id", UUID.class),
                  rs.getString("accession_no"),
                  condition,
                  rs.getObject("price_paise", Long.class),
                  state,
                  rs.getString("borrower"),
                  due);
            })
            .list();
    List<Hold> waiting =
        jdbc.sql(
                "select r.id, coalesce(st.name, sf.name), r.status, r.ready_until from library_reservation r"
                    + " left join student st on st.id = r.student_id left join staff sf on sf.id = r.staff_id"
                    + " where r.title_id = ? and r.status in ('WAITING', 'READY') order by r.placed_at")
            .param(id)
            .query((rs, i) ->
                new Hold(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getObject(4, LocalDate.class)))
            .list();
    return new Detail(t, copies, waiting);
  }

  private record Clean(
      String kind,
      String title,
      String authors,
      String isbn,
      String publisher,
      Integer year,
      String category,
      String language,
      String shelf,
      String url) {}

  private Clean clean(TitleInput in) {
    String kind =
        oneOf(in.kind() == null || in.kind().isBlank() ? "BOOK" : in.kind(), KINDS, "kind");
    String url = opt(in.resourceUrl(), 500, "Link");
    if ("ONLINE".equals(kind)) {
      support.require("e_resources");
      if (url == null || !url.startsWith("https://")) {
        throw ApiException.badRequest(
            "invalid_value", "An online resource needs a link starting with https://.");
      }
    } else if (url != null) {
      throw ApiException.badRequest("invalid_value", "Only online resources carry a link.");
    }
    return new Clean(
        kind,
        req(in.title(), 250, "Title"),
        opt(in.authors(), 250, "Author"),
        opt(in.isbn(), 20, "ISBN"),
        opt(in.publisher(), 150, "Publisher"),
        in.publishedYear() == null ? null : range(in.publishedYear(), 1500, 2200, "Year"),
        opt(in.category(), 80, "Category"),
        opt(in.language(), 40, "Language"),
        opt(in.shelf(), 40, "Shelf"),
        url);
  }

  private UUID insert(Clean c) {
    return jdbc.sql(
            "insert into library_title (organization_id, kind, title, authors, isbn, publisher, published_year, category, language, shelf, resource_url)"
                + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
        .params(
            TenantContext.requireOrganizationId(),
            c.kind(),
            c.title(),
            c.authors(),
            c.isbn(),
            c.publisher(),
            c.year(),
            c.category(),
            c.language(),
            c.shelf(),
            c.url())
        .query(UUID.class)
        .single();
  }

  /** Adds copies, numbered LIB-00001 upwards. The caller holds the library lock. */
  private void addNumbered(UUID titleId, int count, Long pricePaise) {
    if (pricePaise != null) {
      LibrarySupport.money(pricePaise, 100_000_000L, "price");
    }
    long next =
        jdbc.sql(
                "select coalesce(max(substring(accession_no from '^LIB-([0-9]{1,12})$')::bigint), 0) from library_copy")
            .query(Long.class)
            .single();
    for (int i = 1; i <= count; i++) {
      jdbc.sql(
              "insert into library_copy (organization_id, title_id, accession_no, price_paise, added_on) values (?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              titleId,
              String.format("LIB-%05d", next + i),
              pricePaise,
              LibrarySupport.today())
          .update();
    }
  }

  public Detail create(TitleInput in) {
    support.require("catalogue");
    Clean c = clean(in);
    int copies =
        "ONLINE".equals(c.kind())
            ? 0
            : range(in.copies() == null ? 1 : in.copies(), 0, 200, "Copies");
    UUID id =
        tx.execute(t -> {
          support.lock();
          UUID out = insert(c);
          addNumbered(out, copies, in.pricePaise());
          audit.record(
              "library.title_added",
              "library_title",
              out.toString(),
              null,
              Map.of("copies", copies));
          return out;
        });
    return load(id);
  }

  public Detail update(UUID id, TitleInput in) {
    support.require("catalogue");
    Title before = one(id);
    Clean c = clean(in);
    if ("ONLINE".equals(c.kind()) && before.copies() > 0) {
      throw ApiException.conflict("has_copies", "A title with copies cannot become online only.");
    }
    jdbc.sql(
            "update library_title set kind = ?, title = ?, authors = ?, isbn = ?, publisher = ?, published_year = ?, category = ?, language = ?, shelf = ?, resource_url = ? where id = ?")
        .params(
            c.kind(),
            c.title(),
            c.authors(),
            c.isbn(),
            c.publisher(),
            c.year(),
            c.category(),
            c.language(),
            c.shelf(),
            c.url(),
            id)
        .update();
    audit.record("library.title_changed", "library_title", id.toString(), null, null);
    return load(id);
  }

  /** Only a title that has never been lent can be removed; withdraw copies otherwise. */
  public void delete(UUID id) {
    support.require("catalogue");
    one(id);
    long loans =
        jdbc.sql(
                "select count(*) from library_loan l join library_copy c on c.id = l.copy_id where c.title_id = ?")
            .param(id)
            .query(Long.class)
            .single();
    if (loans > 0) {
      throw ApiException.conflict(
          "has_history", "This title has lending history. Mark its copies as withdrawn instead.");
    }
    jdbc.sql("delete from library_title where id = ?").param(id).update();
    audit.record("library.title_deleted", "library_title", id.toString(), null, null);
  }

  public Detail addCopies(UUID id, Integer count, Long pricePaise) {
    support.require("catalogue");
    if ("ONLINE".equals(one(id).kind())) {
      throw ApiException.conflict("online", "Online resources have no copies.");
    }
    int n = range(count, 1, 200, "Copies");
    tx.executeWithoutResult(t -> {
      support.lock();
      addNumbered(id, n, pricePaise);
      holds.promote(id);
      audit.record(
          "library.copies_added", "library_title", id.toString(), null, Map.of("copies", n));
    });
    return load(id);
  }

  public Detail setCondition(UUID copyId, String condition) {
    support.require("catalogue");
    String c = oneOf(condition, CONDITIONS, "condition");
    UUID title =
        tx.execute(t -> {
          support.lock();
          UUID out =
              jdbc.sql("select title_id from library_copy where id = ?")
                  .param(copyId)
                  .query(UUID.class)
                  .optional()
                  .orElseThrow(() -> ApiException.notFound("Copy"));
          if (jdbc.sql(
                      "select count(*) from library_loan where copy_id = ? and returned_on is null")
                  .param(copyId)
                  .query(Long.class)
                  .single()
              > 0) {
            throw ApiException.conflict(
                "on_loan", "This copy is out. Take it back, or record it as lost.");
          }
          jdbc.sql("update library_copy set condition = ? where id = ?").params(c, copyId).update();
          if (!"GOOD".equals(c)) {
            // Whoever was promised this copy goes back to the front of the queue.
            jdbc.sql(
                    "update library_reservation set status = 'WAITING', copy_id = null, ready_until = null where copy_id = ? and status = 'READY'")
                .param(copyId)
                .update();
          }
          holds.promote(out);
          audit.record(
              "library.copy_condition",
              "library_copy",
              copyId.toString(),
              null,
              Map.of("condition", c));
          return out;
        });
    return load(title);
  }

  /** Adds many titles at once, for example from a spreadsheet. A bad row is reported, not fatal. */
  public Imported importRows(List<TitleInput> rows) {
    support.require("catalogue");
    if (rows == null || rows.isEmpty() || rows.size() > 500) {
      throw ApiException.badRequest("invalid_value", "Import from 1 to 500 rows at a time.");
    }
    int titles = 0;
    int copies = 0;
    List<String> errors = new ArrayList<>();
    int n = 0;
    for (TitleInput row : rows) {
      n++;
      try {
        Detail d = create(row);
        titles++;
        copies += d.copies().size();
      } catch (ApiException e) {
        errors.add("Row " + n + ": " + e.getMessage());
      }
    }
    return new Imported(titles, copies, errors);
  }
}
