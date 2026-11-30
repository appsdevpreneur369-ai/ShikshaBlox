package com.shikshablox.modules.staffhr;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Self-service for staff (M05): check in and out, leave and balances. */
@RestController
@RequestMapping("/api/admin/v1/my-staff")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My attendance and leave")
class MyStaffController {

  private final MyStaffService mine;

  MyStaffController(MyStaffService mine) {
    this.mine = mine;
  }

  @GetMapping
  @Operation(operationId = "myStaff", summary = "My attendance, balances and leave")
  MyStaffService.Me me() {
    return mine.me();
  }

  @PostMapping("/leave")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "applyMyLeave", summary = "Apply for leave")
  MyStaffService.Me apply(@RequestBody StaffLeaveService.LeaveInput in) {
    return mine.apply(in);
  }

  @PostMapping("/leave/{id}/cancel")
  @Operation(operationId = "cancelMyLeave", summary = "Withdraw my leave")
  MyStaffService.Me cancel(@PathVariable UUID id) {
    return mine.cancel(id);
  }

  @PostMapping("/check-in")
  @Operation(operationId = "staffCheckIn", summary = "Check in near the school")
  MyStaffService.Me checkIn(@RequestBody StaffAttendanceService.Location at) {
    return mine.checkIn(at);
  }

  @PostMapping("/check-out")
  @Operation(operationId = "staffCheckOut", summary = "Check out near the school")
  MyStaffService.Me checkOut(@RequestBody StaffAttendanceService.Location at) {
    return mine.checkOut(at);
  }
}
