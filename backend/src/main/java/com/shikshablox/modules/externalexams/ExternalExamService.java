package com.shikshablox.modules.externalexams;

import com.shikshablox.platform.audit.AuditService;
import com.shikshablox.platform.entitlement.EntitlementService;
import com.shikshablox.platform.shared.web.ApiException;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * External exam entries (M45). The exam cell opens a session for a board exam, lists the subjects
 * with board codes, builds candidates from the classes concerned, fixes what the eligibility check
 * reports, downloads the entry file for the board's portal, later imports roll numbers and results.
 */
@Service
public class ExternalExamService {

  static final String MODULE = "EXTERNAL_EXAMS";
  static final ZoneId IST = ZoneId.of("Asia/Kolkata");
  static final Set<String> BOARDS = Set.of("CBSE", "ICSE", "STATE", "OTHER");
  static final Set<String> KINDS = Set.of("REGISTRATION", "LOC", "OTHER");
  static final Set<String> CATEGORIES = Set.of("GENERAL", "SC", "ST", "OBC", "EWS");
  private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  public record Session(
      UUID id,
      String board,
      String kind,
      String title,
      List<String> grades,
      long feePaise,
      LocalDate deadline,
      int minSubjects,
      int maxSubjects,
      String status,
      int candidates,
      List<Subject> subjects) {}

  public record SessionInput(
      String board,
      String kind,
      String title,
      List<String> grades,
      Long feePaise,
      LocalDate deadline,
      Integer minSubjects,
      Integer maxSubjects) {}

  public record Subject(UUID id, String code, String name, boolean compulsory) {}

  public record Candidate(
      UUID id,
      UUID studentId,
      String name,
      String admissionNo,
      String classLabel,
      LocalDate dateOfBirth,
      String gender,
      String mother,
      String father,
      String apaarId,
      List<UUID> subjectIds,
      String category,
      String cwsn,
      boolean feePaid,
      String receiptNo,
      String rollNo,
      String result,
      boolean excluded,
      List<String> problems,
      Map<String, String> results) {}

  public record CandidateInput(
      List<UUID> subjectIds,
      String category,
      String cwsn,
      Boolean feePaid,
      String receiptNo,
      Boolean excluded) {}

  public record ImportResult(int updated, List<String> errors) {}

  public record SubjectStats(String code, String name, Double average, int appeared) {}

  public record Analysis(
      int appeared,
      int passed,
      Double passPercent,
      List<SubjectStats> subjects,
      List<String> toppers) {}

  public record ChildEntry(
      String title,
      String board,
      String status,
      List<String> subjects,
      String rollNo,
      String result,
      Map<String, String> results) {}

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final AuditService audit;
  private final EntitlementService entitlements;

