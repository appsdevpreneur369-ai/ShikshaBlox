package com.shikshablox.modules.library;

import static com.shikshablox.modules.library.LibrarySupport.money;
import static com.shikshablox.modules.library.LibrarySupport.oneOf;
import static com.shikshablox.modules.library.LibrarySupport.opt;
import static com.shikshablox.modules.library.LibrarySupport.range;
import static com.shikshablox.modules.library.LibrarySupport.req;

import com.shikshablox.modules.comms.BroadcastService;
import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Lending, returns, renewals, reservations, fines and overdue reminders. */
@Service
public class CirculationService {

  static final String TEMPLATE = "library_overdue";
  static final String DEFAULT_BODY = "Dear {{name}}, {{title}}. {{details}} {{link}}";

  public record Settings(
      Integer studentLimit,
      Integer staffLimit,
      Integer studentDays,
      Integer staffDays,
      Integer renewals,
      Long finePerDayPaise,
      Long fineCapPaise,
      Integer holdDays) {}

  public record Overview(
      Settings settings,
      long titles,
      long copies,
      long out,
      long overdue,
      long waiting,
      long finesDuePaise,
      boolean fees,
      boolean messaging) {}

  /** A loan; for one still open, the fine is what would be due if it came back today. */
  public record Loan(
      UUID id,
      UUID titleId,
      String title,
      String accessionNo,
      String borrowerType,
      UUID borrowerId,
      String borrower,
      LocalDate issuedOn,
      LocalDate dueOn,
      LocalDate returnedOn,
      int renewals,
      int daysLate,
      long finePaise,
      String fineStatus,
      String fineNote) {}

  public record Reservation(
      UUID id,
      UUID titleId,
      String title,
      String status,
      LocalDate readyUntil,
      String accessionNo) {}

  public record Person(String type, UUID id, String name, String group) {}

  public record Account(
      Person person,
      int limit,
      String blocked,
      List<Loan> loans,
      List<Loan> fines,
      List<Reservation> reservations) {}

  public record Returned(Loan loan, String heldFor) {}

  public record Reminded(int sent, int skipped, String reason) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final LibrarySupport support;
  private final Holds holds;
  private final FeeService fees;
  private final BroadcastService broadcasts;

