package com.shikshablox.modules.transport;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

class TransportRulesTest {

  @Test
  void marksFollowTheJourneyAndRepeatSafely() {
    assertThat(TransportRules.next("EXPECTED", "BOARD")).isEqualTo("BOARDED");
    assertThat(TransportRules.next("BOARDED", "BOARD")).isEqualTo("BOARDED");
    assertThat(TransportRules.next("BOARDED", "ALIGHT")).isEqualTo("ALIGHTED");
    assertThat(TransportRules.next("ALIGHTED", "ALIGHT")).isEqualTo("ALIGHTED");
    // A child cannot get off without boarding, or be absent after boarding.
    assertThat(TransportRules.next("EXPECTED", "ALIGHT")).isNull();
    assertThat(TransportRules.next("BOARDED", "ABSENT")).isNull();
    assertThat(TransportRules.next("ALIGHTED", "BOARD")).isNull();
    // Someone marked absent can still arrive.
    assertThat(TransportRules.next("ABSENT", "BOARD")).isEqualTo("BOARDED");
    assertThat(TransportRules.next("ALIGHTED", "UNDO")).isEqualTo("BOARDED");
    assertThat(TransportRules.next("ABSENT", "UNDO")).isEqualTo("EXPECTED");
    assertThat(TransportRules.next("EXPECTED", "SOMETHING")).isNull();
  }

  @Test
  void offlineTimesAreAcceptedOnlyWithinTheTrip() {
    Instant start = Instant.parse("2026-11-30T01:30:00Z");
    Instant now = start.plusSeconds(3600);
    Instant boarded = start.plusSeconds(600);
    assertThat(TransportRules.markTime(boarded, start, now)).isEqualTo(boarded);
    assertThat(TransportRules.markTime(null, start, now)).isEqualTo(now);
    assertThat(TransportRules.markTime(start.minusSeconds(3600), start, now)).isEqualTo(now);
    assertThat(TransportRules.markTime(now.plusSeconds(3600), start, now)).isEqualTo(now);
    // A phone clock slightly ahead is not allowed to write the future.
    assertThat(TransportRules.markTime(now.plusSeconds(60), start, now)).isEqualTo(now);
  }

  @Test
  void lapsingDocumentsAreListed() {
    LocalDate today = LocalDate.of(2026, 11, 30);
    var problems =
        TransportRules.problems(
            List.of(
                new TransportRules.Dated("Permit", today.minusDays(1)),
                new TransportRules.Dated("Insurance", today.plusDays(30)),
                new TransportRules.Dated("Fitness", today.plusDays(31)),
                new TransportRules.Dated("Tax", null)),
            today);
    assertThat(problems)
        .extracting(TransportRules.Problem::what)
        .containsExactly("Permit", "Insurance");
    assertThat(problems.get(0).expired()).isTrue();
    assertThat(problems.get(1).expired()).isFalse();
  }

  @Test
  void feesAndSeatsByDirection() {
    assertThat(TransportRules.fee(450_000, "BOTH", 60)).isEqualTo(450_000);
    assertThat(TransportRules.fee(450_000, "PICKUP", 60)).isEqualTo(270_000);
    assertThat(TransportRules.fee(33_333, "DROP", 50)).isEqualTo(16_700);
    assertThat(TransportRules.seatsTaken(List.of("BOTH", "PICKUP", "PICKUP", "DROP")))
        .containsEntry("PICKUP", 3)
        .containsEntry("DROP", 2);
  }
}
