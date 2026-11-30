package com.shikshablox.modules.fees;

import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Money rules with no database: every amount is whole paise. */
final class FeeMath {

  private FeeMath() {}

  /** Something payable, listed in the order it should be paid off. */
  record Open(UUID id, long balance) {}

  /** Spreads {@code amount} over the items in order. The amount must not exceed their total. */
  static Map<UUID, Long> allocate(List<Open> items, long amount) {
    long total = items.stream().mapToLong(Open::balance).sum();
    if (amount <= 0 || amount > total) {
      throw new IllegalArgumentException("Amount must be between 1 and " + total + " paise");
    }
    Map<UUID, Long> out = new LinkedHashMap<>();
    long left = amount;
    for (Open o : items) {
      long take = Math.min(left, o.balance());
      if (take > 0) {
        out.put(o.id(), take);
        left -= take;
      }
    }
    return out;
  }

  /**
   * Late fee on a charge paid on {@code paidOn}: nothing up to the due date plus the grace days;
   * after that a flat amount, or an amount for every day past the due date, never above the cap (0
   * = no cap).
   */
  static long lateFee(
      String type, long rate, long cap, int graceDays, LocalDate due, LocalDate paidOn) {
    if (rate <= 0 || !paidOn.isAfter(due.plusDays(graceDays))) {
      return 0;
    }
    long fee =
        switch (type) {
          case "FLAT" -> rate;
          case "PER_DAY" -> Math.multiplyExact(rate, ChronoUnit.DAYS.between(due, paidOn));
          default -> 0;
        };
    return cap > 0 ? Math.min(fee, cap) : fee;
  }

  /** A charge that concessions can reduce. */
  record Line(UUID id, UUID headId, LocalDate due, long amount, long paid) {}

  /** An approved concession: for one head or all (null), a percentage or a fixed sum. */
  record Grant(UUID headId, Integer percent, Long amount) {}

  /**
   * The concession on each charge. Percentages apply to every matching charge; fixed sums are used
   * up over the matching charges in due order. A concession never exceeds what is still unpaid, so
   * money already received is not turned into a credit.
   */
  static Map<UUID, Long> concessions(List<Line> lines, List<Grant> grants) {
    List<Line> ordered = new ArrayList<>(lines);
    ordered.sort(Comparator.comparing(Line::due).thenComparing(l -> l.id().toString()));
    Map<UUID, Long> out = new LinkedHashMap<>();
    ordered.forEach(l -> out.put(l.id(), 0L));
    for (Grant g : grants) {
      if (g.percent() != null) {
        for (Line l : ordered) {
          if (matches(g, l)) {
            long part =
                BigDecimal.valueOf(l.amount())
                    .multiply(BigDecimal.valueOf(g.percent()))
                    .divide(BigDecimal.valueOf(100), 0, java.math.RoundingMode.HALF_UP)
                    .longValueExact();
            add(out, l, part);
          }
        }
      }
    }
    for (Grant g : grants) {
      if (g.percent() == null && g.amount() != null) {
        long left = g.amount();
        for (Line l : ordered) {
          if (left > 0 && matches(g, l)) {
            left -= add(out, l, left);
          }
        }
      }
    }
    return out;
  }

  private static boolean matches(Grant g, Line l) {
    return g.headId() == null || g.headId().equals(l.headId());
  }

  private static long add(Map<UUID, Long> out, Line l, long part) {
    long room = l.amount() - l.paid() - out.get(l.id());
    long used = Math.max(0, Math.min(room, part));
    out.merge(l.id(), used, Long::sum);
    return used;
  }

  /** A UPI payment link (opens the payer's UPI app). The school confirms receipt itself. */
  static String upiLink(String upiId, String payee, long paise, String note) {
    return "upi://pay?pa="
        + enc(upiId)
        + "&pn="
        + enc(payee)
        + "&am="
        + plain(paise)
        + "&cu=INR&tn="
        + enc(note.length() > 60 ? note.substring(0, 60) : note);
  }

  private static String enc(String s) {
    return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20").replace("%40", "@");
  }

  /** 123456 paise as "1234.56". */
  static String plain(long paise) {
    return BigDecimal.valueOf(paise, 2).toPlainString();
  }

  /** 12345600 paise as "₹1,23,456" (Indian grouping), with paise only when there are any. */
  static String rupees(long paise) {
    long whole = paise / 100;
    long rest = Math.abs(paise % 100);
    String digits = Long.toString(Math.abs(whole));
    String grouped = digits;
    if (digits.length() > 3) {
      String head = digits.substring(0, digits.length() - 3);
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < head.length(); i++) {
        if (i > 0 && (head.length() - i) % 2 == 0) {
          b.append(',');
        }
        b.append(head.charAt(i));
      }
      grouped = b + "," + digits.substring(digits.length() - 3);
    }
    String paisePart =
        rest == 0
            ? ""
            : "."
                + new DecimalFormat("00", DecimalFormatSymbols.getInstance(Locale.ROOT))
                    .format(rest);
    return (paise < 0 ? "-" : "") + "₹" + grouped + paisePart;
  }
}
