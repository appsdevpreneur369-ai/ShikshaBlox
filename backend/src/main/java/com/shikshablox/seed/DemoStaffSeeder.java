package com.shikshablox.seed;

import com.shikshablox.modules.staffhr.StaffAttendanceService;
import com.shikshablox.modules.staffhr.StaffLeaveService;
import com.shikshablox.modules.staffhr.StaffService;
import com.shikshablox.platform.tenancy.Organization;
import com.shikshablox.platform.tenancy.OrganizationService;
import com.shikshablox.platform.tenancy.TenantContext;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Sample staff for the fictional Greenfield Demo School: a record for each school sign-in plus a
 * driver and an attendant without one, leave types and holidays, two weeks of attendance, a pending
 * and an approved leave, and verifications with one expiring soon. Runs once. Demo data only.
 */
@Component
@Order(47)
@ConditionalOnProperty(name = "shikshablox.seed.enabled", havingValue = "true")
class DemoStaffSeeder implements ApplicationRunner {

  private static final Logger log = LoggerFactory.getLogger(DemoStaffSeeder.class);
  private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

  private final OrganizationService organizations;
  private final StaffService staff;
  private final StaffLeaveService leave;
  private final StaffAttendanceService attendance;
  private final JdbcClient jdbc;
  private final TransactionTemplate tx;

  DemoStaffSeeder(
      OrganizationService organizations,
      StaffService staff,
      StaffLeaveService leave,
      StaffAttendanceService attendance,
      JdbcClient jdbc,
      TransactionTemplate tx) {
    this.organizations = organizations;
    this.staff = staff;
    this.leave = leave;
    this.attendance = attendance;
    this.jdbc = jdbc;
    this.tx = tx;
  }

  @Override
  public void run(ApplicationArguments args) {
    Organization org = organizations.findBySlug("greenfield").orElse(null);
    if (org == null) {
      return;
    }
    try {
      TenantContext.callInTenant(
          org.id(),
          () -> {
            if (jdbc.sql("select count(*) from staff").query(Long.class).single() > 0) {
              return null;
            }
            tx.executeWithoutResult(s -> seed(org.id()));
            log.info("Seeded sample staff for greenfield");
            return null;
          });
    } catch (RuntimeException e) {
      log.warn("Demo staff seed skipped: {}", e.getMessage());
    }
  }

  private record Login(UUID id, String email, String name) {}

