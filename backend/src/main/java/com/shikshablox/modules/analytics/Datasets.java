package com.shikshablox.modules.analytics;

import com.shikshablox.platform.shared.Inputs;
import java.util.List;

/**
 * What the report builder may read. Columns and joins are fixed here: a person choosing columns and
 * filters never supplies any SQL of their own.
 */
final class Datasets {

  /** How a column is shown: text, a number, a date or an amount in paise. */
  record Column(String key, String label, String type, String sql) {}

  /**
   * @param module the module that must be in the plan
   * @param permission what the person needs besides {@code analytics:view}, or null
   * @param dateSql the column a date range filters, or null
   * @param byClass whether the rows can be limited to one class
   */
  record Dataset(
      String key,
      String label,
      String module,
      String permission,
      String from,
      String where,
      String dateSql,
      boolean byClass,
      List<Column> columns,
      String order) {}

  private static final String STUDENT = " student st" + Inputs.CURRENT_CLASS;

  private static Column text(String key, String label, String sql) {
    return new Column(key, label, "text", sql);
  }

  private static Column number(String key, String label, String sql) {
    return new Column(key, label, "number", sql);
  }

  private static Column date(String key, String label, String sql) {
    return new Column(key, label, "date", sql);
  }

  private static Column money(String key, String label, String sql) {
    return new Column(key, label, "money", sql);
  }

  private static final List<Column> WHO =
      List.of(
          text("admissionNo", "Admission no", "st.admission_no"),
          text("name", "Student", "st.name"),
          text("class", "Class", Inputs.CLASS_LABEL));

  private static List<Column> who(Column... more) {
    var all = new java.util.ArrayList<>(WHO);
    all.addAll(List.of(more));
    return List.copyOf(all);
  }

  static final List<Dataset> ALL =
      List.of(
          new Dataset(
              "STUDENTS",
              "Students",
              "SIS",
              null,
              STUDENT,
              "true",
              "st.admission_date",
              true,
              who(
                  text("status", "Status", "st.status"),
                  text("gender", "Gender", "st.gender"),
                  date("birth", "Date of birth", "st.date_of_birth"),
                  date("admitted", "Admitted on", "st.admission_date"),
                  date("left", "Left on", "st.leaving_date"),
                  text("house", "House", "st.house"),
                  text("bloodGroup", "Blood group", "st.blood_group"),
                  text(
                      "guardian",
                      "Parent",
                      "(select g.name from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id order by sg.is_primary desc, g.name limit 1)"),
                  text(
                      "phone",
                      "Phone",
                      "(select g.phone from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id order by sg.is_primary desc, g.name limit 1)")),
              "c.grade_order, c.section, st.name"),
          new Dataset(
              "ATTENDANCE",
              "Attendance by student",
              "ATTENDANCE",
              null,
              " (select m.student_id, count(*) marked, count(*) filter (where m.status in ('P', 'L')) present,"
                  + " count(*) filter (where m.status = 'H') half, count(*) filter (where m.status = 'A') absent,"
                  + " count(*) filter (where m.status = 'LV') on_leave"
                  + " from attendance_mark m join attendance_session s on s.id = m.session_id"
                  + " where s.date between :from and :to group by m.student_id) a join student st on st.id = a.student_id"
                  + Inputs.CURRENT_CLASS,
              "st.status = 'ENROLLED'",
              null,
              true,
              who(
                  number("marked", "Times marked", "a.marked"),
                  number("present", "Present", "a.present"),
                  number("half", "Half days", "a.half"),
                  number("absent", "Absent", "a.absent"),
                  number("onLeave", "On leave", "a.on_leave"),
                  number(
                      "percent",
                      "Attendance %",
                      "round((a.present + a.half * 0.5) * 100.0 / nullif(a.marked, 0), 1)")),
              "c.grade_order, c.section, st.name"),
          new Dataset(
              "FEE_DUES",
              "Fee dues by student",
              "FEES",
              "fees:manage",
              " (select student_id, sum(amount_paise - concession_paise - paid_paise) due, min(due_date) oldest, count(*) items"
                  + " from fee_charge where not cancelled and amount_paise > concession_paise + paid_paise and due_date <= :to group by student_id) f"
                  + " join student st on st.id = f.student_id"
                  + Inputs.CURRENT_CLASS,
              "true",
              null,
              true,
              who(
                  money("due", "Amount due", "f.due"),
                  date("oldest", "Oldest due date", "f.oldest"),
                  number("items", "Unpaid items", "f.items")),
              "f.due desc, st.name"),
          new Dataset(
              "FEE_RECEIPTS",
              "Fee receipts",
              "FEES",
              "fees:manage",
              " fee_payment p join student st on st.id = p.student_id" + Inputs.CURRENT_CLASS,
              "p.status = 'VALID'",
              "p.paid_on",
              true,
              who(
                  text("receipt", "Receipt", "p.receipt_no"),
                  date("paidOn", "Paid on", "p.paid_on"),
                  text("mode", "Mode", "p.mode"),
                  money("amount", "Amount", "p.amount_paise")),
              "p.paid_on desc, p.receipt_no"),
          new Dataset(
              "ADMISSIONS",
              "Admission enquiries",
              "ADMISSIONS_CRM",
              "admissions:manage",
              " admission_lead l",
              "true",
              "(l.created_at at time zone 'Asia/Kolkata')::date",
              false,
              List.of(
                  text("child", "Child", "l.student_name"),
                  text("parent", "Parent", "l.guardian_name"),
                  text("phone", "Phone", "l.phone"),
                  text("grade", "Class sought", "l.grade_sought"),
                  text("year", "Year", "l.academic_year"),
                  text("source", "Source", "l.source"),
                  text("stage", "Stage", "l.stage"),
                  date("added", "Added on", "(l.created_at at time zone 'Asia/Kolkata')::date")),
              "l.created_at desc"),
          new Dataset(
              "STAFF",
              "Staff",
              "STAFF_HR",
              "hr:manage",
              " staff s",
              "true",
              "s.join_date",
              false,
              List.of(
                  text("code", "Employee code", "s.employee_code"),
                  text("name", "Name", "s.name"),
                  text("designation", "Designation", "s.designation"),
                  text("department", "Department", "s.department"),
                  text("type", "Employment", "s.employment_type"),
                  text("status", "Status", "s.status"),
                  date("joined", "Joined on", "s.join_date"),
                  text("phone", "Phone", "s.phone")),
              "s.name"));

  private Datasets() {}
}
