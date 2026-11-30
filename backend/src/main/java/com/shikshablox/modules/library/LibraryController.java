package com.shikshablox.modules.library;

import com.shikshablox.modules.fees.FeeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Studio API for the librarian (M18). */
@RestController
@RequestMapping("/api/admin/v1/library")
@PreAuthorize("hasAuthority('library:manage')")
@SecurityRequirement(name = "bearer")
@Tag(name = "Library")
class LibraryController {

  private static final String BILLING = "hasAuthority('fees:manage')";

  record CopiesRequest(Integer count, Long pricePaise) {}

  record ConditionRequest(String condition) {}

  record ImportRequest(List<CatalogueService.TitleInput> rows) {}

  record IssueRequest(String accessionNo, String borrowerType, UUID borrowerId) {}

  record ReturnRequest(String accessionNo, boolean damaged) {}

  record LostRequest(Long amountPaise) {}

  record FineRequest(String action, String note) {}

  record BillRequest(UUID headId) {}

  record ReserveRequest(UUID titleId, String borrowerType, UUID borrowerId) {}

  private final CatalogueService catalogue;
  private final CirculationService circulation;

  LibraryController(CatalogueService catalogue, CirculationService circulation) {
    this.catalogue = catalogue;
    this.circulation = circulation;
  }

  @GetMapping("/overview")
  @Operation(operationId = "libraryOverview", summary = "Counts and lending rules")
  CirculationService.Overview overview() {
    return circulation.overview();
  }

  @PutMapping("/settings")
  @Operation(operationId = "saveLibrarySettings", summary = "Save lending rules")
  CirculationService.Overview settings(@RequestBody CirculationService.Settings in) {
    return circulation.saveSettings(in);
  }

  @GetMapping("/titles")
  @Operation(operationId = "libraryTitles", summary = "Search the catalogue")
  List<CatalogueService.Title> titles(@RequestParam(required = false) String q) {
    return catalogue.search(q);
  }

  @GetMapping("/titles/{id}")
  @Operation(operationId = "libraryTitle", summary = "A title with its copies")
  CatalogueService.Detail title(@PathVariable UUID id) {
    return catalogue.detail(id);
  }

  @PostMapping("/titles")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addLibraryTitle", summary = "Add a title")
  CatalogueService.Detail add(@RequestBody CatalogueService.TitleInput in) {
    return catalogue.create(in);
  }

  @PutMapping("/titles/{id}")
  @Operation(operationId = "changeLibraryTitle", summary = "Change a title")
  CatalogueService.Detail change(
      @PathVariable UUID id, @RequestBody CatalogueService.TitleInput in) {
    return catalogue.update(id, in);
  }

  @DeleteMapping("/titles/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "deleteLibraryTitle", summary = "Remove a never-lent title")
  void delete(@PathVariable UUID id) {
    catalogue.delete(id);
  }

  @PostMapping("/titles/{id}/copies")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "addLibraryCopies", summary = "Add copies")
  CatalogueService.Detail copies(@PathVariable UUID id, @RequestBody CopiesRequest r) {
    return catalogue.addCopies(id, r.count(), r.pricePaise());
  }

  @PutMapping("/copies/{id}")
  @Operation(operationId = "setCopyCondition", summary = "Record a copy's condition")
  CatalogueService.Detail condition(@PathVariable UUID id, @RequestBody ConditionRequest r) {
    return catalogue.setCondition(id, r.condition());
  }

  @PostMapping("/import")
  @Operation(operationId = "importLibraryTitles", summary = "Add many titles")
  CatalogueService.Imported load(@RequestBody ImportRequest r) {
    return catalogue.importRows(r.rows());
  }

  @GetMapping("/borrowers")
  @Operation(operationId = "libraryBorrowers", summary = "Find a borrower")
  List<CirculationService.Person> borrowers(@RequestParam String q) {
    return circulation.borrowers(q);
  }

  @GetMapping("/borrowers/{type}/{id}")
  @Operation(operationId = "libraryAccount", summary = "A borrower's account")
  CirculationService.Account account(@PathVariable String type, @PathVariable UUID id) {
    return circulation.account(type, id);
  }

  @GetMapping("/loans")
  @Operation(operationId = "libraryLoans", summary = "Out, overdue or fines")
  List<CirculationService.Loan> loans(@RequestParam(required = false) String filter) {
    return circulation.loans(filter);
  }

  @PostMapping("/loans")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "issueBook", summary = "Lend a copy")
  CirculationService.Account issue(@RequestBody IssueRequest r) {
    return circulation.issue(r.accessionNo(), r.borrowerType(), r.borrowerId());
  }

  @PostMapping("/returns")
  @Operation(operationId = "returnBook", summary = "Take a copy back")
  CirculationService.Returned takeBack(@RequestBody ReturnRequest r) {
    return circulation.takeBack(r.accessionNo(), r.damaged());
  }

  @PostMapping("/loans/{id}/renew")
  @Operation(operationId = "renewLoan", summary = "Renew")
  CirculationService.Loan renew(@PathVariable UUID id) {
    return circulation.renew(id);
  }

  @PostMapping("/loans/{id}/lost")
  @Operation(operationId = "recordLostBook", summary = "Record a lost book")
  CirculationService.Loan lost(@PathVariable UUID id, @RequestBody LostRequest r) {
    return circulation.lost(id, r.amountPaise());
  }

  @PostMapping("/loans/{id}/fine")
  @Operation(operationId = "settleFine", summary = "Fine paid or waived")
  CirculationService.Loan fine(@PathVariable UUID id, @RequestBody FineRequest r) {
    return circulation.fine(id, r.action(), r.note());
  }

  @GetMapping("/fine-heads")
  @PreAuthorize(BILLING)
  @Operation(operationId = "libraryFeeHeads", summary = "Fee heads for fines")
  List<FeeService.Head> heads() {
    return circulation.feeHeads();
  }

  @PostMapping("/loans/{id}/bill")
  @PreAuthorize(BILLING)
  @Operation(operationId = "billFine", summary = "Add a fine to fees")
  CirculationService.Loan bill(@PathVariable UUID id, @RequestBody BillRequest r) {
    return circulation.bill(id, r.headId());
  }

  @PostMapping("/reservations")
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "reserveBook", summary = "Reserve for a borrower")
  CirculationService.Account reserve(@RequestBody ReserveRequest r) {
    return circulation.reserve(r.titleId(), r.borrowerType(), r.borrowerId());
  }

  @PostMapping("/reservations/{id}/cancel")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "cancelReservation", summary = "Cancel a reservation")
  void cancel(@PathVariable UUID id) {
    circulation.cancel(id);
  }

  @PostMapping("/reminders")
  @Operation(operationId = "remindOverdue", summary = "Remind families of overdue books")
  CirculationService.Reminded remind() {
    return circulation.remind();
  }
}
