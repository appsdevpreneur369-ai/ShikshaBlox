package com.shikshablox.modules.activities;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for activities, sports and houses (M19). */
@RestController
@RequestMapping("/api/admin/v1/activities")
@PreAuthorize("hasAuthority('activities:take')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Activities and houses")
class ActivityController {

  private static final String MANAGE = "hasAuthority('activities:manage')";

  record HouseChoice(UUID studentId, UUID houseId) {}

  record ShareRequest(UUID sectionId) {}

  record MemberRequest(UUID studentId) {}

  record Register(LocalDate date, List<UUID> present) {}

  private final HouseService houses;
  private final ClubService clubs;

  ActivityController(HouseService houses, ClubService clubs) {
    this.houses = houses;
    this.clubs = clubs;
  }

  @GetMapping("/overview")
  @Operation(operationId = "activitiesOverview", summary = "Houses, totals and recent points")
  HouseService.Overview overview() {
    return houses.overview();
  }

  @PostMapping("/houses")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addHouse", summary = "Add a house")
  HouseService.Overview addHouse(@RequestBody HouseService.HouseInput in) {
    return houses.saveHouse(null, in);
  }

  @PutMapping("/houses/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveHouse", summary = "Change a house")
  HouseService.Overview saveHouse(@PathVariable UUID id, @RequestBody HouseService.HouseInput in) {
    return houses.saveHouse(id, in);
  }

  @DeleteMapping("/houses/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "deleteHouse", summary = "Remove a house without points")
  HouseService.Overview deleteHouse(@PathVariable UUID id) {
    return houses.deleteHouse(id);
  }

  @PostMapping("/houses/members")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "assignHouse", summary = "Put a student in a house")
  HouseService.Overview assign(@RequestBody HouseChoice r) {
    return houses.assign(r.studentId(), r.houseId());
  }

  @PostMapping("/houses/share")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "shareHouses", summary = "Share a class out between the houses")
  Map<String, Integer> share(@RequestBody ShareRequest r) {
    return Map.of("assigned", houses.shareOut(r.sectionId()));
  }

  @PostMapping("/points")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "awardPoints", summary = "Award house points")
  HouseService.Overview award(@RequestBody HouseService.PointInput in) {
    return houses.award(in);
  }

  @PostMapping("/points/{id}/cancel")
  @Operation(operationId = "cancelPoints", summary = "Cancel a wrong entry")
  HouseService.Overview cancel(@PathVariable UUID id) {
    return houses.cancelPoint(id);
  }

  @GetMapping("/achievements")
  @Operation(operationId = "achievements", summary = "Achievements, newest first")
  List<HouseService.Achievement> achievements() {
    return houses.achievements();
  }

  @PostMapping("/achievements")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addAchievement", summary = "Record an achievement")
  List<HouseService.Achievement> addAchievement(@RequestBody HouseService.AchievementInput in) {
    return houses.addAchievement(in);
  }

  @DeleteMapping("/achievements/{id}")
  @Operation(operationId = "removeAchievement", summary = "Remove a wrong entry")
  List<HouseService.Achievement> removeAchievement(@PathVariable UUID id) {
    return houses.removeAchievement(id);
  }

  @GetMapping("/achievements/{id}/certificate")
  @Operation(operationId = "achievementCertificate", summary = "The certificate to print")
  HouseService.Certificate certificate(@PathVariable UUID id) {
    return houses.certificate(id);
  }

  @GetMapping("/clubs")
  @Operation(operationId = "clubs", summary = "Clubs and teams")
  List<ClubService.Club> clubs() {
    return clubs.clubs();
  }

  @GetMapping("/leaders")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "clubLeaders", summary = "Who can lead a group")
  List<ClubService.Leader> leaders() {
    return clubs.leaders();
  }

  @PostMapping("/clubs")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addClub", summary = "Start a club or team")
  ClubService.Detail addClub(@RequestBody ClubService.ClubInput in) {
    return clubs.save(null, in);
  }

  @PutMapping("/clubs/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveClub", summary = "Change a club or team")
  ClubService.Detail saveClub(@PathVariable UUID id, @RequestBody ClubService.ClubInput in) {
    return clubs.save(id, in);
  }

  @DeleteMapping("/clubs/{id}")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteClub", summary = "Remove a group added by mistake")
  void deleteClub(@PathVariable UUID id) {
    clubs.delete(id);
  }

  @GetMapping("/clubs/{id}")
  @Operation(operationId = "club", summary = "Members, attendance and fixtures")
  ClubService.Detail club(
      @PathVariable UUID id,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return clubs.detail(id, date);
  }

  @PostMapping("/clubs/{id}/members")
  @Operation(operationId = "addClubMember", summary = "Add a student")
  ClubService.Detail addMember(@PathVariable UUID id, @RequestBody MemberRequest r) {
    return clubs.addMember(id, r.studentId());
  }

  @DeleteMapping("/clubs/{id}/members/{studentId}")
  @Operation(operationId = "removeClubMember", summary = "Take a student off the list")
  ClubService.Detail removeMember(@PathVariable UUID id, @PathVariable UUID studentId) {
    return clubs.removeMember(id, studentId);
  }

  @PostMapping("/clubs/{id}/attendance")
  @Operation(operationId = "clubAttendance", summary = "Who came")
  ClubService.Detail attendance(@PathVariable UUID id, @RequestBody Register r) {
    return clubs.attendance(id, r.date(), r.present());
  }

  @PostMapping("/clubs/{id}/fixtures")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addFixture", summary = "Add a fixture")
  ClubService.Detail addFixture(@PathVariable UUID id, @RequestBody ClubService.FixtureInput in) {
    return clubs.saveFixture(id, null, in);
  }

  @PutMapping("/clubs/{id}/fixtures/{fixtureId}")
  @Operation(operationId = "saveFixture", summary = "Change a fixture or record its result")
  ClubService.Detail saveFixture(
      @PathVariable UUID id,
      @PathVariable UUID fixtureId,
      @RequestBody ClubService.FixtureInput in) {
    return clubs.saveFixture(id, fixtureId, in);
  }
}
