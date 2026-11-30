package com.shikshablox.modules.staffhr;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** What a staff member sees and does about themselves. Every action uses their own record only. */
@Service
public class MyStaffService {

  public record Me(
      String name,
      String employeeCode,
      String designation,
      boolean leave,
      StaffAttendanceService.Today today,
      List<StaffAttendanceService.DayMark> recent,
      List<StaffLeaveService.Balance> balances,
      List<StaffLeaveService.Application> applications,
      List<StaffService.Holiday> holidays) {}

  private final HrSupport support;
  private final StaffService staff;
  private final StaffLeaveService leave;
  private final StaffAttendanceService attendance;

  MyStaffService(
      HrSupport support,
      StaffService staff,
      StaffLeaveService leave,
      StaffAttendanceService attendance) {
    this.support = support;
    this.staff = staff;
    this.leave = leave;
    this.attendance = attendance;
  }

  public Me me() {
    support.requireModule();
    HrSupport.Person p = support.me();
    StaffService.Detail d = staff.get(p.id());
    boolean hasLeave = support.has("staff_leave");
    return new Me(
        d.name(),
        d.employeeCode(),
        d.designation(),
        hasLeave,
        attendance.today(p),
        attendance.recent(p.id()),
        hasLeave ? leave.balances(p.id(), null) : List.of(),
        hasLeave ? leave.list(null, p.id()) : List.of(),
        staff.upcomingHolidays());
  }

  public Me apply(StaffLeaveService.LeaveInput in) {
    leave.apply(support.me().id(), in);
    return me();
  }

  public Me cancel(UUID leaveId) {
    leave.cancel(leaveId, support.me().id());
    return me();
  }

  public Me checkIn(StaffAttendanceService.Location at) {
    attendance.checkIn(support.me(), at);
    return me();
  }

  public Me checkOut(StaffAttendanceService.Location at) {
    attendance.checkOut(support.me(), at);
    return me();
  }
}