  private void seed(UUID org) {
    LocalDate today = LocalDate.now(IST);
    staff.saveSettings(
        new StaffService.SettingsView(
            "GDS-E",
            List.of(7),
            4,
            true,
            new BigDecimal("17.440000"),
            new BigDecimal("78.348900"),
            200,
            LocalTime.of(8, 0),
            15));
    int y = today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1;
    staff.saveHoliday(LocalDate.of(y, 8, 15), "Independence Day (sample)");
    staff.saveHoliday(LocalDate.of(y, 10, 2), "Gandhi Jayanti (sample)");
    staff.saveHoliday(LocalDate.of(y, 12, 25), "Christmas (sample)");
    staff.saveHoliday(LocalDate.of(y + 1, 1, 26), "Republic Day (sample)");
    staff.saveLeaveType(null, "CL", "Casual leave", true, BigDecimal.valueOf(12), true);
    staff.saveLeaveType(null, "SL", "Sick leave", true, BigDecimal.valueOf(10), true);
    staff.saveLeaveType(null, "EL", "Earned leave", true, BigDecimal.valueOf(15), true);
    StaffService.Overview o =
        staff.saveLeaveType(null, "LOP", "Leave without pay", false, BigDecimal.ZERO, true);

    List<Login> logins =
        jdbc.sql(
                "select distinct u.id, u.email::text, u.display_name from role_assignment r join app_user u on u.id = r.user_id"
                    + " where r.organization_id = ? and r.role not in ('VIEWER', 'CONTENT_EDITOR', 'CONTENT_APPROVER') order by 2")
            .param(org)
            .query(
                (rs, i) -> new Login(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)))
            .list();
    List<UUID> everyone = new ArrayList<>();
    UUID teacher = null;
    UUID counsellor = null;
    int n = 0;
    for (Login l : logins) {
      n++;
      String local = l.email().substring(0, l.email().indexOf('@'));
      boolean teaching = local.startsWith("teacher") || local.equals("exams");
      String designation =
          switch (local) {
            case "admin" -> "Principal";
            case "exams" -> "Exam coordinator";
            case "accounts" -> "Accountant";
            case "hr" -> "HR officer";
            case "reception" -> "Receptionist";
            case "counsellor" -> "Admissions counsellor";
            default -> teaching ? "Teacher" : "Office staff";
          };
      StaffService.Detail d =
          staff.save(
              null,
              input(
                  l.id(),
                  l.name(),
                  designation,
                  teaching || local.equals("admin") ? "Academics" : "Office",
                  "PERMANENT",
                  teaching,
                  today.minusYears(1 + n % 5).minusDays(n * 11L),
                  null,
                  "+91 90000 7" + String.format("%04d", n),
                  l.email()));
      everyone.add(d.id());
      staff.addCheck(
          d.id(), "POLICE", "CLEARED", today.minusMonths(8), today.plusMonths(16), "Sample");
      if (teaching) {
        staff.addQualification(d.id(), "B.Ed.", "Sample College of Education", y - 4);
      }
      if (local.equals("teacher")) {
        teacher = d.id();
      }
      if (local.equals("counsellor")) {
        counsellor = d.id();
      }
    }
    StaffService.Detail driver =
        staff.save(
            null,
            input(
                null,
                "Ramesh Yadav",
                "Bus driver",
                "Transport",
                "CONTRACT",
                false,
                today.minusYears(2),
                today.plusDays(45),
                "+91 90000 70901",
                null));
    staff.addCheck(
        driver.id(), "POLICE", "CLEARED", today.minusMonths(11), today.plusDays(30), "Sample");
    StaffService.Detail attendant =
        staff.save(
            null,
            input(
                null,
                "Lakshmi Bai",
                "Attendant",
                "Support",
                "PROBATION",
                false,
                today.minusDays(40),
                null,
                "+91 90000 70902",
                null));
    staff.addCheck(attendant.id(), "SAFEGUARDING", "PENDING", null, null, "Training due (sample)");
    everyone.add(driver.id());
    everyone.add(attendant.id());

    List<LocalDate> days = new ArrayList<>();
    for (LocalDate d = today.minusDays(1); days.size() < 10; d = d.minusDays(1)) {
      if (d.getDayOfWeek() != DayOfWeek.SUNDAY) {
        days.add(d);
      }
    }
    int day = 0;
    for (LocalDate d : days) {
      day++;
      List<StaffAttendanceService.MarkInput> marks = new ArrayList<>();
      int i = 0;
      for (UUID id : everyone) {
        i++;
        String status = (i + day) % 17 == 0 ? "A" : (i * day) % 23 == 0 ? "H" : "P";
        marks.add(new StaffAttendanceService.MarkInput(id, status, (i + day) % 11 == 0, null));
      }
      // People not yet employed on an early day are left out.
      attendance.mark(
          d, d.isBefore(today.minusDays(39)) ? marks.subList(0, marks.size() - 1) : marks);
    }

    UUID casual = type(o, "CL");
    UUID sick = type(o, "SL");
    LocalDate monday = today.plusDays(1);
    while (monday.getDayOfWeek() != DayOfWeek.MONDAY) {
      monday = monday.plusDays(1);
    }
    if (teacher != null) {
      leave.applyFor(
          teacher,
          new StaffLeaveService.LeaveInput(
              casual, monday, monday.plusDays(1), false, "Family function (sample)"));
    }
    if (counsellor != null) {
      LocalDate was = days.get(5);
      List<StaffLeaveService.Application> list =
          leave.applyFor(
              counsellor,
              new StaffLeaveService.LeaveInput(sick, was, was, false, "Fever (sample)"));
      leave.decide(list.get(0).id(), "APPROVED", null);
    }
  }

  private static StaffService.StaffInput input(
      UUID user,
      String name,
      String designation,
      String department,
      String type,
      boolean teaching,
      LocalDate joined,
      LocalDate contractEnds,
      String phone,
      String email) {
    return new StaffService.StaffInput(
        user,
        null,
        name,
        designation,
        department,
        type,
        teaching,
        joined,
        contractEnds,
        phone,
        email,
        null,
        null,
        null,
        null);
  }

  private static UUID type(StaffService.Overview o, String code) {
    return o.leaveTypes().stream()
        .filter(t -> t.code().equals(code))
        .findFirst()
        .orElseThrow()
        .id();
  }
}
