package com.shikshablox.modules.library;

import com.shikshablox.platform.shared.web.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The library as a reader sees it: staff in the Studio, families in the parent portal, and the
 * library's part of a no-dues check.
 */
@Service
public class ReaderService {

  public record Mine(
      List<CirculationService.Loan> loans,
      List<CirculationService.Loan> fines,
      List<CirculationService.Reservation> reservations) {}

  /** What a reader may know about a title: not who has it. */
  public record Found(
      UUID id,
      String kind,
      String title,
      String authors,
      String category,
      String shelf,
      String resourceUrl,
      int available) {}

  private final JdbcClient jdbc;
  private final LibrarySupport support;
  private final CatalogueService catalogue;
  private final CirculationService circulation;
  private final Holds holds;

  ReaderService(
      JdbcClient jdbc,
      LibrarySupport support,
      CatalogueService catalogue,
      CirculationService circulation,
      Holds holds) {
    this.jdbc = jdbc;
    this.support = support;
    this.catalogue = catalogue;
    this.circulation = circulation;
    this.holds = holds;
  }

  public List<Found> search(String q) {
    support.require("catalogue");
    String term = q == null ? "" : q.trim();
    if (term.length() < 2) {
      return List.of();
    }
    holds.refresh();
    return catalogue.find(term, 20).stream()
        .map(t ->
            new Found(
                t.id(),
                t.kind(),
                t.title(),
                t.authors(),
                t.category(),
                t.shelf(),
                t.resourceUrl(),
                t.available()))
        .toList();
  }

  private Mine mine(LibrarySupport.Borrower b) {
    CirculationService.Account a = circulation.account(b);
    return new Mine(a.loans(), a.fines(), a.reservations());
  }

  /** A student's loans, fines and reservations; null when the school has no library module. */
  public Mine forStudent(UUID studentId) {
    if (!support.has("circulation")) {
      return null;
    }
    holds.refresh();
    return mine(support.borrower("STUDENT", studentId));
  }

  /** The caller must already have checked that the student is theirs. */
  public void reserveForStudent(UUID studentId, UUID titleId) {
    circulation.place(titleId, support.borrower("STUDENT", studentId));
  }

  /** The caller must already have checked that the student is theirs. */
  public void cancelForStudent(UUID studentId, UUID reservationId) {
    circulation.drop(reservationId, support.borrower("STUDENT", studentId));
  }

  private LibrarySupport.Borrower self() {
    UUID id =
        jdbc.sql("select id from staff where user_id = ? and status = 'ACTIVE'")
            .param(support.me())
            .query(UUID.class)
            .optional()
            .orElseThrow(() ->
                ApiException.conflict(
                    "no_staff_record",
                    "Your sign-in is not linked to a staff record. Ask the HR office."));
    return support.borrower("STAFF", id);
  }

  /** The signed-in person's own account; empty when they have no staff record. */
  public Mine my() {
    support.require("circulation");
    holds.refresh();
    boolean linked =
        jdbc.sql("select count(*) from staff where user_id = ? and status = 'ACTIVE'")
                .param(support.me())
                .query(Long.class)
                .single()
            > 0;
    return linked ? mine(self()) : new Mine(List.of(), List.of(), List.of());
  }

  public Mine reserveMine(UUID titleId) {
    circulation.place(titleId, self());
    return my();
  }

  public Mine cancelMine(UUID reservationId) {
    circulation.drop(reservationId, self());
    return my();
  }

  /** What stands between a student and a no-dues certificate, in words for the office. */
  public List<String> clearance(UUID studentId) {
    if (!support.hasModule(LibrarySupport.MODULE)) {
      return List.of();
    }
    List<String> out = new java.util.ArrayList<>();
    List<String> books =
        jdbc.sql(
                "select c.accession_no from library_loan l join library_copy c on c.id = l.copy_id where l.student_id = ? and l.returned_on is null order by 1")
            .param(studentId)
            .query(String.class)
            .list();
    if (!books.isEmpty()) {
      out.add("Library: book(s) not returned (" + String.join(", ", books) + ").");
    }
    long paise =
        jdbc.sql(
                "select coalesce(sum(fine_paise), 0) from library_loan where student_id = ? and fine_status = 'DUE'")
            .param(studentId)
            .query(Long.class)
            .single();
    if (paise > 0) {
      out.add(
          "Library: fine of ₹"
              + java.math.BigDecimal.valueOf(paise, 2).stripTrailingZeros().toPlainString()
              + " not settled.");
    }
    return out;
  }
}