  ExternalExamService(
      JdbcClient jdbc,
      TransactionTemplate tx,
      AuditService audit,
      @org.springframework.context.annotation.Lazy EntitlementService entitlements) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.audit = audit;
    this.entitlements = entitlements;
  }

  private void requireModule() {
    entitlements.requireModule(MODULE);
  }

  private String year() {
    return jdbc.sql("select current_year from sis_settings")
        .query(String.class)
        .optional()
        .orElseGet(() -> {
          LocalDate d = LocalDate.now(IST);
          int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
          return start + "-" + String.format("%02d", (start + 1) % 100);
        });
  }

  // ------------------------------------------------------------------ sessions & subjects

  public List<String> grades() {
    requireModule();
    return jdbc.sql(
            "select grade from class_section where academic_year = ? group by grade order by min(grade_order)")
        .param(year())
        .query(String.class)
        .list();
  }

  public List<Session> sessions() {
    requireModule();
    return jdbc
        .sql("select id from ext_session where academic_year = ? order by created_at desc")
        .param(year())
        .query(UUID.class)
        .list()
        .stream()
        .map(this::load)
        .toList();
  }

  Session load(UUID id) {
    List<Subject> subjects =
        jdbc.sql(
                "select id, code, name, compulsory from ext_subject where session_id = ? order by sort_order, code")
            .param(id)
            .query((rs, i) ->
                new Subject(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getString(3),
                    rs.getBoolean(4)))
            .list();
    return jdbc.sql(
            "select s.*, (select count(*) from ext_candidate c where c.session_id = s.id and not c.excluded) n from ext_session s where s.id = ?")
        .param(id)
        .query((rs, i) ->
            new Session(
                rs.getObject("id", UUID.class),
                rs.getString("board"),
                rs.getString("kind"),
                rs.getString("title"),
                List.of((String[]) rs.getArray("grades").getArray()),
                rs.getLong("fee_paise"),
                rs.getObject("deadline", LocalDate.class),
                rs.getInt("min_subjects"),
                rs.getInt("max_subjects"),
                rs.getString("status"),
                rs.getInt("n"),
                subjects))
        .optional()
        .orElseThrow(() -> ApiException.notFound("Entry session"));
  }

  public Session saveSession(UUID id, SessionInput in) {
    requireModule();
    String board = in.board() == null ? "" : in.board().toUpperCase(Locale.ROOT);
    String kind = in.kind() == null ? "" : in.kind().toUpperCase(Locale.ROOT);
    if (!BOARDS.contains(board) || !KINDS.contains(kind)) {
      throw ApiException.badRequest("invalid_board", "Choose the board and the type of entry.");
    }
    String title = req(in.title(), 120, "Title");
    List<String> grades =
        in.grades() == null ? List.of() : List.copyOf(new LinkedHashSet<>(in.grades()));
    if (grades.isEmpty() || !grades().containsAll(grades)) {
      throw ApiException.badRequest(
          "invalid_classes", "Choose the classes whose students are entered.");
    }
    long fee = in.feePaise() == null ? 0 : in.feePaise();
    int min = in.minSubjects() == null ? 1 : in.minSubjects();
    int max = in.maxSubjects() == null ? 7 : in.maxSubjects();
    if (fee < 0 || min < 0 || max < 1 || max > 12 || min > max) {
      throw ApiException.badRequest("invalid_number", "Check the fee and the number of subjects.");
    }
    UUID sid =
        tx.execute(s -> {
          if (id == null) {
            return jdbc.sql(
                    "insert into ext_session (organization_id, academic_year, board, kind, title, grades, fee_paise, deadline, min_subjects, max_subjects)"
                        + " values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id")
                .params(
                    TenantContext.requireOrganizationId(),
                    year(),
                    board,
                    kind,
                    title,
                    grades.toArray(String[]::new),
                    fee,
                    in.deadline(),
                    min,
                    max)
                .query(UUID.class)
                .single();
          }
          load(id);
          jdbc.sql(
                  "update ext_session set board = ?, kind = ?, title = ?, grades = ?, fee_paise = ?, deadline = ?, min_subjects = ?, max_subjects = ? where id = ?")
              .params(
                  board,
                  kind,
                  title,
                  grades.toArray(String[]::new),
                  fee,
                  in.deadline(),
                  min,
                  max,
                  id)
              .update();
          return id;
        });
    audit.record(
        "externalexams.session_saved", "ext_session", sid.toString(), null, Map.of("title", title));
    return load(sid);
  }

  public void deleteSession(UUID id) {
    requireModule();
    long rolls =
        jdbc.sql("select count(*) from ext_candidate where session_id = ? and roll_no is not null")
            .param(id)
            .query(Long.class)
            .single();
    if (rolls > 0) {
      throw ApiException.conflict(
          "submitted", "Roll numbers have been issued for this entry; it can't be deleted.");
    }
    jdbc.sql("delete from ext_session where id = ?").param(id).update();
    audit.record("externalexams.session_deleted", "ext_session", id.toString(), null, null);
  }

  public Session setStatus(UUID id, String status) {
    requireModule();
    load(id);
    String st = status == null ? "" : status.toUpperCase(Locale.ROOT);
    if (!Set.of("OPEN", "SUBMITTED", "RESULTS").contains(st)) {
      throw ApiException.badRequest("invalid_status", "Unknown status.");
    }
    jdbc.sql("update ext_session set status = ? where id = ?").params(st, id).update();
    audit.record("externalexams.status", "ext_session", id.toString(), null, Map.of("status", st));
    return load(id);
  }

  /**
   * Adds subjects from lines like "184, English Language & Literature" (append "*" for compulsory).
   */
  public Session addSubjects(UUID sessionId, List<String> lines) {
    requireModule();
    load(sessionId);
    // All lines or none: a bad line must not leave half the list added.
    tx.executeWithoutResult(s -> insertSubjects(sessionId, lines));
    return load(sessionId);
  }

  private void insertSubjects(UUID sessionId, List<String> lines) {
    int n = 0;
    for (String line : lines == null ? List.<String>of() : lines) {
      if (line == null || line.isBlank()) {
        continue;
      }
      String[] p = line.split("[,\\t]", 2);
      if (p.length < 2 || p[0].isBlank() || p[1].isBlank()) {
        throw ApiException.badRequest(
            "invalid_line", "Write each subject as: code, name (\"" + line.trim() + "\").");
      }
      String name = p[1].trim();
      boolean compulsory = name.endsWith("*");
      name = compulsory ? name.substring(0, name.length() - 1).trim() : name;
      String code = p[0].trim();
      if (code.length() > 20 || name.length() > 80) {
        throw ApiException.badRequest("too_long", "Codes are up to 20 characters, names up to 80.");
      }
      n +=
          jdbc.sql(
                  "insert into ext_subject (organization_id, session_id, code, name, compulsory, sort_order)"
                      + " values (?, ?, ?, ?, ?, (select coalesce(max(sort_order), 0) + 1 from ext_subject where session_id = ?)) on conflict do nothing")
              .params(
                  TenantContext.requireOrganizationId(),
                  sessionId,
                  code,
                  name,
                  compulsory,
                  sessionId)
              .update();
    }
    if (n == 0) {
      throw ApiException.badRequest("missing_field", "Add at least one new subject.");
    }
  }

  public Session removeSubject(UUID subjectId) {
    requireModule();
    UUID session =
        jdbc.sql("select session_id from ext_subject where id = ?")
            .param(subjectId)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Subject"));
    tx.executeWithoutResult(s -> {
      jdbc.sql(
              "update ext_candidate set subject_ids = array_remove(subject_ids, ?) where session_id = ?")
          .params(subjectId, session)
          .update();
      jdbc.sql("delete from ext_subject where id = ?").param(subjectId).update();
    });
    return load(session);
  }

  // ------------------------------------------------------------------ candidates

  /** Adds every enrolled student of the session's classes who is not yet a candidate. */
  public List<Candidate> build(UUID sessionId) {
    requireModule();
    Session s = load(sessionId);
    UUID[] compulsory =
        s.subjects().stream().filter(Subject::compulsory).map(Subject::id).toArray(UUID[]::new);
    int n =
        jdbc.sql(
                "insert into ext_candidate (organization_id, session_id, student_id, subject_ids)"
                    + " select ?, ?, st.id, ? from student_enrolment e join student st on st.id = e.student_id"
                    + " join class_section c on c.id = e.class_section_id where e.academic_year = ? and st.status = 'ENROLLED'"
                    + " and c.grade = any(?::text[]) on conflict (session_id, student_id) do nothing")
            .params(
                TenantContext.requireOrganizationId(),
                sessionId,
                compulsory,
                year(),
                s.grades().toArray(String[]::new))
            .update();
    audit.record(
        "externalexams.candidates_built",
        "ext_session",
        sessionId.toString(),
        null,
        Map.of("added", n));
    return candidates(sessionId);
  }

  public List<Candidate> candidates(UUID sessionId) {
    requireModule();
    Session s = load(sessionId);
    Map<UUID, Map<String, String>> results = new HashMap<>();
    jdbc.sql(
            "select r.candidate_id, r.subject_code, r.marks, r.grade from ext_result r join ext_candidate c on c.id = r.candidate_id where c.session_id = ?")
        .param(sessionId)
        .query((rs, i) -> {
          BigDecimal m = rs.getBigDecimal(3);
          String g = rs.getString(4);
          results
              .computeIfAbsent(rs.getObject(1, UUID.class), k -> new LinkedHashMap<>())
              .put(
                  rs.getString(2),
                  (m == null ? "" : m.stripTrailingZeros().toPlainString())
                      + (g == null ? "" : (m == null ? "" : " ") + g));
          return null;
        })
        .list();
    LocalDate from = LocalDate.of(Integer.parseInt(year().substring(0, 4)), 4, 1);
    Map<UUID, Double> attendance = new HashMap<>();
    jdbc.sql(
            "with ds as (select distinct on (class_section_id, date) id from attendance_session where date >= ? order by class_section_id, date, period)"
                + " select m.student_id, avg(case when m.status in ('P', 'L') then 1.0 when m.status = 'H' then 0.5 else 0 end) * 100"
                + " from ds join attendance_mark m on m.session_id = ds.id where m.student_id in (select student_id from ext_candidate where session_id = ?)"
                + " group by m.student_id having count(*) >= 20")
        .params(from, sessionId)
        .query((rs, i) -> attendance.put(rs.getObject(1, UUID.class), rs.getDouble(2)))
        .list();
    return jdbc.sql(
            "select c.*, st.name, st.admission_no, st.date_of_birth, st.gender, st.apaar_id,"
                + " (select cs.grade || ' ' || cs.section from student_enrolment e join class_section cs on cs.id = e.class_section_id"
                + "   where e.student_id = st.id order by e.academic_year desc limit 1) class_label,"
                + " (select g.name from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id and sg.relation = 'MOTHER' limit 1) mother,"
                + " (select g.name from student_guardian sg join guardian g on g.id = sg.guardian_id where sg.student_id = st.id and sg.relation in ('FATHER', 'GUARDIAN') limit 1) father"
                + " from ext_candidate c join student st on st.id = c.student_id where c.session_id = ? order by class_label, st.name")
        .param(sessionId)
        .query((rs, i) -> map(rs, s, results, attendance))
        .list();
  }

  public Candidate updateCandidate(UUID id, CandidateInput in) {
    requireModule();
    UUID sessionId =
        jdbc.sql("select session_id from ext_candidate where id = ?")
            .param(id)
            .query(UUID.class)
            .optional()
            .orElseThrow(() -> ApiException.notFound("Candidate"));
    Session s = load(sessionId);
    Set<UUID> valid = new java.util.HashSet<>();
    s.subjects().forEach(x -> valid.add(x.id()));
    List<UUID> subjects =
        in.subjectIds() == null ? null : List.copyOf(new LinkedHashSet<>(in.subjectIds()));
    if (subjects != null && !valid.containsAll(subjects)) {
      throw ApiException.badRequest("invalid_subject", "Choose subjects offered in this entry.");
    }
    String category =
        in.category() == null || in.category().isBlank()
            ? null
            : in.category().toUpperCase(Locale.ROOT);
    if (category != null && !CATEGORIES.contains(category)) {
      throw ApiException.badRequest("invalid_category", "Choose a category.");
    }
    String cwsn = in.cwsn() == null || in.cwsn().isBlank() ? null : in.cwsn().trim();
    if (cwsn != null && cwsn.length() > 200) {
      throw ApiException.badRequest("too_long", "Keep access arrangements under 200 characters.");
    }
    String receipt =
        in.receiptNo() == null || in.receiptNo().isBlank() ? null : in.receiptNo().trim();
    jdbc.sql(
            "update ext_candidate set subject_ids = coalesce(?, subject_ids), category = ?, cwsn = ?, fee_paid = coalesce(?, fee_paid),"
                + " receipt_no = ?, excluded = coalesce(?, excluded) where id = ?")
        .params(
            subjects == null ? null : subjects.toArray(UUID[]::new),
            category,
            cwsn,
            in.feePaid(),
            receipt == null ? null : receipt.substring(0, Math.min(40, receipt.length())),
            in.excluded(),
            id)
        .update();
    audit.record("externalexams.candidate_updated", "ext_candidate", id.toString(), null, null);
    return candidates(sessionId).stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
  }

  /** What would make the board reject or query this candidate. */
  static List<String> problems(Candidate c, Session s, Double attendancePercent) {
    List<String> out = new ArrayList<>();
    if (c.dateOfBirth() == null) {
      out.add("Date of birth missing");
    }
    if (c.mother() == null) {
      out.add("Mother's name missing");
    }
    if (c.father() == null) {
      out.add("Father's / guardian's name missing");
    }
    if ("CBSE".equals(s.board()) && c.apaarId() == null) {
      out.add("APAAR ID missing");
    }
    int n = c.subjectIds().size();
    if (n < s.minSubjects() || n > s.maxSubjects()) {
      out.add(
          "Choose "
              + (s.minSubjects() == s.maxSubjects()
                  ? s.minSubjects()
                  : s.minSubjects() + "–" + s.maxSubjects())
              + " subjects (now "
              + n
              + ")");
    }
    for (Subject sub : s.subjects()) {
      if (sub.compulsory() && !c.subjectIds().contains(sub.id())) {
        out.add(sub.name() + " is compulsory");
      }
    }
    if (s.feePaise() > 0 && !c.feePaid()) {
      out.add("Exam fee not paid");
    }
    if (attendancePercent != null && attendancePercent < 75) {
      out.add("Attendance " + Math.round(attendancePercent) + "% (below 75%)");
    }
    return out;
  }

  // ------------------------------------------------------------------ files

  /** The entry file in the columns boards commonly ask for (check the board's current template). */
  public String entryCsv(UUID sessionId) {
    requireModule();
    Session s = load(sessionId);
    Map<UUID, String> codes = new HashMap<>();
    s.subjects().forEach(x -> codes.put(x.id(), x.code()));
    StringBuilder out =
        new StringBuilder(
            "Admission no,Candidate name,Mother's name,Father's/guardian's name,Date of birth,Gender,Category,CWSN / access arrangements,APAAR ID,Class,Subject codes,Fee paid,Receipt no\n");
    for (Candidate c : candidates(sessionId)) {
      if (c.excluded()) {
        continue;
      }
      out.append(
              String.join(
                  ",",
                  List.of(
                      cell(c.admissionNo()),
                      cell(c.name().toUpperCase(Locale.ROOT)),
                      cell(c.mother() == null ? "" : c.mother().toUpperCase(Locale.ROOT)),
                      cell(c.father() == null ? "" : c.father().toUpperCase(Locale.ROOT)),
                      c.dateOfBirth() == null ? "" : DMY.format(c.dateOfBirth()),
                      c.gender() == null ? "" : c.gender().substring(0, 1),
                      cell(c.category()),
                      cell(c.cwsn()),
                      cell(c.apaarId()),
                      cell(c.classLabel()),
                      cell(
                          String.join(
                              " ",
                              c.subjectIds().stream()
                                  .map(codes::get)
                                  .filter(java.util.Objects::nonNull)
                                  .toList())),
                      c.feePaid() ? "Y" : "N",
                      cell(c.receiptNo()))))
          .append('\n');
    }
    audit.record("externalexams.entry_file", "ext_session", sessionId.toString(), null, null);
    return out.toString();
  }

  /** Roll numbers from lines "admission no, roll no". */
  public ImportResult importRolls(UUID sessionId, String csv) {
    requireModule();
    load(sessionId);
    int n = 0;
    List<String> errors = new ArrayList<>();
    for (String line : lines(csv)) {
      String[] p = line.split("[,\\t]");
      if (p.length < 2) {
        errors.add("\"" + line + "\": write admission no, roll no");
        continue;
      }
      String roll = p[1].trim();
      if (roll.isEmpty() || roll.length() > 30) {
        errors.add(p[0].trim() + ": roll number missing or too long");
        continue;
      }
      int u =
          jdbc.sql(
                  "update ext_candidate c set roll_no = ? from student st where st.id = c.student_id and c.session_id = ? and st.admission_no = ?")
              .params(roll, sessionId, p[0].trim())
              .update();
      if (u == 0) {
        errors.add(p[0].trim() + ": not a candidate of this entry");
      }
      n += u;
    }
    audit.record(
        "externalexams.rolls_imported",
        "ext_session",
        sessionId.toString(),
        null,
        Map.of("updated", n));
    return new ImportResult(n, errors);
  }

  /** Results from lines "roll no, subject code, marks, grade" or "roll no, RESULT, , PASS". */
  public ImportResult importResults(UUID sessionId, String csv) {
    requireModule();
    load(sessionId);
    Map<String, UUID> byRoll = new HashMap<>();
    jdbc.sql("select roll_no, id from ext_candidate where session_id = ? and roll_no is not null")
        .param(sessionId)
        .query((rs, i) -> byRoll.put(rs.getString(1), rs.getObject(2, UUID.class)))
        .list();
    List<String> errors = new ArrayList<>();
    Set<UUID> touched = new java.util.HashSet<>();
    tx.executeWithoutResult(s -> {
      for (String line : lines(csv)) {
        String[] p = line.split("[,\\t]", -1);
        if (p.length < 3) {
          errors.add("\"" + line + "\": write roll no, subject code, marks, grade");
          continue;
        }
        UUID cand = byRoll.get(p[0].trim());
        if (cand == null) {
          errors.add(p[0].trim() + ": unknown roll number");
          continue;
        }
        String code = p[1].trim();
        String grade = p.length > 3 && !p[3].isBlank() ? p[3].trim() : null;
        if ("RESULT".equalsIgnoreCase(code)) {
          jdbc.sql("update ext_candidate set result = ? where id = ?")
              .params(grade == null ? null : grade.substring(0, Math.min(40, grade.length())), cand)
              .update();
          touched.add(cand);
          continue;
        }
        BigDecimal marks = null;
        if (!p[2].isBlank()) {
          try {
            marks = new BigDecimal(p[2].trim());
          } catch (NumberFormatException e) {
            errors.add(p[0].trim() + " " + code + ": marks must be a number");
            continue;
          }
        }
        jdbc.sql(
                "insert into ext_result (organization_id, candidate_id, subject_code, marks, grade) values (?, ?, ?, ?, ?)"
                    + " on conflict (candidate_id, subject_code) do update set marks = excluded.marks, grade = excluded.grade")
            .params(
                TenantContext.requireOrganizationId(),
                cand,
                code,
                marks,
                grade == null ? null : grade.substring(0, Math.min(6, grade.length())))
            .update();
        touched.add(cand);
      }
      audit.record(
          "externalexams.results_imported",
          "ext_session",
          sessionId.toString(),
          null,
          Map.of("candidates", touched.size()));
    });
    return new ImportResult(touched.size(), errors);
  }

  /** Undoes a wrong import: removes every roll number and result of the entry. */
  public Session clearImports(UUID sessionId) {
    requireModule();
    if ("RESULTS".equals(load(sessionId).status())) {
      throw ApiException.conflict(
          "published", "Parents can see these results. Reopen the entry first.");
    }
    tx.executeWithoutResult(s -> {
      jdbc.sql(
              "delete from ext_result where candidate_id in (select id from ext_candidate where session_id = ?)")
          .param(sessionId)
          .update();
      jdbc.sql("update ext_candidate set roll_no = null, result = null where session_id = ?")
          .param(sessionId)
          .update();
      audit.record(
          "externalexams.imports_cleared", "ext_session", sessionId.toString(), null, null);
    });
    return load(sessionId);
  }

  public Analysis analysis(UUID sessionId) {
    requireModule();
    Session s = load(sessionId);
    List<Candidate> list =
        candidates(sessionId).stream()
            .filter(c -> !c.excluded() && !c.results().isEmpty())
            .toList();
    int passed =
        (int)
            list.stream()
                .filter(
                    c -> c.result() != null && c.result().toUpperCase(Locale.ROOT).contains("PASS"))
                .count();
    List<SubjectStats> subjects = new ArrayList<>();
    Map<UUID, Double> totals = new HashMap<>();
    for (Subject sub : s.subjects()) {
      List<Double> marks = new ArrayList<>();
      jdbc.sql(
              "select r.marks, r.candidate_id from ext_result r join ext_candidate c on c.id = r.candidate_id where c.session_id = ? and r.subject_code = ? and r.marks is not null")
          .params(sessionId, sub.code())
          .query((rs, i) -> {
            marks.add(rs.getDouble(1));
            totals.merge(rs.getObject(2, UUID.class), rs.getDouble(1), Double::sum);
            return null;
          })
          .list();
      if (!marks.isEmpty()) {
        subjects.add(
            new SubjectStats(
                sub.code(),
                sub.name(),
                Math.round(marks.stream().mapToDouble(Double::doubleValue).average().orElse(0) * 10)
                    / 10.0,
                marks.size()));
      }
    }
    Map<UUID, String> names = new HashMap<>();
    list.forEach(c -> names.put(c.id(), c.name()));
    List<String> toppers =
        totals.entrySet().stream()
            .filter(e -> names.containsKey(e.getKey()))
            .sorted(Map.Entry.<UUID, Double>comparingByValue(Comparator.reverseOrder()))
            .limit(3)
            .map(e -> names.get(e.getKey()) + " (" + Math.round(e.getValue()) + ")")
            .toList();
    return new Analysis(
        list.size(),
        passed,
        list.isEmpty() ? null : Math.round(passed * 1000.0 / list.size()) / 10.0,
        subjects,
        toppers);
  }

  // ------------------------------------------------------------------ parent portal

  public List<ChildEntry> forStudent(UUID studentId) {
    if (!entitlements.hasModule(MODULE)) {
      return List.of();
    }
    return jdbc
        .sql(
            "select c.id, s.id sid from ext_candidate c join ext_session s on s.id = c.session_id where c.student_id = ? and not c.excluded"
                + " and s.academic_year = ? order by s.created_at desc")
        .params(studentId, year())
        .query((rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)})
        .list()
        .stream()
        .map(ids -> {
          Session s = load(ids[1]);
          Candidate c =
              candidates(ids[1]).stream()
                  .filter(x -> x.id().equals(ids[0]))
                  .findFirst()
                  .orElseThrow();
          Map<UUID, String> names = new HashMap<>();
          s.subjects().forEach(x -> names.put(x.id(), x.code() + " " + x.name()));
          boolean results = "RESULTS".equals(s.status());
          return new ChildEntry(
              s.title(),
              s.board(),
              s.status(),
              c.subjectIds().stream().map(names::get).filter(java.util.Objects::nonNull).toList(),
              c.rollNo(),
              results ? c.result() : null,
              results ? c.results() : Map.of());
        })
        .toList();
  }

  // ------------------------------------------------------------------ helpers

  private Candidate map(
      ResultSet rs, Session s, Map<UUID, Map<String, String>> results, Map<UUID, Double> attendance)
      throws SQLException {
    UUID id = rs.getObject("id", UUID.class);
    UUID student = rs.getObject("student_id", UUID.class);
    Candidate c =
        new Candidate(
            id,
            student,
            rs.getString("name"),
            rs.getString("admission_no"),
            rs.getString("class_label"),
            rs.getObject("date_of_birth", LocalDate.class),
            rs.getString("gender"),
            rs.getString("mother"),
            rs.getString("father"),
            rs.getString("apaar_id"),
            List.of((UUID[]) rs.getArray("subject_ids").getArray()),
            rs.getString("category"),
            rs.getString("cwsn"),
            rs.getBoolean("fee_paid"),
            rs.getString("receipt_no"),
            rs.getString("roll_no"),
            rs.getString("result"),
            rs.getBoolean("excluded"),
            List.of(),
            results.getOrDefault(id, Map.of()));
    List<String> p = c.excluded() ? List.of() : problems(c, s, attendance.get(student));
    return new Candidate(
        c.id(),
        c.studentId(),
        c.name(),
        c.admissionNo(),
        c.classLabel(),
        c.dateOfBirth(),
        c.gender(),
        c.mother(),
        c.father(),
        c.apaarId(),
        c.subjectIds(),
        c.category(),
        c.cwsn(),
        c.feePaid(),
        c.receiptNo(),
        c.rollNo(),
        c.result(),
        c.excluded(),
        p,
        c.results());
  }

  private static List<String> lines(String csv) {
    List<String> out = new ArrayList<>();
    if (csv == null) {
      return out;
    }
    for (String l : csv.split("\\r?\\n")) {
      String t = l.trim();
      if (!t.isEmpty()
          && !t.toLowerCase(Locale.ROOT).startsWith("admission")
          && !t.toLowerCase(Locale.ROOT).startsWith("roll")) {
        out.add(t);
      }
    }
    if (out.size() > 5000) {
      throw ApiException.badRequest("too_many", "Import up to 5,000 lines at a time.");
    }
    return out;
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

  static String req(String v, int max, String label) {
    String t = v == null ? "" : v.trim();
    if (t.isEmpty()) {
      throw ApiException.badRequest("missing_field", label + " is required.");
    }
    if (t.length() > max) {
      throw ApiException.badRequest("too_long", label + " is too long (max " + max + ").");
    }
    return t;
  }
}
