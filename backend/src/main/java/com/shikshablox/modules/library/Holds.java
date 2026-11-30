package com.shikshablox.modules.library;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Sets free copies aside for the people waiting, oldest request first. */
@Component
class Holds {

  private final JdbcClient jdbc;
  private final TransactionTemplate tx;
  private final LibrarySupport support;

  Holds(JdbcClient jdbc, TransactionTemplate tx, LibrarySupport support) {
    this.jdbc = jdbc;
    this.tx = tx;
    this.support = support;
  }

  /** Lapses holds that were not collected and passes those copies on. */
  void refresh() {
    boolean lapsed =
        jdbc.sql(
                    "select count(*) from library_reservation where status = 'READY' and ready_until < ?")
                .param(LibrarySupport.today())
                .query(Long.class)
                .single()
            > 0;
    if (!lapsed) {
      return;
    }
    tx.executeWithoutResult(t -> {
      support.lock();
      List<UUID> titles =
          jdbc.sql(
                  "update library_reservation set status = 'EXPIRED', copy_id = null where status = 'READY' and ready_until < ? returning title_id")
              .param(LibrarySupport.today())
              .query(UUID.class)
              .list();
      titles.stream().distinct().forEach(this::promote);
    });
  }

  /** Call inside a transaction that holds the library lock. */
  void promote(UUID titleId) {
    while (true) {
      UUID copy =
          jdbc.sql(
                  "select c.id from library_copy c where c.title_id = ? and "
                      + CatalogueService.FREE
                      + " order by c.accession_no limit 1")
              .param(titleId)
              .query(UUID.class)
              .optional()
              .orElse(null);
      if (copy == null) {
        return;
      }
      int n =
          jdbc.sql(
                  "update library_reservation set status = 'READY', copy_id = ?, ready_until = ? where id ="
                      + " (select id from library_reservation where title_id = ? and status = 'WAITING' order by placed_at limit 1)")
              .params(copy, LibrarySupport.today().plusDays(support.settings().holdDays()), titleId)
              .update();
      if (n == 0) {
        return;
      }
    }
  }
}
