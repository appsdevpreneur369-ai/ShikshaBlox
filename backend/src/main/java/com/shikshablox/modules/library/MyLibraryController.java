package com.shikshablox.modules.library;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A member of staff's own library account and catalogue search (M18). */
@RestController
@RequestMapping("/api/admin/v1/my-library")
@PreAuthorize("hasAuthority('staff:self')")
@SecurityRequirement(name = "bearer")
@Tag(name = "My library")
class MyLibraryController {

  record ReserveRequest(UUID titleId) {}

  private final ReaderService reader;

  MyLibraryController(ReaderService reader) {
    this.reader = reader;
  }

  @GetMapping
  @Operation(operationId = "myLibrary", summary = "My books and reservations")
  ReaderService.Mine mine() {
    return reader.my();
  }

  @GetMapping("/search")
  @Operation(operationId = "myLibrarySearch", summary = "Search the catalogue")
  List<ReaderService.Found> search(@RequestParam String q) {
    return reader.search(q);
  }

  @PostMapping("/reservations")
  @Operation(operationId = "reserveForMe", summary = "Reserve a book")
  ReaderService.Mine reserve(@RequestBody ReserveRequest r) {
    return reader.reserveMine(r.titleId());
  }

  @PostMapping("/reservations/{id}/cancel")
  @Operation(operationId = "cancelMyReservation", summary = "Cancel my reservation")
  ReaderService.Mine cancel(@PathVariable UUID id) {
    return reader.cancelMine(id);
  }
}
