package com.shikshablox.modules.fees;

import com.shikshablox.modules.comms.BroadcastService;
import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Dues and defaulters, reminders to families, the day book and the accounting export. */
@Service
public class FeeReportService {

  static final String TEMPLATE = "fee_reminder";
  static final String DEFAULT_BODY =
      "Dear {{name}}, {{title}}. Please pay at the school office or see the parent portal. {{link}}";
  static final int REMIND_EVERY_DAYS = 3;

  public record Summary(
      String year,
      long billedPaise,
      long concessionPaise,
      long collectedPaise,
      long outstandingPaise,
      long overduePaise,
      long collectedTodayPaise) {}

  public record DueRow(
      UUID studentId,
      String name,
      String admissionNo,
      String classLabel,
      long duePaise,
      long overduePaise,
      LocalDate oldestDue,
      long daysOverdue,
      String guardianPhone,
      LocalDate lastReminded) {}

  public record ReminderResult(int sent, List<String> skipped) {}

  public record DayRow(
      UUID id,
      String receiptNo,
      LocalDate paidOn,
      String studentName,
      String admissionNo,
      String classLabel,
      String mode,
      String reference,
      long amountPaise,
      String status,
      String collectedBy) {}

  public record Total(String name, long amountPaise) {}

  public record DayBook(
      LocalDate from,
      LocalDate to,
      long collectedPaise,
      long refundedPaise,
      long netPaise,
      List<Total> byMode,
      List<Total> byHead,
      List<DayRow> receipts) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final FeeSupport support;
  private final BroadcastService broadcasts;

