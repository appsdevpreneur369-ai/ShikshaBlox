package com.shikshablox.platform.billing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Indian GST arithmetic and formats for our invoices to schools. Pure functions. */
final class GstRules {

  private GstRules() {}

  /** GST state codes (first two digits of a GSTIN) and names. */
  static final Map<String, String> STATES =
      Map.ofEntries(
          Map.entry("01", "Jammu and Kashmir"),
          Map.entry("02", "Himachal Pradesh"),
          Map.entry("03", "Punjab"),
          Map.entry("04", "Chandigarh"),
          Map.entry("05", "Uttarakhand"),
          Map.entry("06", "Haryana"),
          Map.entry("07", "Delhi"),
          Map.entry("08", "Rajasthan"),
          Map.entry("09", "Uttar Pradesh"),
          Map.entry("10", "Bihar"),
          Map.entry("11", "Sikkim"),
          Map.entry("12", "Arunachal Pradesh"),
          Map.entry("13", "Nagaland"),
          Map.entry("14", "Manipur"),
          Map.entry("15", "Mizoram"),
          Map.entry("16", "Tripura"),
          Map.entry("17", "Meghalaya"),
          Map.entry("18", "Assam"),
          Map.entry("19", "West Bengal"),
          Map.entry("20", "Jharkhand"),
          Map.entry("21", "Odisha"),
          Map.entry("22", "Chhattisgarh"),
          Map.entry("23", "Madhya Pradesh"),
          Map.entry("24", "Gujarat"),
          Map.entry("26", "Dadra and Nagar Haveli and Daman and Diu"),
          Map.entry("27", "Maharashtra"),
          Map.entry("29", "Karnataka"),
          Map.entry("30", "Goa"),
          Map.entry("31", "Lakshadweep"),
          Map.entry("32", "Kerala"),
          Map.entry("33", "Tamil Nadu"),
          Map.entry("34", "Puducherry"),
          Map.entry("35", "Andaman and Nicobar Islands"),
          Map.entry("36", "Telangana"),
          Map.entry("37", "Andhra Pradesh"),
          Map.entry("38", "Ladakh"));

  /** The state's name, or null for a missing or unknown code. */
  static String stateName(String code) {
    return code == null ? null : STATES.get(code);
  }

  private static final Pattern GSTIN =
      Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");
  private static final String GSTIN_CHARS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

  record Tax(long cgst, long sgst, long igst) {
    long total() {
      return cgst + sgst + igst;
    }
  }

  /**
   * Tax on a taxable value. Within one state the rate is split equally into CGST and SGST, each
   * rounded half-up to the paisa; between states it is IGST.
   */
  static Tax tax(long taxablePaise, int rateBp, boolean intraState) {
    if (taxablePaise < 0 || rateBp < 0) {
      throw new IllegalArgumentException("negative");
    }
    if (intraState) {
      long half = percent(taxablePaise, rateBp, 2);
      return new Tax(half, half, 0);
    }
    return new Tax(0, 0, percent(taxablePaise, rateBp, 1));
  }

  private static long percent(long paise, int rateBp, int divisor) {
    return BigDecimal.valueOf(paise)
        .multiply(BigDecimal.valueOf(rateBp))
        .divide(BigDecimal.valueOf(10_000L * divisor), 0, RoundingMode.HALF_UP)
        .longValueExact();
  }

  /** Indian financial year of a date, as {@code 2026-27} (April to March). */
  static String financialYear(LocalDate d) {
    int start = d.getMonthValue() >= 4 ? d.getYear() : d.getYear() - 1;
    return start + "-" + String.format(Locale.ROOT, "%02d", (start + 1) % 100);
  }

  /** Invoice number such as {@code SB/26-27/0001}; GST allows at most 16 characters. */
  static String invoiceNo(String prefix, String financialYear, int seq) {
    String no =
        prefix + "/" + financialYear.substring(2) + "/" + String.format(Locale.ROOT, "%04d", seq);
    if (no.length() > 16) {
      throw new IllegalStateException("Invoice number longer than 16 characters: " + no);
    }
    return no;
  }

  /** Format and check-character test of a GSTIN (15 characters). */
  static boolean validGstin(String gstin) {
    if (gstin == null || !GSTIN.matcher(gstin).matches()) {
      return false;
    }
    if (!STATES.containsKey(gstin.substring(0, 2)) && !gstin.startsWith("97")) {
      return false;
    }
    return gstin.charAt(14) == gstinCheckChar(gstin.substring(0, 14));
  }

  /** The 15th character of a GSTIN computed from the first 14 (Luhn mod 36). */
  static char gstinCheckChar(String first14) {
    int sum = 0;
    for (int i = 0; i < 14; i++) {
      int value = GSTIN_CHARS.indexOf(first14.charAt(i));
      int product = value * (i % 2 == 0 ? 1 : 2);
      sum += product / 36 + product % 36;
    }
    return GSTIN_CHARS.charAt((36 - sum % 36) % 36);
  }

  static String normaliseGstin(String gstin) {
    if (gstin == null) {
      return null;
    }
    String g = gstin.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    return g.isEmpty() ? null : g;
  }

  // ------------------------------------------------------------------------ amount in words

  private static final String[] ONES = {
    "",
    "One",
    "Two",
    "Three",
    "Four",
    "Five",
    "Six",
    "Seven",
    "Eight",
    "Nine",
    "Ten",
    "Eleven",
    "Twelve",
    "Thirteen",
    "Fourteen",
    "Fifteen",
    "Sixteen",
    "Seventeen",
    "Eighteen",
    "Nineteen"
  };
  private static final String[] TENS = {
    "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
  };

  /** "Rupees Nine Thousand Four Hundred Thirty-Eight and Eighty-Two Paise Only" (Indian units). */
  static String inWords(long paise) {
    if (paise < 0) {
      throw new IllegalArgumentException("negative");
    }
    long rupees = paise / 100;
    int p = (int) (paise % 100);
    StringBuilder sb = new StringBuilder("Rupees ");
    sb.append(rupees == 0 ? "Zero" : words(rupees));
    if (p > 0) {
      sb.append(" and ").append(belowHundred(p)).append(" Paise");
    }
    return sb.append(" Only").toString();
  }

  private static String words(long n) {
    StringBuilder sb = new StringBuilder();
    long crore = n / 10_000_000;
    n %= 10_000_000;
    if (crore > 0) {
      sb.append(words(crore)).append(" Crore ");
    }
    int lakh = (int) (n / 100_000);
    n %= 100_000;
    if (lakh > 0) {
      sb.append(belowHundred(lakh)).append(" Lakh ");
    }
    int thousand = (int) (n / 1000);
    n %= 1000;
    if (thousand > 0) {
      sb.append(belowHundred(thousand)).append(" Thousand ");
    }
    int hundred = (int) (n / 100);
    n %= 100;
    if (hundred > 0) {
      sb.append(ONES[hundred]).append(" Hundred ");
    }
    if (n > 0) {
      sb.append(belowHundred((int) n));
    }
    return sb.toString().trim();
  }

  private static String belowHundred(int n) {
    if (n < 20) {
      return ONES[n];
    }
    return TENS[n / 10] + (n % 10 > 0 ? "-" + ONES[n % 10] : "");
  }
}
