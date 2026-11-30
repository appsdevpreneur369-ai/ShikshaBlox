package com.shikshablox.modules.fees;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FeeMathTest {

  private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
  private static final UUID TUITION = UUID.randomUUID();
  private static final UUID ACTIVITY = UUID.randomUUID();
  private static final LocalDate DUE = LocalDate.of(2026, 4, 10);

  @Test
  void paymentsFillTheOldestFirstAndNeverExceedWhatIsOwed() {
    List<FeeMath.Open> open = List.of(new FeeMath.Open(A, 1000), new FeeMath.Open(B, 500));
    assertThat(FeeMath.allocate(open, 1200)).containsEntry(A, 1000L).containsEntry(B, 200L);
    assertThat(FeeMath.allocate(open, 300)).containsOnlyKeys(A);
    assertThatThrownBy(() -> FeeMath.allocate(open, 1501))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> FeeMath.allocate(open, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void lateFeeStartsAfterTheGraceDaysAndRespectsTheCap() {
    assertThat(FeeMath.lateFee("FLAT", 5000, 0, 5, DUE, DUE.plusDays(5))).isZero();
    assertThat(FeeMath.lateFee("FLAT", 5000, 0, 5, DUE, DUE.plusDays(6))).isEqualTo(5000);
    assertThat(FeeMath.lateFee("PER_DAY", 1000, 0, 5, DUE, DUE.plusDays(8))).isEqualTo(8000);
    assertThat(FeeMath.lateFee("PER_DAY", 1000, 3000, 0, DUE, DUE.plusDays(30))).isEqualTo(3000);
    assertThat(FeeMath.lateFee("NONE", 1000, 0, 0, DUE, DUE.plusDays(30))).isZero();
  }

  @Test
  void percentageAndFixedConcessionsApplyInDueOrder() {
    List<FeeMath.Line> lines =
        List.of(
            new FeeMath.Line(B, TUITION, DUE.plusMonths(3), 100_000, 0),
            new FeeMath.Line(A, TUITION, DUE, 100_000, 0));
    assertThat(FeeMath.concessions(lines, List.of(new FeeMath.Grant(null, 10, null))))
        .containsEntry(A, 10_000L)
        .containsEntry(B, 10_000L);
    assertThat(FeeMath.concessions(lines, List.of(new FeeMath.Grant(TUITION, null, 130_000L))))
        .containsEntry(A, 100_000L)
        .containsEntry(B, 30_000L);
    assertThat(FeeMath.concessions(lines, List.of(new FeeMath.Grant(ACTIVITY, 50, null))))
        .containsEntry(A, 0L)
        .containsEntry(B, 0L);
  }

  @Test
  void concessionsNeverTurnMoneyAlreadyPaidIntoCredit() {
    List<FeeMath.Line> lines = List.of(new FeeMath.Line(A, TUITION, DUE, 100_000, 80_000));
    assertThat(
            FeeMath.concessions(
                lines,
                List.of(new FeeMath.Grant(null, 50, null), new FeeMath.Grant(null, null, 5_000L))))
        .containsEntry(A, 20_000L);
  }

  @Test
  void upiLinkAndRupeeText() {
    assertThat(FeeMath.upiLink("school@bank", "Green Field & Co", 123456, "Fees GDS/1001"))
        .isEqualTo(
            "upi://pay?pa=school@bank&pn=Green%20Field%20%26%20Co&am=1234.56&cu=INR&tn=Fees%20GDS%2F1001");
    assertThat(FeeMath.rupees(0)).isEqualTo("₹0");
    assertThat(FeeMath.rupees(99_900)).isEqualTo("₹999");
    assertThat(FeeMath.rupees(12_345_605)).isEqualTo("₹1,23,456.05");
    assertThat(FeeMath.rupees(1_234_567_800)).isEqualTo("₹1,23,45,678");
  }
}
