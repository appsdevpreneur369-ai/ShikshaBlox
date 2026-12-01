package com.shikshablox.modules.itassets;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for IT assets (M42). */
@RestController
@RequestMapping("/api/admin/v1/it")
@PreAuthorize("hasAuthority('it:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "IT assets and devices")
class ItController {

  private static final String STAFF = "hasAuthority('staff:self')";

  record Rules(String body) {}

  record Return(String conditionIn, String condition) {}

  record Decision(String status) {}

  record Answer(String status, String reply) {}

  private final ItService it;

  ItController(ItService it) {
    this.it = it;
  }

  @GetMapping("/mine")
  @PreAuthorize(STAFF)
  @Operation(operationId = "myIt", summary = "My devices and requests")
  ItService.Mine mine() {
    return it.mine();
  }

  @PostMapping("/mine/requests")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "raiseItRequest", summary = "Ask IT for help")
  ItService.Mine raise(@RequestBody ItService.TicketInput in) {
    return it.raise(in);
  }

  @PostMapping("/mine/loans/{id}/accept")
  @PreAuthorize(STAFF)
  @Operation(operationId = "acceptItLoan", summary = "I have the device and accept the rules")
  ItService.Mine accept(@PathVariable UUID id) {
    return it.accept(id);
  }

  @PostMapping("/mine/personal")
  @PreAuthorize(STAFF)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "registerMyDevice", summary = "Register my own device")
  ItService.Mine register(@RequestBody ItService.PersonalInput in) {
    return it.registerMine(in);
  }

  @DeleteMapping("/mine/personal/{id}")
  @PreAuthorize(STAFF)
  @Operation(operationId = "removeMyDevice", summary = "Remove my own device")
  ItService.Mine remove(@PathVariable UUID id) {
    return it.removeMine(id);
  }

  @GetMapping
  @Operation(operationId = "itDesk", summary = "Register, loans, personal devices and requests")
  ItService.Desk desk() {
    return it.desk();
  }

  @PostMapping("/policy")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "publishDeviceRules", summary = "Publish the device rules")
  ItService.Desk publish(@RequestBody Rules r) {
    return it.publish(r.body());
  }

  @PostMapping("/devices")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addDevice", summary = "Register a device")
  ItService.Desk add(@RequestBody ItService.DeviceInput in) {
    return it.saveDevice(null, in);
  }

  @PutMapping("/devices/{id}")
  @Operation(operationId = "saveDevice", summary = "Change a device")
  ItService.Desk save(@PathVariable UUID id, @RequestBody ItService.DeviceInput in) {
    return it.saveDevice(id, in);
  }

  @PostMapping("/devices/{id}/lend")
  @Operation(operationId = "lendDevice", summary = "Lend")
  ItService.Desk lend(@PathVariable UUID id, @RequestBody ItService.LoanInput in) {
    return it.lend(id, in);
  }

  @PostMapping("/loans/{id}/return")
  @Operation(operationId = "returnDevice", summary = "Take back")
  ItService.Desk giveBack(@PathVariable UUID id, @RequestBody Return r) {
    return it.giveBack(id, r.conditionIn(), r.condition());
  }

  @PostMapping("/personal/{id}")
  @Operation(operationId = "decidePersonalDevice", summary = "Allow, block or remove")
  ItService.Desk decide(@PathVariable UUID id, @RequestBody Decision r) {
    return it.decide(id, r.status());
  }

  @PostMapping("/requests/{id}")
  @Operation(operationId = "answerItRequest", summary = "Progress or resolve a request")
  ItService.Desk answer(@PathVariable UUID id, @RequestBody Answer r) {
    return it.answer(id, r.status(), r.reply());
  }
}