  CirculationService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      LibrarySupport support,
      Holds holds,
      @Lazy FeeService fees,
      @Lazy BroadcastService broadcasts) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.holds = holds;
    this.fees = fees;
    this.broadcasts = broadcasts;
  }

  // ------------------------------------------------------------------ reading

  private Settings view() {
    LibrarySupport.Settings s = support.settings();
    return new Settings(
        s.studentLimit(),
        s.staffLimit(),
        s.studentDays(),
        s.staffDays(),
        s.renewals(),
        s.finePerDayPaise(),
        s.fineCapPaise(),
        s.holdDays());
  }

  private long count(String sql, Object... params) {
    return jdbc.sql(sql).params(params).query(Long.class).single();
  }

  public Overview overview() {
    support.require("catalogue");
    holds.refresh();
    return new Overview(
        view(),
        count("select count(*) from library_title"),
        count("select count(*) from library_copy where condition <> 'WITHDRAWN'"),
        count("select count(*) from library_loan where returned_on is null"),
        count(
            "select count(*) from library_loan where returned_on is null and due_on < ?",
            LibrarySupport.today()),
        count("select count(*) from library_reservation where status = 'WAITING'"),
        count("select coalesce(sum(fine_paise), 0) from library_loan where fine_status = 'DUE'"),
        support.hasModule("FEES"),
        support.hasModule("COMMS"));
  }

  public Overview saveSettings(Settings in) {
    support.require("circulation");
    long rate = money(in.finePerDayPaise(), 100_000, "fine per day");
    if (rate > 0) {
      support.require("library_fines");
    }
    Object[] values = {
      range(in.studentLimit(), 1, 20, "Books for a student"),
      range(in.staffLimit(), 1, 50, "Books for staff"),
      range(in.studentDays(), 1, 180, "Days for a student"),
      range(in.staffDays(), 1, 365, "Days for staff"),
      range(in.renewals(), 0, 5, "Renewals"),
      rate,
      money(in.fineCapPaise(), 10_000_000, "highest fine"),
      range(in.holdDays(), 1, 30, "Days a book is held")
    };
    tx.executeWithoutResult(t -> {
      support.lock();
      jdbc.sql(
              "update library_settings set student_limit = ?, staff_limit = ?, student_days = ?, staff_days = ?, renewals = ?,"
                  + " fine_per_day_paise = ?, fine_cap_paise = ?, hold_days = ?")
          .params(values)
          .update();
      audit.record("library.settings_saved", "library_settings", "settings", null, null);
    });
    return overview();
  }

  private static final String LOANS =
      "select l.*, c.accession_no, c.title_id, t.title, coalesce(st.name, sf.name) borrower from library_loan l"
          + " join library_copy c on c.id = l.copy_id join library_title t on t.id = c.title_id"
          + " left join student st on st.id = l.student_id left join staff sf on sf.id = l.staff_id";

  private Loan loan(ResultSet rs, int i) throws SQLException {
    LibrarySupport.Settings s = support.settings();
    LocalDate due = rs.getObject("due_on", LocalDate.class);
    LocalDate returned = rs.getObject("returned_on", LocalDate.class);
    LocalDate upto = returned == null ? LibrarySupport.today() : returned;
    UUID student = rs.getObject("student_id", UUID.class);
    return new Loan(
        rs.getObject("id", UUID.class),
        rs.getObject("title_id", UUID.class),
        rs.getString("title"),
        rs.getString("accession_no"),
        student == null ? "STAFF" : "STUDENT",
        student == null ? rs.getObject("staff_id", UUID.class) : student,
        rs.getString("borrower"),
        rs.getObject("issued_on", LocalDate.class),
        due,
        returned,
        rs.getInt("renewals"),
        LibraryRules.daysLate(due, upto),
        returned == null
            ? LibraryRules.fine(due, upto, s.finePerDayPaise(), s.fineCapPaise())
            : rs.getLong("fine_paise"),
        rs.getString("fine_status"),
        rs.getString("fine_note"));
  }

  private Loan one(UUID id) {
    return jdbc.sql(LOANS + " where l.id = ?")
        .param(id)
        .query(this::loan)
        .optional()
        .orElseThrow(() -> ApiException.notFound("Loan"));
  }

  /** Books out, overdue books, or fines still to be collected. */
  public List<Loan> loans(String filter) {
    support.require("circulation");
    String f =
        oneOf(
            filter == null || filter.isBlank() ? "OUT" : filter,
            Set.of("OUT", "OVERDUE", "FINES"),
            "list");
    String where =
        switch (f) {
          case "FINES" -> " where l.fine_status = 'DUE' order by l.returned_on desc";
          case "OVERDUE" ->
              " where l.returned_on is null and l.due_on < '"
                  + LibrarySupport.today()
                  + "' order by l.due_on";
          default -> " where l.returned_on is null order by l.due_on";
        };
    return jdbc.sql(LOANS + where + " limit 500").query(this::loan).list();
  }

  public List<Person> borrowers(String q) {
    support.require("circulation");
    String term = q == null ? "" : q.trim();
    if (term.length() < 2) {
      return List.of();
    }
    String like = LibrarySupport.like(term);
    List<Person> byCard =
        jdbc.sql(
                "select case when k.student_id is null then 'STAFF' else 'STUDENT' end, coalesce(k.student_id, k.staff_id),"
                    + " coalesce(st.name, sf.name), 'ID card ' || k.serial from idcard_card k left join student st on st.id = k.student_id"
                    + " left join staff sf on sf.id = k.staff_id where k.status = 'ACTIVE' and (k.serial = upper(?) or k.rfid = upper(?)"
                    + " or position('/ID/' || k.code in upper(?)) > 0 or k.code = upper(?))")
            .params(term, term, term, term)
            .query((rs, i) ->
                new Person(
                    rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)))
            .list();
    if (!byCard.isEmpty()) {
      return byCard;
    }
    return jdbc.sql(
            "select * from (select 'STUDENT' type, st.id, st.name, coalesce(c.grade || ' ' || c.section, st.admission_no) grp from student st"
                + " left join sis_settings y on y.organization_id = st.organization_id"
                + " left join student_enrolment e on e.student_id = st.id and e.academic_year = y.current_year"
                + " left join class_section c on c.id = e.class_section_id"
                + " where st.status = 'ENROLLED' and (st.name ilike ? or st.admission_no ilike ?)"
                + " union all select 'STAFF', s.id, s.name, coalesce(s.designation, 'Staff') from staff s"
                + " where s.status = 'ACTIVE' and (s.name ilike ? or s.employee_code ilike ?)) p order by name limit 20")
        .params(like, like, like, like)
        .query((rs, i) ->
            new Person(
                rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)))
        .list();
  }

  private static final String RESERVATIONS =
      "select r.id, r.title_id, t.title, r.status, r.ready_until, c.accession_no from library_reservation r"
          + " join library_title t on t.id = r.title_id left join library_copy c on c.id = r.copy_id";

  List<Reservation> reservations(LibrarySupport.Borrower b) {
    return jdbc.sql(
            RESERVATIONS
                + " where r."
                + b.column()
                + " = ? and r.status in ('WAITING', 'READY') order by r.placed_at")
        .param(b.id())
        .query((rs, i) ->
            new Reservation(
                rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class),
                rs.getString(3),
                rs.getString(4),
                rs.getObject(5, LocalDate.class),
                rs.getString(6)))
        .list();
  }

  Account account(LibrarySupport.Borrower b) {
    LibrarySupport.Settings s = support.settings();
    int limit = b.student() ? s.studentLimit() : s.staffLimit();
    List<Loan> open =
        jdbc.sql(
                LOANS
                    + " where l."
                    + b.column()
                    + " = ? and l.returned_on is null order by l.due_on")
            .param(b.id())
            .query(this::loan)
            .list();
    List<Loan> due =
        jdbc.sql(
                LOANS
                    + " where l."
                    + b.column()
                    + " = ? and l.fine_status = 'DUE' order by l.returned_on")
            .param(b.id())
            .query(this::loan)
            .list();
    int overdue = (int) open.stream().filter(l -> l.daysLate() > 0).count();
    return new Account(
        new Person(b.type(), b.id(), b.name(), b.group()),
        limit,
        LibraryRules.borrowerRefusal(b.active(), open.size(), limit, overdue),
        open,
        due,
        reservations(b));
  }

  public Account account(String type, UUID id) {
    support.require("circulation");
    holds.refresh();
    return account(support.borrower(type, id));
  }

  // ------------------------------------------------------------------ lending

  private record CopyRow(UUID id, UUID titleId, String condition) {}

  private CopyRow copy(String accessionNo) {
    return jdbc.sql(
            "select id, title_id, condition from library_copy where lower(accession_no) = lower(?)")
        .param(req(accessionNo, 30, "Accession number"))
        .query((rs, i) ->
            new CopyRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)))
        .optional()
        .orElseThrow(
            () -> ApiException.badRequest("unknown_copy", "No copy has that accession number."));
  }

  private UUID openLoan(UUID copyId) {
    return jdbc.sql("select id from library_loan where copy_id = ? and returned_on is null")
        .param(copyId)
        .query(UUID.class)
        .optional()
        .orElse(null);
  }

  public Account issue(String accessionNo, String borrowerType, UUID borrowerId) {
    support.require("circulation");
    holds.refresh();
    LibrarySupport.Borrower b = support.borrower(borrowerType, borrowerId);
    tx.executeWithoutResult(t -> {
      support.lock();
      CopyRow copy = copy(accessionNo);
      if (openLoan(copy.id()) != null) {
        throw ApiException.conflict("on_loan", "This copy is already out.");
      }
      if (!"GOOD".equals(copy.condition())) {
        throw ApiException.conflict(
            "not_lendable",
            "This copy is marked " + copy.condition().toLowerCase(Locale.ROOT) + ".");
      }
      Account a = account(b);
      if (a.loans().stream().anyMatch(l -> l.titleId().equals(copy.titleId()))) {
        throw ApiException.conflict("already_has", "This person already has this book.");
      }
      if (a.blocked() != null) {
        throw ApiException.conflict("cannot_borrow", a.blocked());
      }
      long heldForOther =
          count(
              "select count(*) from library_reservation where copy_id = ? and status = 'READY' and "
                  + b.column()
                  + " is distinct from ?",
              copy.id(),
              b.id());
      if (heldForOther > 0) {
        throw ApiException.conflict("held", "This copy is being held for someone else.");
      }
      LibrarySupport.Settings s = support.settings();
      LocalDate today = LibrarySupport.today();
      jdbc.sql(
              "insert into library_loan (organization_id, copy_id, student_id, staff_id, issued_on, due_on, issued_by) values (?, ?, ?, ?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              copy.id(),
              b.student() ? b.id() : null,
              b.student() ? null : b.id(),
              today,
              today.plusDays(b.student() ? s.studentDays() : s.staffDays()),
              support.me())
          .update();
      jdbc.sql(
              "update library_reservation set status = 'FULFILLED', copy_id = null where title_id = ? and "
                  + b.column()
                  + " = ? and status in ('WAITING', 'READY')")
          .params(copy.titleId(), b.id())
          .update();
      holds.promote(copy.titleId());
      audit.record("library.issued", "library_copy", copy.id().toString(), null, null);
    });
    return account(b);
  }

  /** Takes a book back, works out any fine and says whether someone is waiting for it. */
  public Returned takeBack(String accessionNo, boolean damaged) {
    support.require("circulation");
    holds.refresh();
    record Done(UUID loan, UUID copy) {}
    Done done =
        tx.execute(t -> {
          support.lock();
          CopyRow copy = copy(accessionNo);
          UUID id = openLoan(copy.id());
          if (id == null) {
            throw ApiException.conflict("not_out", "This copy is not out with anyone.");
          }
          Loan l = one(id);
          long fine = support.has("library_fines") ? l.finePaise() : 0;
          jdbc.sql(
                  "update library_loan set returned_on = ?, returned_by = ?, fine_paise = ?, fine_status = ? where id = ?")
              .params(LibrarySupport.today(), support.me(), fine, fine > 0 ? "DUE" : "NONE", id)
              .update();
          if (damaged) {
            jdbc.sql("update library_copy set condition = 'DAMAGED' where id = ?")
                .param(copy.id())
                .update();
          }
          holds.promote(copy.titleId());
          audit.record("library.returned", "library_copy", copy.id().toString(), null, null);
          return new Done(id, copy.id());
        });
    String heldFor =
        jdbc.sql(
                "select coalesce(st.name, sf.name) from library_reservation r left join student st on st.id = r.student_id"
                    + " left join staff sf on sf.id = r.staff_id where r.copy_id = ? and r.status = 'READY'")
            .param(done.copy())
            .query(String.class)
            .optional()
            .orElse(null);
    return new Returned(one(done.loan()), heldFor);
  }

  public Loan renew(UUID loanId) {
    support.require("circulation");
    tx.executeWithoutResult(t -> {
      support.lock();
      Loan l = one(loanId);
      if (l.returnedOn() != null) {
        throw ApiException.conflict("not_out", "This book has been returned.");
      }
      LibrarySupport.Settings s = support.settings();
      LocalDate today = LibrarySupport.today();
      String refusal =
          LibraryRules.renewalRefusal(
              l.dueOn(),
              today,
              l.renewals(),
              s.renewals(),
              (int)
                  count(
                      "select count(*) from library_reservation where title_id = ? and status = 'WAITING'",
                      l.titleId()));
      if (refusal != null) {
        throw ApiException.conflict("cannot_renew", refusal);
      }
      LocalDate next =
          today.plusDays("STUDENT".equals(l.borrowerType()) ? s.studentDays() : s.staffDays());
      jdbc.sql(
              "update library_loan set due_on = greatest(due_on, ?), renewals = renewals + 1 where id = ?")
          .params(next, loanId)
          .update();
      audit.record("library.renewed", "library_loan", loanId.toString(), null, null);
    });
    return one(loanId);
  }

  /** The borrower lost the book: closes the loan, marks the copy and records the amount to pay. */
  public Loan lost(UUID loanId, Long amountPaise) {
    support.require("circulation");
    long amount = money(amountPaise == null ? 0L : amountPaise, 10_000_000, "amount");
    if (amount > 0) {
      support.require("library_fines");
    }
    tx.executeWithoutResult(t -> {
      support.lock();
      Loan l = one(loanId);
      int n =
          jdbc.sql(
                  "update library_loan set returned_on = ?, returned_by = ?, fine_paise = ?, fine_status = ?, fine_note = 'Book lost' where id = ? and returned_on is null")
              .params(
                  LibrarySupport.today(), support.me(), amount, amount > 0 ? "DUE" : "NONE", loanId)
              .update();
      if (n == 0) {
        throw ApiException.conflict("not_out", "This book has been returned.");
      }
      jdbc.sql(
              "update library_copy set condition = 'LOST' where id = (select copy_id from library_loan where id = ?)")
          .param(loanId)
          .update();
      holds.promote(l.titleId());
      audit.record(
          "library.lost", "library_loan", loanId.toString(), null, Map.of("paise", amount));
    });
    return one(loanId);
  }

  // ------------------------------------------------------------------ fines

  private void settle(UUID loanId, String status, String note) {
    int n =
        jdbc.sql(
                "update library_loan set fine_status = ?, fine_note = coalesce(?, fine_note) where id = ? and fine_status = 'DUE'")
            .params(status, note, loanId)
            .update();
    if (n == 0) {
      throw ApiException.conflict("not_due", "No fine is waiting on this loan.");
    }
    audit.record(
        "library.fine_" + status.toLowerCase(Locale.ROOT),
        "library_loan",
        loanId.toString(),
        null,
        null);
  }

  /** The fine was paid at the library, or is forgiven with a reason. */
  public Loan fine(UUID loanId, String action, String note) {
    support.require("library_fines");
    String status = oneOf(action, Set.of("PAID", "WAIVED"), "action");
    String why = "WAIVED".equals(status) ? req(note, 300, "Reason") : opt(note, 300, "Note");
    tx.executeWithoutResult(t -> settle(loanId, status, why));
    return one(loanId);
  }

  public List<FeeService.Head> feeHeads() {
    support.require("library_fines");
    return support.hasModule("FEES")
        ? fees.overview().heads().stream().filter(FeeService.Head::active).toList()
        : List.of();
  }

  /** Moves a student's fine to their fee account. */
  public Loan bill(UUID loanId, UUID headId) {
    support.require("library_fines");
    if (!support.hasModule("FEES")) {
      throw ApiException.conflict("no_fees", "The fees module is not part of your plan.");
    }
    if (headId == null) {
      throw ApiException.badRequest("missing_field", "Choose the fee head.");
    }
    tx.executeWithoutResult(t -> {
      Loan l = one(loanId);
      if (!"STUDENT".equals(l.borrowerType())) {
        throw ApiException.conflict("not_student", "Only students have a fee account.");
      }
      settle(loanId, "BILLED", "Added to fees");
      String label = "Library: " + l.title() + " (" + l.accessionNo() + ")";
      fees.addCharge(
          l.borrowerId(),
          new FeeService.AdhocInput(
              null,
              headId,
              label.length() > 120 ? label.substring(0, 120) : label,
              l.finePaise(),
              LibrarySupport.today().plusDays(7)));
    });
    return one(loanId);
  }

  // ------------------------------------------------------------------ reservations

  void place(UUID titleId, LibrarySupport.Borrower b) {
    support.require("reservations");
    holds.refresh();
    tx.executeWithoutResult(t -> {
      support.lock();
      String kind =
          jdbc.sql("select kind from library_title where id = ?")
              .param(titleId)
              .query(String.class)
              .optional()
              .orElseThrow(() -> ApiException.notFound("Title"));
      if ("ONLINE".equals(kind)) {
        throw ApiException.conflict("online", "This is an online resource; open its link.");
      }
      if (count(
              "select count(*) from library_copy where title_id = ? and condition = 'GOOD'",
              titleId)
          == 0) {
        throw ApiException.conflict("no_copies", "There is no copy that can be lent.");
      }
      Account a = account(b);
      if (!b.active()) {
        throw ApiException.conflict("cannot_borrow", "This person is no longer on the rolls.");
      }
      if (a.loans().stream().anyMatch(l -> l.titleId().equals(titleId))) {
        throw ApiException.conflict("already_has", "This book is already with them.");
      }
      if (a.reservations().stream().anyMatch(r -> r.titleId().equals(titleId))) {
        throw ApiException.conflict("already_reserved", "This book is already reserved.");
      }
      if (a.reservations().size() >= a.limit()) {
        throw ApiException.conflict(
            "limit", "No more than " + a.limit() + " reservations at a time.");
      }
      jdbc.sql(
              "insert into library_reservation (organization_id, title_id, student_id, staff_id) values (?, ?, ?, ?)")
          .params(
              TenantContext.requireOrganizationId(),
              titleId,
              b.student() ? b.id() : null,
              b.student() ? null : b.id())
          .update();
      holds.promote(titleId);
      audit.record("library.reserved", "library_title", titleId.toString(), null, null);
    });
  }

  public Account reserve(UUID titleId, String borrowerType, UUID borrowerId) {
    support.require("reservations");
    LibrarySupport.Borrower b = support.borrower(borrowerType, borrowerId);
    place(titleId, b);
    return account(b);
  }

  /** Cancels a reservation; with an owner, only that person's. */
  void drop(UUID reservationId, LibrarySupport.Borrower owner) {
    support.require("reservations");
    tx.executeWithoutResult(t -> {
      support.lock();
      String mine = owner == null ? "" : " and " + owner.column() + " = ?";
      var sql =
          jdbc.sql(
              "update library_reservation set status = 'CANCELLED', copy_id = null where id = ? and status in ('WAITING', 'READY')"
                  + mine
                  + " returning title_id");
      sql = owner == null ? sql.param(reservationId) : sql.params(reservationId, owner.id());
      UUID title =
          sql.query(UUID.class).optional().orElseThrow(() -> ApiException.notFound("Reservation"));
      holds.promote(title);
      audit.record(
          "library.reservation_cancelled",
          "library_reservation",
          reservationId.toString(),
          null,
          null);
    });
  }

  public void cancel(UUID reservationId) {
    drop(reservationId, null);
  }

  // ------------------------------------------------------------------ reminders

  /** One reminder a day to the guardians of each student with overdue books. */
  public Reminded remind() {
    support.require("circulation");
    if (!support.hasModule("COMMS")) {
      return new Reminded(0, 0, "Messaging is not part of your plan.");
    }
    LocalDate today = LibrarySupport.today();
    record Late(UUID student, String name, long books) {}
    List<Late> late =
        jdbc.sql(
                "select st.id, st.name, count(*) from library_loan l join student st on st.id = l.student_id"
                    + " where l.returned_on is null and l.due_on < ? and coalesce(l.reminded_on < ?, true) group by st.id, st.name")
            .params(today, today)
            .query((rs, i) -> new Late(rs.getObject(1, UUID.class), rs.getString(2), rs.getLong(3)))
            .list();
    int sent = 0;
    int skipped = 0;
    String reason = null;
    for (Late l : late) {
      List<String> phones =
          jdbc.sql(
                  "select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = ? and g.phone is not null")
              .param(l.student())
              .query(String.class)
              .list();
      BroadcastService.AlertResult r =
          tx.execute(t -> {
            BroadcastService.AlertResult result =
                broadcasts.alert(
                    "Library books overdue for " + l.name(),
                    l.books() + " book(s) are past the return date. Please send them to school.",
                    TEMPLATE,
                    DEFAULT_BODY,
                    phones);
            if (result.broadcastId() != null) {
              jdbc.sql(
                      "update library_loan set reminded_on = ? where student_id = ? and returned_on is null and due_on < ?")
                  .params(today, l.student(), today)
                  .update();
            }
            return result;
          });
      if (r.broadcastId() != null) {
        sent++;
      } else {
        skipped++;
        reason = r.skippedReason();
      }
    }
    audit.record(
        "library.reminders_sent", "library_loan", today.toString(), null, Map.of("sent", sent));
    return new Reminded(sent, skipped, reason);
  }
}