  FeeReportService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      FeeSupport support,
      @Lazy BroadcastService broadcasts) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.support = support;
    this.broadcasts = broadcasts;
  }

  public Summary summary() {
    support.requireModule();
    LocalDate today = FeeSupport.today();
    long collectedToday =
        jdbc.sql(
                "select coalesce(sum(amount_paise), 0) from fee_payment where paid_on = ? and status = 'VALID'")
            .param(today)
            .query(Long.class)
            .single();
    return jdbc.sql(
            "select coalesce(sum(amount_paise), 0), coalesce(sum(concession_paise), 0), coalesce(sum(paid_paise), 0),"
                + " coalesce(sum(amount_paise - concession_paise - paid_paise), 0),"
                + " coalesce(sum(amount_paise - concession_paise - paid_paise) filter (where due_date < ?), 0)"
                + " from fee_charge where not cancelled and academic_year = ?")
        .params(today, support.year())
        .query((rs, i) ->
            new Summary(
                support.year(),
                rs.getLong(1),
                rs.getLong(2),
                rs.getLong(3),
                rs.getLong(4),
                rs.getLong(5),
                collectedToday))
        .single();
  }

  /** Students with unpaid fees (all years), the longest overdue first. */
  public List<DueRow> dues(String grade, boolean overdueOnly) {
    support.requireModule();
    LocalDate today = FeeSupport.today();
    String g = grade == null || grade.isBlank() ? null : grade;
    return jdbc.sql(
            "with d as (select student_id, sum(amount_paise - concession_paise - paid_paise) due,"
                + "  coalesce(sum(amount_paise - concession_paise - paid_paise) filter (where due_date < ?), 0) overdue,"
                + "  min(due_date) filter (where amount_paise - concession_paise - paid_paise > 0) oldest"
                + "  from fee_charge where not cancelled group by student_id)"
                + " select st.id, st.name, st.admission_no, c.grade || ' ' || c.section class_label, d.due, d.overdue, d.oldest,"
                + "  (select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id and g.phone is not null order by sg.is_primary desc limit 1) phone,"
                + "  (select max(sent_at) from fee_reminder r where r.student_id = st.id)::date reminded"
                + " from d join student st on st.id = d.student_id"
                + " left join student_enrolment e on e.student_id = st.id and e.academic_year = ?"
                + " left join class_section c on c.id = e.class_section_id"
                + " where d.due > 0 and (not ? or d.overdue > 0) and (?::text is null or c.grade = ?)"
                + " order by d.oldest, st.name limit 2000")
        .params(today, support.year(), overdueOnly, g, g)
        .query((rs, i) -> {
          LocalDate oldest = rs.getObject("oldest", LocalDate.class);
          return new DueRow(
              rs.getObject("id", UUID.class),
              rs.getString("name"),
              rs.getString("admission_no"),
              rs.getString("class_label"),
              rs.getLong("due"),
              rs.getLong("overdue"),
              oldest,
              oldest != null && oldest.isBefore(today) ? ChronoUnit.DAYS.between(oldest, today) : 0,
              rs.getString("phone"),
              rs.getObject("reminded", LocalDate.class));
        })
        .list();
  }

  /**
   * Sends a fee reminder to the families of the chosen students who have overdue fees, through the
   * communication hub (its consent, quiet hours, cap and wallet apply). At most one reminder per
   * student every few days.
   */
  public ReminderResult remind(List<UUID> studentIds) {
    support.require("dues_reminders");
    if (studentIds == null || studentIds.isEmpty() || studentIds.size() > 500) {
      throw ApiException.badRequest("invalid_students", "Choose between 1 and 500 students.");
    }
    Map<UUID, DueRow> rows = new LinkedHashMap<>();
    dues(null, true).forEach(r -> rows.put(r.studentId(), r));
    int sent = 0;
    List<String> skipped = new ArrayList<>();
    for (UUID id : new LinkedHashSet<>(studentIds)) {
      DueRow r = rows.get(id);
      if (r == null) {
        skipped.add(support.pupil(id).name() + ": nothing overdue");
        continue;
      }
      if (r.lastReminded() != null
          && r.lastReminded().isAfter(FeeSupport.today().minusDays(REMIND_EVERY_DAYS))) {
        skipped.add(r.name() + ": reminded recently");
        continue;
      }
      List<String> phones =
          jdbc.sql(
                  "select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = ?")
              .param(id)
              .query(String.class)
              .list();
      String title =
          FeeMath.rupees(r.overduePaise())
              + " in school fees is overdue for "
              + r.name()
              + (r.classLabel() == null ? "" : " (" + r.classLabel() + ")");
      BroadcastService.AlertResult result =
          tx.execute(t -> {
            BroadcastService.AlertResult a =
                broadcasts.alert(
                    title,
                    "Please pay at the school office or from the parent portal on the school website.",
                    TEMPLATE,
                    DEFAULT_BODY,
                    phones);
            if (a.broadcastId() != null) {
              jdbc.sql(
                      "insert into fee_reminder (organization_id, student_id, amount_paise) values (?, ?, ?)")
                  .params(TenantContext.requireOrganizationId(), id, r.overduePaise())
                  .update();
            }
            return a;
          });
      if (result.broadcastId() != null) {
        sent++;
      } else {
        skipped.add(r.name() + ": " + result.skippedReason());
      }
    }
    audit.record(
        "fees.reminders_sent",
        "fee_reminder",
        null,
        null,
        Map.of("sent", sent, "skipped", skipped.size()));
    return new ReminderResult(sent, skipped);
  }

  private static LocalDate[] range(LocalDate from, LocalDate to) {
    LocalDate end = to == null ? FeeSupport.today() : to;
    LocalDate start = from == null ? end : from;
    if (start.isAfter(end) || start.isBefore(end.minusDays(400))) {
      throw ApiException.badRequest("invalid_range", "Choose a period of up to about a year.");
    }
    return new LocalDate[] {start, end};
  }

  public DayBook dayBook(LocalDate from, LocalDate to) {
    support.requireModule();
    LocalDate[] r = range(from, to);
    List<DayRow> rows =
        jdbc.sql(
                "select p.id, p.receipt_no, p.paid_on, st.name, st.admission_no, c.grade || ' ' || c.section, p.mode, p.reference,"
                    + " p.amount_paise, p.status, u.display_name from fee_payment p join student st on st.id = p.student_id"
                    + " left join student_enrolment e on e.student_id = st.id and e.academic_year = p.academic_year"
                    + " left join class_section c on c.id = e.class_section_id left join app_user u on u.id = p.collected_by"
                    + " where p.paid_on between ? and ? order by p.paid_on, p.receipt_no limit 5000")
            .params(r[0], r[1])
            .query((rs, i) ->
                new DayRow(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getObject(3, LocalDate.class),
                    rs.getString(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getString(7),
                    rs.getString(8),
                    rs.getLong(9),
                    rs.getString(10),
                    rs.getString(11)))
            .list();
    List<Total> byMode =
        jdbc.sql(
                "select mode, sum(amount_paise) from fee_payment where paid_on between ? and ? and status = 'VALID' group by mode order by mode")
            .params(r[0], r[1])
            .query((rs, i) -> new Total(rs.getString(1), rs.getLong(2)))
            .list();
    List<Total> byHead =
        jdbc.sql(
                "select h.name, sum(a.amount_paise) from fee_payment p join fee_allocation a on a.payment_id = p.id"
                    + " join fee_charge c on c.id = a.charge_id join fee_head h on h.id = c.head_id"
                    + " where p.paid_on between ? and ? and p.status = 'VALID' group by h.name order by h.name")
            .params(r[0], r[1])
            .query((rs, i) -> new Total(rs.getString(1), rs.getLong(2)))
            .list();
    long collected = byMode.stream().mapToLong(Total::amountPaise).sum();
    long refunded =
        jdbc.sql(
                "select coalesce(sum(amount_paise), 0) from fee_refund where status = 'PAID' and paid_on between ? and ?")
            .params(r[0], r[1])
            .query(Long.class)
            .single();
    return new DayBook(r[0], r[1], collected, refunded, collected - refunded, byMode, byHead, rows);
  }

  /**
   * One row per receipt and fee head, plus one per refund paid, in plain columns that Tally, Zoho
   * Books or a spreadsheet can import after mapping.
   */
  public String accountingCsv(LocalDate from, LocalDate to) {
    support.require("accounting_export");
    LocalDate[] r = range(from, to);
    StringBuilder out =
        new StringBuilder(
            "Date,Voucher type,Voucher no,Admission no,Student,Ledger,Amount,Mode,Reference,Narration\n");
    jdbc.sql(
            "select p.paid_on, p.receipt_no, st.admission_no, st.name, h.name, sum(a.amount_paise), p.mode, p.reference"
                + " from fee_payment p join student st on st.id = p.student_id join fee_allocation a on a.payment_id = p.id"
                + " join fee_charge c on c.id = a.charge_id join fee_head h on h.id = c.head_id"
                + " where p.paid_on between ? and ? and p.status = 'VALID'"
                + " group by p.paid_on, p.receipt_no, st.admission_no, st.name, h.name, p.mode, p.reference"
                + " order by p.paid_on, p.receipt_no, h.name")
        .params(r[0], r[1])
        .query((rs, i) -> {
          row(
              out,
              rs.getObject(1, LocalDate.class),
              "Receipt",
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              rs.getString(5),
              rs.getLong(6),
              rs.getString(7),
              rs.getString(8),
              "School fees");
          return null;
        })
        .list();
    jdbc.sql(
            "select f.paid_on, f.credit_note_no, st.admission_no, st.name, f.amount_paise, f.mode, f.reference, p.receipt_no"
                + " from fee_refund f join fee_payment p on p.id = f.payment_id join student st on st.id = p.student_id"
                + " where f.status = 'PAID' and f.paid_on between ? and ? order by f.paid_on, f.credit_note_no")
        .params(r[0], r[1])
        .query((rs, i) -> {
          row(
              out,
              rs.getObject(1, LocalDate.class),
              "Payment",
              rs.getString(2),
              rs.getString(3),
              rs.getString(4),
              "Fee refund",
              rs.getLong(5),
              rs.getString(6),
              rs.getString(7),
              "Refund of receipt " + rs.getString(8));
          return null;
        })
        .list();
    audit.record(
        "fees.exported",
        "fee_payment",
        null,
        null,
        Map.of("from", r[0].toString(), "to", r[1].toString()));
    return out.toString();
  }

  private static void row(
      StringBuilder out,
      LocalDate date,
      String type,
      String voucher,
      String admission,
      String student,
      String ledger,
      long paise,
      String mode,
      String reference,
      String narration) {
    out.append(
            String.join(
                ",",
                date.toString(),
                type,
                cell(voucher),
                cell(admission),
                cell(student),
                cell(ledger),
                FeeMath.plain(paise),
                mode,
                cell(reference),
                cell(narration)))
        .append('\n');
  }

  static String cell(String v) {
    if (v == null) {
      return "";
    }
    // A leading formula character would run in a spreadsheet; line breaks must stay inside quotes.
    String t = !v.isEmpty() && "=+-@".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
    boolean quote = t.chars().anyMatch(ch -> ",\"\r\n".indexOf(ch) >= 0);
    return quote ? "\"" + t.replace("\"", "\"\"") + "\"" : t;
  }
}
