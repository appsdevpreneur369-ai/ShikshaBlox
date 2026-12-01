package com.shikshablox.modules.meals;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for meals and the canteen (M16). */
@RestController
@RequestMapping("/api/admin/v1/meals")
@PreAuthorize("hasAuthority('canteen:serve')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Meals and canteen")
class MealController {

  private static final String MANAGE = "hasAuthority('canteen:manage')";

  record MenuRequest(LocalDate day, String meal, List<UUID> itemIds) {}

  record Money(UUID requestId, Long amountPaise, String payment, String note) {}

  record Purchase(UUID requestId, List<MealService.Wanted> lines) {}

  record Reason(String reason) {}

  record Serve(UUID sectionId, LocalDate day, String meal, List<UUID> served) {}

  private final MealService meals;

  MealController(MealService meals) {
    this.meals = meals;
  }

  @GetMapping("/home")
  @Operation(operationId = "mealsHome", summary = "Dishes and the week's menu")
  MealService.Home home(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate date) {
    return meals.home(date);
  }

  @PostMapping("/items")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addDish", summary = "Add a dish")
  MealService.Home addItem(@RequestBody MealService.ItemInput in) {
    return meals.saveItem(null, in);
  }

  @PutMapping("/items/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveDish", summary = "Change a dish")
  MealService.Home saveItem(@PathVariable UUID id, @RequestBody MealService.ItemInput in) {
    return meals.saveItem(id, in);
  }

  @PutMapping("/menu")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveMealMenu", summary = "Set a meal's menu")
  MealService.Home menu(@RequestBody MenuRequest r) {
    return meals.setMenu(r.day(), r.meal(), r.itemIds());
  }

  @GetMapping("/students/{id}")
  @Operation(operationId = "canteenWallet", summary = "A child's flags and wallet")
  MealService.Wallet wallet(@PathVariable UUID id) {
    return meals.wallet(id);
  }

  @PutMapping("/students/{id}/profile")
  @Operation(operationId = "saveDietProfile", summary = "Diet, allergies and daily limit")
  MealService.Wallet profile(@PathVariable UUID id, @RequestBody MealService.Profile in) {
    return meals.setProfile(id, in);
  }

  @PostMapping("/students/{id}/topups")
  @Operation(operationId = "walletTopUp", summary = "Take money into the wallet")
  MealService.Wallet topUp(@PathVariable UUID id, @RequestBody Money r) {
    return meals.topUp(id, r.requestId(), r.amountPaise(), r.payment(), r.note());
  }

  @PostMapping("/students/{id}/purchases")
  @Operation(operationId = "walletPurchase", summary = "Sell from the wallet")
  MealService.Wallet buy(@PathVariable UUID id, @RequestBody Purchase r) {
    return meals.buy(id, r.requestId(), r.lines());
  }

  @PostMapping("/students/{id}/entries/{entryId}/reverse")
  @Operation(operationId = "walletReverse", summary = "Undo today's purchase")
  MealService.Wallet reverse(
      @PathVariable UUID id, @PathVariable UUID entryId, @RequestBody Reason r) {
    return meals.reverse(id, entryId, r.reason());
  }

  @PostMapping("/students/{id}/refunds")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "walletRefund", summary = "Pay money back")
  MealService.Wallet refund(@PathVariable UUID id, @RequestBody Money r) {
    return meals.refund(id, r.requestId(), r.amountPaise(), r.payment(), r.note());
  }

  @GetMapping("/serving")
  @Operation(operationId = "mealServing", summary = "A class with allergy warnings")
  List<MealService.Diner> serving(
      @RequestParam UUID sectionId,
      @RequestParam String meal,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate day) {
    return meals.serving(sectionId, day, meal);
  }

  @PostMapping("/serving")
  @Operation(operationId = "markMealsServed", summary = "Who was served")
  List<MealService.Diner> serve(@RequestBody Serve r) {
    return meals.serve(r.sectionId(), r.day(), r.meal(), r.served());
  }

  @GetMapping("/report")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "mealReport", summary = "Meals served and wallet money")
  MealService.Report report(
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    return meals.report(from, to);
  }

  @PostMapping("/log")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "logMeal", summary = "The day's meal register entry")
  MealService.Report log(@RequestBody MealService.Logged in) {
    return meals.log(in);
  }
}
