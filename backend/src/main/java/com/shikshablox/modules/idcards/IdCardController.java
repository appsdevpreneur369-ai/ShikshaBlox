package com.shikshablox.modules.idcards;

import com.shikshablox.modules.fees.FeeService;
import com.shikshablox.platform.shared.web.ApiException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Studio API for ID cards (M44), the holder's own digital ID and the public card check. */
@RestController
@SecurityRequirement(name = "bearer")
@Tag(name = "ID cards")
class IdCardController {

  private static final String A = "/api/admin/v1/id-cards";
  private static final String MANAGE = "hasAuthority('idcards:manage')";
  private static final String CHECK = "hasAnyAuthority('idcards:manage', 'gate:operate')";
  private static final String BILLING = "hasAuthority('fees:manage')";

  record ChipRequest(String rfid) {}

  record BlockRequest(String reason) {}

  record ReplaceRequest(boolean charge) {}

  record FeeRequest(String action) {}

  record BillRequest(UUID headId) {}

  private final DesignService designs;
  private final CardService cards;

  IdCardController(DesignService designs, CardService cards) {
    this.designs = designs;
    this.cards = cards;
  }

  @GetMapping(A + "/designs")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idDesigns", summary = "Card designs")
  List<DesignService.Design> designs() {
    return designs.designs();
  }

  @PutMapping(A + "/designs/{type}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveIdDesign", summary = "Save a card design")
  DesignService.Design save(@PathVariable String type, @RequestBody DesignService.Design in) {
    return designs.save(type, in);
  }

  private static DesignService.Upload upload(MultipartFile f) {
    try {
      return new DesignService.Upload(f.getOriginalFilename(), f.getBytes());
    } catch (IOException e) {
      throw ApiException.badRequest("upload_failed", "The photograph could not be read.");
    }
  }

  @PostMapping(value = A + "/photos/{type}/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "saveIdPhoto", summary = "Upload a photograph")
  void photo(
      @PathVariable String type, @PathVariable UUID id, @RequestPart("photo") MultipartFile photo) {
    DesignService.Upload u = upload(photo);
    designs.savePhoto(type, id, u.filename(), u.content());
  }

  @DeleteMapping(A + "/photos/{type}/{id}")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(operationId = "removeIdPhoto", summary = "Remove a photograph")
  void removePhoto(@PathVariable String type, @PathVariable UUID id) {
    designs.removePhoto(type, id);
  }

  @PostMapping(value = A + "/photos/{type}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @PreAuthorize(MANAGE)
  @Operation(operationId = "saveIdPhotos", summary = "Upload photographs named by number")
  DesignService.Uploaded photos(
      @PathVariable String type, @RequestPart("photos") List<MultipartFile> photos) {
    List<DesignService.Upload> list = new ArrayList<>();
    photos.forEach(f -> list.add(upload(f)));
    return designs.saveMany(type, list);
  }

  @GetMapping(A + "/groups")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idGroups", summary = "Classes")
  List<CardService.Group> groups() {
    return cards.groups();
  }

  @GetMapping(A + "/roster")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idRoster", summary = "People and their cards")
  List<CardService.Person> roster(
      @RequestParam String type, @RequestParam(required = false) UUID sectionId) {
    return cards.roster(type, sectionId);
  }

  @PostMapping(A + "/batches")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "issueIdBatch", summary = "Issue a batch")
  CardService.Issued issue(@RequestBody CardService.IssueInput in) {
    return cards.issue(in);
  }

  @GetMapping(A + "/batches")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idBatches", summary = "Recent batches")
  List<CardService.Batch> batches() {
    return cards.batches();
  }

  @GetMapping(A + "/batches/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idBatchSheet", summary = "Cards of a batch, for printing")
  CardService.Sheet sheet(@PathVariable UUID id) {
    return cards.sheet(id);
  }

  @GetMapping(A + "/cards/{id}")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idCard", summary = "One card, for printing")
  CardService.Sheet card(@PathVariable UUID id) {
    return cards.single(id);
  }

  @GetMapping(A + "/lookup")
  @PreAuthorize(CHECK)
  @Operation(operationId = "lookupIdCard", summary = "Check a card")
  CardService.Card lookup(@RequestParam String q) {
    return cards.lookup(q);
  }

  @PutMapping(A + "/cards/{id}/chip")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "setIdChip", summary = "Record the chip number")
  CardService.Card chip(@PathVariable UUID id, @RequestBody ChipRequest r) {
    return cards.setChip(id, r.rfid());
  }

  @PostMapping(A + "/cards/{id}/block")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "blockIdCard", summary = "Block a lost card")
  CardService.Card block(@PathVariable UUID id, @RequestBody BlockRequest r) {
    return cards.block(id, r.reason());
  }

  @PostMapping(A + "/cards/{id}/replace")
  @PreAuthorize(MANAGE)
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(operationId = "replaceIdCard", summary = "Issue a replacement")
  CardService.Card replace(@PathVariable UUID id, @RequestBody ReplaceRequest r) {
    return cards.replace(id, r.charge());
  }

  @GetMapping(A + "/fees")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "idFeesDue", summary = "Replacement charges waiting")
  List<CardService.Card> due() {
    return cards.feesDue();
  }

  @PostMapping(A + "/cards/{id}/fee")
  @PreAuthorize(MANAGE)
  @Operation(operationId = "settleIdFee", summary = "Charge paid or waived")
  CardService.Card fee(@PathVariable UUID id, @RequestBody FeeRequest r) {
    return cards.fee(id, r.action());
  }

  @GetMapping(A + "/fee-heads")
  @PreAuthorize(BILLING)
  @Operation(operationId = "idFeeHeads", summary = "Fee heads")
  List<FeeService.Head> heads() {
    return cards.feeHeads();
  }

  @PostMapping(A + "/cards/{id}/bill")
  @PreAuthorize(BILLING)
  @Operation(operationId = "billIdFee", summary = "Add the charge to fees")
  CardService.Card bill(@PathVariable UUID id, @RequestBody BillRequest r) {
    return cards.bill(id, r.headId());
  }

  @GetMapping("/api/admin/v1/my-id")
  @PreAuthorize("hasAuthority('staff:self')")
  @Operation(operationId = "myIdCard", summary = "My digital ID")
  MyId mine() {
    return new MyId(cards.mine());
  }

  /** Wraps the card so that "none" is still an answer. */
  record MyId(CardService.Digital id) {}

  @GetMapping("/api/public/v1/id-cards/verify")
  @Operation(operationId = "verifyIdCard", summary = "Check a card by its QR code")
  CardService.Verification verify(@RequestParam String host, @RequestParam String code) {
    return cards.verify(host, code);
  }
}
